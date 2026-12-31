package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.contacts.RawImportedContact
import com.example.data.AppDatabase
import com.example.data.ContactRepository
import com.example.data.CorrectionOutcome
import com.example.data.ImportSourceType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContactPersistenceTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: ContactRepository
    private val dbFileName = "test_stage3_contacts.db"

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbFileName)
        database = openDiskDatabase()
        repository = ContactRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(dbFileName)
    }

    private fun openDiskDatabase(): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbFileName)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
    }

    @Test
    fun `imported contacts and summaries persist across database reopen`() = runTest {
        val outcome = repository.importContacts(
            incoming = listOf(
                RawImportedContact("Grace", "0712345678", "Nairobi Team"),
                RawImportedContact("Grace Copy", "+254712345678", "Events"),
                RawImportedContact("Incomplete", "0712", "Events")
            ),
            sourceType = ImportSourceType.CSV,
            fallbackSourceGroup = "Default"
        )
        assertEquals(1, outcome.uniqueAdded)
        assertEquals(1, outcome.duplicatesRemoved)
        assertEquals(1, outcome.invalidCount)

        // Simulate app restart by closing and reopening the Room SQLite database
        database.close()
        database = openDiskDatabase()
        repository = ContactRepository(database)

        val contacts = repository.allContacts.first()
        assertEquals(2, contacts.size)

        val grace = contacts.first { it.isValid }
        assertEquals("+254712345678", grace.normalizedPhone)
        assertEquals(listOf("Nairobi Team", "Events"), grace.sourceGroupList)

        val invalid = contacts.first { !it.isValid }
        assertEquals("0712", invalid.rawPhone)

        val summaries = repository.importSummaries.first()
        assertEquals(1, summaries.size)
        assertEquals(3, summaries.first().totalRows)
        assertEquals(1, summaries.first().duplicatesRemoved)
        assertEquals(1, summaries.first().invalidCount)
    }

    @Test
    fun `manual correction validates invalid number and merges duplicate into existing contact`() = runTest {
        repository.importContacts(
            incoming = listOf(
                RawImportedContact("Alice", "0722000111", "Group One"),
                RawImportedContact("Alice Typo", "072200011", "Group Two"),
                RawImportedContact("Bob Typo", "011055", "Group Three")
            ),
            sourceType = ImportSourceType.MANUAL
        )

        val initial = repository.allContacts.first()
        val bobInvalid = initial.first { it.name == "Bob Typo" }
        val bobResult = repository.correctContact(
            contact = bobInvalid,
            newName = "Bob",
            newRawPhone = "0110555666",
            newSourceGroup = "Group Three",
            newNotes = "Fixed typo"
        )
        assertTrue(bobResult is CorrectionOutcome.Updated)
        assertTrue((bobResult as CorrectionOutcome.Updated).contact.isValid)
        assertEquals("+254110555666", bobResult.contact.normalizedPhone)

        // Correcting Alice Typo to match existing Alice should safely merge & preserve groups
        val aliceInvalid = repository.allContacts.first().first { it.name == "Alice Typo" }
        val mergeResult = repository.correctContact(
            contact = aliceInvalid,
            newName = "Alice",
            newRawPhone = "+254 722 000 111",
            newSourceGroup = "Group Two",
            newNotes = "Merged after fix"
        )
        assertTrue(mergeResult is CorrectionOutcome.MergedIntoExisting)
        val merged = (mergeResult as CorrectionOutcome.MergedIntoExisting).mergedContact
        assertEquals(listOf("Group One", "Group Two"), merged.sourceGroupList)

        val afterAll = repository.allContacts.first()
        assertEquals(2, afterAll.size)
        assertTrue(afterAll.all { it.isValid })
    }

    @Test
    fun `selection select all deselect all and delete selected work properly`() = runTest {
        repository.importContacts(
            incoming = listOf(
                RawImportedContact("One", "0700111222", "G1"),
                RawImportedContact("Two", "0700333444", "G1")
            ),
            sourceType = ImportSourceType.MANUAL
        )

        repository.selectAll()
        assertTrue(repository.allContacts.first().all { it.isSelected })

        repository.deselectAll()
        assertTrue(repository.allContacts.first().none { it.isSelected })

        val first = repository.allContacts.first().first()
        repository.toggleSelection(first)
        assertEquals(1, repository.allContacts.first().count { it.isSelected })

        val deleted = repository.deleteSelected()
        assertEquals(1, deleted)
        val remaining = repository.allContacts.first()
        assertEquals(1, remaining.size)
        assertFalse(remaining.first().id == first.id)
    }

    @Test
    fun `approval toggles exclude invalid contacts and persist across reopen alongside export history`() = runTest {
        repository.importContacts(
            incoming = listOf(
                RawImportedContact("Valid One", "0712345678", "Group A"),
                RawImportedContact("Valid Two", "0112345678", "Group A"),
                RawImportedContact("Bad Num", "0712", "Group A")
            ),
            sourceType = ImportSourceType.MANUAL
        )

        repository.selectAll()
        val approvedSelected = repository.approveSelected()
        assertEquals(2, approvedSelected)

        val afterApprove = repository.allContacts.first()
        assertTrue(afterApprove.filter { it.isValid }.all { it.isApproved })
        assertTrue(afterApprove.filter { !it.isValid }.none { it.isApproved })

        val bad = afterApprove.first { !it.isValid }
        repository.toggleApproved(bad)
        assertFalse(repository.allContacts.first().first { it.id == bad.id }.isApproved)

        val validOne = afterApprove.first { it.name == "Valid One" }
        repository.toggleApproved(validOne)

        repository.recordExportHistory(
            exportType = com.example.data.ExportActionType.VCF_EXPORT,
            exportedCount = 1,
            skippedDuplicates = 2,
            invalidExcluded = 1,
            destinationLabel = "VCF File • WhatsApp_Contacts_2026-12-22.vcf"
        )

        database.close()
        database = openDiskDatabase()
        repository = ContactRepository(database)

        val reopened = repository.allContacts.first()
        assertFalse(reopened.first { it.name == "Valid One" }.isApproved)
        assertTrue(reopened.first { it.name == "Valid Two" }.isApproved)

        val history = repository.exportHistory.first()
        assertEquals(1, history.size)
        assertEquals(1, history.first().exportedCount)
        assertEquals(2, history.first().skippedDuplicates)
        assertEquals(1, history.first().invalidExcluded)
        // Ensure privacy-minimal summary contains no personal names or phone numbers
        assertFalse(history.first().destinationLabel.contains("Valid One"))
        assertFalse(history.first().destinationLabel.contains("0712345678"))
        assertFalse(history.first().destinationLabel.contains("+254"))

        repository.deleteExportHistoryEntry(history.first())
        assertTrue(repository.exportHistory.first().isEmpty())
    }

    @Test
    fun `migration 2 to 3 preserves Stage 3 contacts with isApproved default 0 and creates export_history`() = runTest {
        val migrateDbName = "test_migration_2_3.db"
        context.deleteDatabase(migrateDbName)

        // Create a Stage 3 (v2) SQLite schema manually
        val rawDb = context.openOrCreateDatabase(migrateDbName, Context.MODE_PRIVATE, null)
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `discovered_groups` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `targetPackage` TEXT NOT NULL,
                `discoveryStatus` TEXT NOT NULL,
                `isSelected` INTEGER NOT NULL,
                `isProcessed` INTEGER NOT NULL,
                `notes` TEXT NOT NULL,
                `createdAtMillis` INTEGER NOT NULL,
                `lastSelectedAtMillis` INTEGER,
                `processedAtMillis` INTEGER
            )
            """.trimIndent()
        )
        rawDb.execSQL(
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
        rawDb.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_contacts_normalizedPhone` ON `contacts` (`normalizedPhone`)"
        )
        rawDb.execSQL(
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
        rawDb.execSQL(
            """
            INSERT INTO `contacts` (
                `name`, `rawPhone`, `normalizedPhone`, `isValid`, `validationMessage`,
                `sourceGroups`, `notes`, `isSelected`, `importedAtMillis`, `updatedAtMillis`
            ) VALUES (
                'Legacy User', '0722111222', '+254722111222', 1, '', 'Old Group', '', 1, 1000, 1000
            )
            """.trimIndent()
        )
        rawDb.version = 2
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, migrateDbName)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
        try {
            val migratedRepo = ContactRepository(migratedDb)
            val contacts = migratedRepo.allContacts.first()
            assertEquals(1, contacts.size)
            assertEquals("Legacy User", contacts.first().name)
            assertEquals("+254722111222", contacts.first().normalizedPhone)
            assertFalse(contacts.first().isApproved)
            assertTrue(migratedRepo.exportHistory.first().isEmpty())
        } finally {
            migratedDb.close()
            context.deleteDatabase(migrateDbName)
        }
    }
}
