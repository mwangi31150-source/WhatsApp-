package com.example.security

import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.io.FileInputStream

sealed class DatabaseMigrationStatus {
    data object NotNeeded : DatabaseMigrationStatus()
    data object AlreadyEncrypted : DatabaseMigrationStatus()
    data object MigratedSuccessfully : DatabaseMigrationStatus()
    data class Failed(val reason: String) : DatabaseMigrationStatus()
}

/**
 * Safely detects legacy unencrypted SQLite databases from Stages 1–5 and migrates them
 * in-place to SQLCipher AES-256 encryption without losing existing contacts or groups.
 */
object DatabaseEncryptionMigrator {

    private val SQLITE_PLAINTEXT_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    /**
     * Checks the 16-byte SQLite header to determine whether [dbFile] is unencrypted plaintext SQLite.
     */
    fun isUnencryptedSqliteFile(dbFile: File): Boolean {
        if (!dbFile.exists() || dbFile.length() < SQLITE_PLAINTEXT_HEADER.size) {
            return false
        }
        val header = ByteArray(SQLITE_PLAINTEXT_HEADER.size)
        val readCount = runCatching {
            FileInputStream(dbFile).use { it.read(header) }
        }.getOrDefault(0)
        return readCount == SQLITE_PLAINTEXT_HEADER.size &&
            header.contentEquals(SQLITE_PLAINTEXT_HEADER)
    }

    /**
     * Migrates [dbFile] into an encrypted SQLCipher database using [passphrase] (ASCII hex string
     * derived from the Keystore-protected 256-bit secret) only when [dbFile] currently exists as
     * an unencrypted SQLite file.
     *
     * Uses parameterized ATTACH (so the key is never concatenated into SQL or printed in logs),
     * pre-creates the target file to avoid SQLCipher ENOENT errors on Android, verifies table
     * counts and readability, and swaps atomically. Leaves the original plaintext file untouched
     * if any step fails.
     */
    fun migrateToEncryptedIfNeeded(
        dbFile: File,
        passphrase: ByteArray
    ): DatabaseMigrationStatus {
        if (!dbFile.exists() || dbFile.length() == 0L) {
            return DatabaseMigrationStatus.NotNeeded
        }
        if (!isUnencryptedSqliteFile(dbFile)) {
            return DatabaseMigrationStatus.AlreadyEncrypted
        }

        val canonicalDb = runCatching { dbFile.canonicalFile }.getOrDefault(dbFile)
        val parentDir = canonicalDb.parentFile
            ?: return DatabaseMigrationStatus.Failed("Database directory is unavailable.")
        if (!parentDir.exists()) parentDir.mkdirs()

        val tempEncrypted = File(parentDir, "${canonicalDb.name}.enc.tmp")
        val backupPlaintext = File(parentDir, "${canonicalDb.name}.plain.bak")
        deleteWithSidecars(tempEncrypted)
        deleteWithSidecars(backupPlaintext)

        val passphraseString = String(passphrase, Charsets.US_ASCII)
        var sourceDb: SQLiteDatabase? = null
        var verifyDb: SQLiteDatabase? = null
        var attached = false

        return try {
            // Pre-create empty target file so SQLCipher 4.x ATTACH never fails with ENOENT (code 14)
            if (!tempEncrypted.createNewFile()) {
                return DatabaseMigrationStatus.Failed("Could not create temporary encrypted database file.")
            }

            sourceDb = SQLiteDatabase.openDatabase(
                canonicalDb.absolutePath,
                ByteArray(0),
                null,
                SQLiteDatabase.OPEN_READWRITE,
                null,
                null
            )
            val originalVersion = sourceDb.version
            val sourceTableCount = countTables(sourceDb)

            // Flush any WAL pages into main DB file before exporting
            sourceDb.rawQuery("PRAGMA wal_checkpoint(FULL);", null).use { cursor ->
                cursor.moveToFirst()
            }

            // Use parameterized ATTACH so the passphrase is never logged in SQL error messages
            // and matches SupportOpenHelperFactory's exact PBKDF2 key derivation.
            sourceDb.rawExecSQL(
                "ATTACH DATABASE ? AS encrypted KEY ?;",
                arrayOf<Any>(tempEncrypted.absolutePath, passphraseString)
            )
            attached = isDatabaseAttached(sourceDb, "encrypted")
            if (!attached) {
                return DatabaseMigrationStatus.Failed("SQLCipher could not attach temporary encrypted database.")
            }

            // Execute sqlcipher_export via rawQuery so the SELECT actually runs and surfaces errors
            sourceDb.rawQuery("SELECT sqlcipher_export('encrypted');", null).use { cursor ->
                cursor.moveToFirst()
            }
            sourceDb.rawExecSQL("DETACH DATABASE encrypted;")
            attached = false
            sourceDb.close()
            sourceDb = null

            if (!tempEncrypted.exists() || tempEncrypted.length() == 0L) {
                deleteWithSidecars(tempEncrypted)
                return DatabaseMigrationStatus.Failed("Encrypted database file was empty after export.")
            }
            if (isUnencryptedSqliteFile(tempEncrypted)) {
                deleteWithSidecars(tempEncrypted)
                return DatabaseMigrationStatus.Failed("Exported database header remained unencrypted.")
            }

            // Verify encrypted copy opens cleanly with the exact same passphrase bytes
            verifyDb = SQLiteDatabase.openDatabase(
                tempEncrypted.absolutePath,
                passphrase.copyOf(),
                null,
                SQLiteDatabase.OPEN_READWRITE,
                null,
                null
            )
            verifyDb.version = originalVersion
            val targetTableCount = countTables(verifyDb)
            verifyDb.close()
            verifyDb = null

            if (targetTableCount < sourceTableCount || targetTableCount <= 0) {
                deleteWithSidecars(tempEncrypted)
                return DatabaseMigrationStatus.Failed(
                    "Encrypted database table count mismatch (source=$sourceTableCount, target=$targetTableCount)."
                )
            }

            // Atomic swap while retaining temporary backup until swap succeeds
            if (!canonicalDb.renameTo(backupPlaintext)) {
                deleteWithSidecars(tempEncrypted)
                return DatabaseMigrationStatus.Failed("Could not stage original database for swap.")
            }
            if (!tempEncrypted.renameTo(canonicalDb)) {
                backupPlaintext.renameTo(canonicalDb)
                deleteWithSidecars(tempEncrypted)
                return DatabaseMigrationStatus.Failed("Could not move encrypted database into place.")
            }

            // Remove unencrypted backup and stale WAL/SHM/journal sidecar files
            deleteWithSidecars(backupPlaintext)
            removeSqliteSidecars(canonicalDb)
            DatabaseMigrationStatus.MigratedSuccessfully
        } catch (e: Exception) {
            if (attached) {
                runCatching { sourceDb?.rawExecSQL("DETACH DATABASE encrypted;") }
            }
            runCatching { sourceDb?.close() }
            runCatching { verifyDb?.close() }
            deleteWithSidecars(tempEncrypted)
            if (backupPlaintext.exists() && !canonicalDb.exists()) {
                backupPlaintext.renameTo(canonicalDb)
            }
            DatabaseMigrationStatus.Failed(e.message ?: "Unknown database encryption migration error.")
        }
    }

    private fun countTables(db: SQLiteDatabase): Int {
        return db.rawQuery(
            "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'",
            null
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun isDatabaseAttached(db: SQLiteDatabase, schemaName: String): Boolean {
        return db.rawQuery("PRAGMA database_list;", null).use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.columnCount > 1 && cursor.getString(1) == schemaName) {
                    return@use true
                }
            }
            false
        }
    }

    private fun deleteWithSidecars(file: File) {
        if (file.exists()) file.delete()
        removeSqliteSidecars(file)
    }

    private fun removeSqliteSidecars(dbFile: File) {
        val suffixes = listOf("-wal", "-shm", "-journal")
        for (suffix in suffixes) {
            val sidecar = File(dbFile.parentFile, dbFile.name + suffix)
            if (sidecar.exists()) {
                sidecar.delete()
            }
        }
    }
}
