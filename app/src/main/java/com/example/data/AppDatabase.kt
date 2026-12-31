package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        GroupEntity::class,
        ContactEntity::class,
        ImportSummaryEntity::class,
        ExportHistoryEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun groupDao(): GroupDao
    abstract fun contactDao(): ContactDao

    companion object {
        private const val DATABASE_NAME = "whatsapp_contact_collector.db"

        /**
         * Safely upgrades Stage 2 database (v1) to Stage 3 (v2) while preserving all existing groups.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `contacts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `rawPhone` TEXT NOT NULL,
                        `normalizedPhone` TEXT NOT NULL,
                        `isValid` INTEGER NOT NULL,
                        `validationMessage` TEXT NOT NULL,
                        `sourceGroups` TEXT NOT NULL,
                        `isSelected` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `importedAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_contacts_normalizedPhone` ON `contacts` (`normalizedPhone`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `import_summaries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `sourceGroup` TEXT NOT NULL,
                        `totalRows` INTEGER NOT NULL,
                        `uniqueAdded` INTEGER NOT NULL,
                        `duplicatesRemoved` INTEGER NOT NULL,
                        `invalidCount` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Safely upgrades Stage 3 database (v2) to Stage 4 (v3):
         * adds explicit isApproved flag on contacts and creates privacy-minimal export_history table.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `contacts` ADD COLUMN `isApproved` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `export_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `exportType` TEXT NOT NULL,
                        `exportedCount` INTEGER NOT NULL,
                        `skippedDuplicates` INTEGER NOT NULL,
                        `invalidExcluded` INTEGER NOT NULL,
                        `destinationLabel` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Safely upgrades Stage 4 database (v3) to Stage 5 (v4):
         * adds composite index for fast paginated sorting & filtering on 10,000+ contacts.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_contacts_isValid_isApproved_isSelected_updatedAtMillis` " +
                        "ON `contacts` (`isValid`, `isApproved`, `isSelected`, `updatedAtMillis`)"
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        @Volatile
        var isDatabaseEncrypted: Boolean = false
            private set

        @Volatile
        var encryptionStatusDetail: String = "Checking local storage encryption…"
            private set

        fun getDatabaseFile(context: Context): java.io.File =
            context.applicationContext.getDatabasePath(DATABASE_NAME)

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildEncryptedDatabase(context.applicationContext).also { instance = it }
            }
        }

        private fun buildEncryptedDatabase(appContext: Context): AppDatabase {
            val dbFile = appContext.getDatabasePath(DATABASE_NAME)
            dbFile.parentFile?.mkdirs()

            val cipherLoaded = runCatching {
                System.loadLibrary("sqlcipher")
                true
            }.getOrDefault(false)

            if (cipherLoaded) {
                val rawSecret = com.example.security.DatabaseKeyManager.getOrCreatePassphrase(appContext)
                val passphraseHex = com.example.security.DatabaseKeyManager.toHexPassphrase(rawSecret)
                val passphraseBytes = passphraseHex.toByteArray(Charsets.US_ASCII)
                rawSecret.fill(0)

                return try {
                    val migrationStatus = com.example.security.DatabaseEncryptionMigrator
                        .migrateToEncryptedIfNeeded(dbFile, passphraseBytes)

                    when (migrationStatus) {
                        is com.example.security.DatabaseMigrationStatus.Failed -> {
                            // Never wipe data or crash the app on launch if an existing legacy plaintext DB
                            // cannot be migrated in-place right now; preserve it and report honestly.
                            android.util.Log.w(
                                "AppDatabase",
                                "Database encryption migration deferred (original data preserved): ${migrationStatus.reason}"
                            )
                            isDatabaseEncrypted = false
                            encryptionStatusDetail =
                                "App-private storage active (encryption migration deferred safely; existing records preserved)"
                            Room.databaseBuilder(appContext, AppDatabase::class.java, DATABASE_NAME)
                                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                                .build()
                        }

                        com.example.security.DatabaseMigrationStatus.MigratedSuccessfully -> {
                            encryptionStatusDetail =
                                "Encrypted with SQLCipher (AES-256) • Migrated safely • Keystore-protected"
                            openEncryptedRoom(appContext, passphraseBytes)
                        }

                        com.example.security.DatabaseMigrationStatus.AlreadyEncrypted,
                        com.example.security.DatabaseMigrationStatus.NotNeeded -> {
                            encryptionStatusDetail =
                                "Encrypted with SQLCipher (AES-256) • Keystore-protected"
                            openEncryptedRoom(appContext, passphraseBytes)
                        }
                    }
                } finally {
                    passphraseBytes.fill(0)
                }
            }

            // Fail closed if an existing database is already encrypted (never downgrade or wipe user records)
            if (dbFile.exists() &&
                dbFile.length() > 0L &&
                !com.example.security.DatabaseEncryptionMigrator.isUnencryptedSqliteFile(dbFile)
            ) {
                throw IllegalStateException("SQLCipher native library unavailable for encrypted database.")
            }

            isDatabaseEncrypted = false
            encryptionStatusDetail = "App-private storage active (native SQLCipher unavailable in this runtime)"
            return Room.databaseBuilder(appContext, AppDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
        }

        private fun openEncryptedRoom(appContext: Context, passphraseBytes: ByteArray): AppDatabase {
            val factory = net.zetetic.database.sqlcipher.SupportOpenHelperFactory(passphraseBytes.copyOf())
            isDatabaseEncrypted = true
            return Room.databaseBuilder(appContext, AppDatabase::class.java, DATABASE_NAME)
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
        }
    }
}
