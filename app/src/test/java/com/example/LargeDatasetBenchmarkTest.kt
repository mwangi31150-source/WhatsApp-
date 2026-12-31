package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.contacts.ContactImportProcessor
import com.example.contacts.CsvContactParser
import com.example.contacts.RawImportedContact
import com.example.data.AppDatabase
import com.example.data.ContactRepository
import com.example.data.ImportSourceType
import com.example.export.VcfExporter
import com.example.export.VcfWriteResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.charset.StandardCharsets
import kotlin.system.measureTimeMillis

/**
 * Benchmarks and verifies Stage 5 scale handling for 100, 1,000, 5,000, and 10,000 contacts:
 * - Chunked Room DB import transactions
 * - Duplicate detection & skip-unchanged-update optimization
 * - SQL aggregate stats & SQL-level pagination (LIMIT 100 / 200)
 * - Streaming CSV parsing (BufferedReader)
 * - Combined UTF-8 vCard 3.0 VCF export
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LargeDatasetBenchmarkTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: ContactRepository
    private val dbName = "stage5_scale_bench.db"

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
        database = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
        repository = ContactRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(dbName)
    }

    private fun generateIncoming(count: Int, duplicateRatioPercent: Int = 10): List<RawImportedContact> {
        val uniqueCount = (count * (100 - duplicateRatioPercent) / 100).coerceAtLeast(1)
        return (0 until count).map { i ->
            val idx = if (i < uniqueCount) i else (i % uniqueCount)
            val suffix = idx.toString().padStart(8, '0')
            val phone = when (i % 3) {
                0 -> "07$suffix"
                1 -> "+2547$suffix"
                else -> "2547$suffix"
            }
            RawImportedContact(
                name = "User $idx",
                rawPhone = phone,
                sourceGroup = if (i % 2 == 0) "Nairobi Field" else "Mombasa Hub"
            )
        }
    }

    @Test
    fun `scale test 100 contacts import pagination stats and vcf export`() = runTest {
        verifyScaleDataset(100)
    }

    @Test
    fun `scale test 1000 contacts import pagination stats and vcf export`() = runTest {
        verifyScaleDataset(1_000)
    }

    @Test
    fun `scale test 5000 contacts import pagination stats and vcf export`() = runTest {
        verifyScaleDataset(5_000)
    }

    @Test
    fun `scale test 10000 contacts import pagination stats and vcf export`() = runTest {
        verifyScaleDataset(10_000)
    }

    @Test
    fun `duplicate re-import produces zero redundant updates when fields are unchanged`() = runTest {
        val initial = (0 until 500).map { i ->
            val suffix = i.toString().padStart(8, '0')
            RawImportedContact("Contact $i", "07$suffix", "SameGroup", "SameNote")
        }
        repository.importContacts(initial, ImportSourceType.CSV, "SameGroup")

        val snapshot = database.contactDao().getValidContactsSnapshot()
        val plan = ContactImportProcessor.buildImportPlan(
            existingContacts = snapshot,
            incoming = initial,
            fallbackSourceGroup = "SameGroup"
        )
        assertEquals(0, plan.uniqueValidAdded)
        assertEquals(500, plan.duplicatesRemoved)
        assertEquals("Unchanged duplicates should produce 0 SQLite updates", 0, plan.toUpdate.size)
        assertEquals(0, plan.toInsert.size)
    }

    @Test
    fun `streaming csv reader parses 10000 rows cleanly`() {
        val csvBuilder = StringBuilder("name,phone,group\n")
        for (i in 0 until 10_000) {
            val suffix = i.toString().padStart(8, '0')
            csvBuilder.append("Person ").append(i).append(",07").append(suffix).append(",Scale Group\n")
        }
        var parsedSize = 0
        val ms = measureTimeMillis {
            val parsed = BufferedReader(StringReader(csvBuilder.toString())).use { reader ->
                CsvContactParser.parseCsvReader(reader)
            }
            parsedSize = parsed.size
        }
        println("STAGE5_BENCH csv_stream_10000=${ms}ms rows=$parsedSize")
        assertEquals(10_000, parsedSize)
    }

    private suspend fun verifyScaleDataset(totalRows: Int) {
        val incoming = generateIncoming(totalRows, duplicateRatioPercent = 10)
        val expectedUnique = (totalRows * 90 / 100).coerceAtLeast(1)
        val expectedDups = totalRows - expectedUnique

        var importOutcomeTotal = 0
        val importMs = measureTimeMillis {
            val outcome = repository.importContacts(incoming, ImportSourceType.CSV, "Fallback")
            importOutcomeTotal = outcome.totalRows
            assertEquals(expectedUnique, outcome.uniqueAdded)
            assertEquals(expectedDups, outcome.duplicatesRemoved)
            assertEquals(0, outcome.invalidCount)
        }
        assertEquals(totalRows, importOutcomeTotal)

        // Verify SQL aggregate stats
        val statsMs = measureTimeMillis {
            val stats = repository.contactStats.first()
            assertEquals(expectedUnique, stats.totalCount)
            assertEquals(expectedUnique, stats.validCount)
            assertEquals(0, stats.approvedCount)
            assertEquals(0, stats.invalidCount)
        }

        // Verify SQL-level pagination bounds in-memory list strictly to page size
        val page1Ms = measureTimeMillis {
            val page1 = repository.observeContactsPage(ContactRepository.FILTER_ALL, 100).first()
            assertEquals(expectedUnique.coerceAtMost(100), page1.size)
        }

        if (expectedUnique > 100) {
            val page2 = repository.observeContactsPage(ContactRepository.FILTER_ALL, 200).first()
            assertEquals(expectedUnique.coerceAtMost(200), page2.size)
        }

        // Approve all valid and verify combined VCF export
        val approveMs = measureTimeMillis {
            val approved = repository.approveAllValid()
            assertEquals(expectedUnique, approved)
        }

        val exportMs = measureTimeMillis {
            val approvedSnapshot = repository.getApprovedValidSnapshot(selectedOnly = false)
            assertEquals(expectedUnique, approvedSnapshot.size)
            val plan = VcfExporter.buildExportPlan(approvedSnapshot)
            val out = ByteArrayOutputStream(expectedUnique * 140)
            val result = VcfExporter.writeVcfToStream(plan, out, "bench_$totalRows.vcf")
            assertTrue(result is VcfWriteResult.Success)
            val bytes = (result as VcfWriteResult.Success).bytesWritten
            assertTrue(bytes > 0)
            // Sanity check start/end vCard tags
            val sample = out.toString(StandardCharsets.UTF_8.name())
            assertTrue(sample.startsWith("BEGIN:VCARD\r\n"))
            assertTrue(sample.endsWith("END:VCARD\r\n"))
        }

        println(
            "STAGE5_BENCH n=$totalRows unique=$expectedUnique dups=$expectedDups " +
                "import=${importMs}ms stats=${statsMs}ms page1=${page1Ms}ms approve=${approveMs}ms vcf=${exportMs}ms"
        )
    }
}
