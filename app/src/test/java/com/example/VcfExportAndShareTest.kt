package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.data.ContactEntity
import com.example.export.VcfExporter
import com.example.export.VcfShareHelper
import com.example.export.VcfWriteResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VcfExportAndShareTest {

    private fun sampleContact(
        id: Long,
        name: String,
        rawPhone: String,
        normalizedPhone: String,
        isValid: Boolean = true,
        isApproved: Boolean = true,
        sourceGroups: String = "Nairobi Team",
        notes: String = ""
    ) = ContactEntity(
        id = id,
        name = name,
        rawPhone = rawPhone,
        normalizedPhone = normalizedPhone,
        isValid = isValid,
        validationMessage = if (isValid) "" else "Invalid",
        sourceGroups = sourceGroups,
        notes = notes,
        isSelected = true,
        isApproved = isApproved
    )

    @Test
    fun `default filename matches WhatsApp_Contacts_YYYY-MM-DD pattern`() {
        val name = VcfExporter.buildDefaultFileName()
        assertTrue("Expected dated VCF filename, got: $name", name.matches(Regex("""WhatsApp_Contacts_\d{4}-\d{2}-\d{2}\.vcf""")))
    }

    @Test
    fun `buildExportPlan excludes unapproved and invalid entries and skips duplicates`() {
        val candidates = listOf(
            sampleContact(1, "Amina", "0712345678", "+254712345678", isValid = true, isApproved = true),
            sampleContact(2, "Amina Dup", "+254712345678", "+254712345678", isValid = true, isApproved = true),
            sampleContact(3, "Unapproved", "0722111222", "+254722111222", isValid = true, isApproved = false),
            sampleContact(4, "Invalid Approved", "0712", "", isValid = false, isApproved = true)
        )

        val plan = VcfExporter.buildExportPlan(candidates, totalInvalidInSource = 2)
        assertEquals(3, plan.totalApprovedInput)
        assertEquals(1, plan.exportedCount)
        assertEquals(1, plan.skippedDuplicates)
        assertEquals(3, plan.invalidExcluded)
        assertEquals("+254712345678", plan.contactsToExport.first().normalizedPhone)
    }

    @Test
    fun `formatVCard produces compliant vCard 3_0 with CRLF escaping and UTF-8 names`() {
        val contact = sampleContact(
            id = 10,
            name = "José; O'Connor, Mwangi \\ Jr. 🌟",
            rawPhone = "0712345678",
            normalizedPhone = "+254712345678",
            sourceGroups = "Team, Sales||VIP; Ops",
            notes = "Line1\nLine2"
        )

        val card = VcfExporter.formatVCard(contact)
        assertTrue(card.contains("BEGIN:VCARD\r\n"))
        assertTrue(card.contains("VERSION:3.0\r\n"))
        assertTrue(card.contains("TEL;TYPE=CELL,VOICE:+254712345678\r\n"))
        assertTrue(card.endsWith("END:VCARD\r\n"))

        // Unfold RFC 2426 folded lines for value assertions
        val unfolded = card.replace("\r\n ", "")
        assertTrue(unfolded.contains("FN;CHARSET=UTF-8:José\\; O'Connor\\, Mwangi \\\\ Jr. 🌟"))
        assertTrue(unfolded.contains("Line1\\nLine2"))
        assertTrue(unfolded.contains("VIP\\; Ops"))
    }

    @Test
    fun `foldLine never splits multi-byte UTF-8 characters`() {
        val longUtf8 = "FN;CHARSET=UTF-8:" + "é🌟日本語".repeat(20)
        val folded = VcfExporter.foldLine(longUtf8)
        val parts = folded.split("\r\n ")
        assertTrue("Expected folding for long UTF-8 line", parts.size > 1)
        // Re-join and verify exact round-trip without replacement characters
        val rejoined = parts.joinToString("")
        assertEquals(longUtf8, rejoined)
        assertFalse(rejoined.contains('\uFFFD'))
        parts.forEachIndexed { idx, part ->
            val byteLen = part.toByteArray(StandardCharsets.UTF_8).size
            val maxAllowed = if (idx == 0) 75 else 74
            assertTrue("Line $idx exceeded $maxAllowed UTF-8 octets ($byteLen)", byteLen <= maxAllowed)
        }
    }

    @Test
    fun `large contact list exports into a single combined UTF-8 VCF file`() {
        val contacts = (0 until 1200).map { index ->
            val suffix = index.toString().padStart(8, '0')
            sampleContact(
                id = index.toLong() + 1,
                name = "Contact $index",
                rawPhone = "07$suffix",
                normalizedPhone = "+2547$suffix"
            )
        }
        val plan = VcfExporter.buildExportPlan(contacts)
        val out = ByteArrayOutputStream()
        val result = VcfExporter.writeVcfToStream(plan, out, "WhatsApp_Contacts_2026-12-22.vcf")

        assertTrue(result is VcfWriteResult.Success)
        val success = result as VcfWriteResult.Success
        assertEquals(1200, success.plan.exportedCount)
        assertTrue(success.bytesWritten > 0)

        val content = out.toString(StandardCharsets.UTF_8.name())
        assertEquals(1200, Regex("BEGIN:VCARD").findAll(content).count())
        assertEquals(1200, Regex("END:VCARD").findAll(content).count())
    }

    @Test
    fun `interrupted export stops safely and returns Failure`() {
        val contacts = (0 until 50).map { index ->
            val suffix = index.toString().padStart(8, '0')
            sampleContact(index.toLong() + 1, "C$index", "07$suffix", "+2547$suffix")
        }
        val plan = VcfExporter.buildExportPlan(contacts)
        var calls = 0
        val out = ByteArrayOutputStream()
        val cancelResult = VcfExporter.writeVcfToStream(
            plan = plan,
            outputStream = out,
            fileName = "interrupted.vcf",
            isCancelled = {
                calls++
                calls >= 5
            }
        )
        assertTrue(cancelResult is VcfWriteResult.Failure)
        assertTrue((cancelResult as VcfWriteResult.Failure).interrupted)

        val ioFailStream = object : OutputStream() {
            override fun write(b: Int) {
                throw IOException("Disk full")
            }
        }
        val ioResult = VcfExporter.writeVcfToStream(plan, ioFailStream, "full.vcf")
        assertTrue(ioResult is VcfWriteResult.Failure)
        assertTrue((ioResult as VcfWriteResult.Failure).interrupted)
    }

    @Test
    fun `prepareShareFile creates private FileProvider URI and share intent grants read permission`() {
        // Clear FileProvider's static path cache across Robolectric temp dataDirs in the same JVM
        runCatching {
            val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val plan = VcfExporter.buildExportPlan(
            listOf(sampleContact(1, "Zuri", "0711223344", "+254711223344"))
        )

        val prepared = VcfShareHelper.prepareShareFile(
            context = context,
            plan = plan,
            fileName = "WhatsApp_Contacts_2026-12-22.vcf"
        )
        assertTrue("Expected share file prep to succeed: ${prepared.exceptionOrNull()}", prepared.isSuccess)
        val fileInfo = prepared.getOrThrow()
        assertTrue(fileInfo.file.exists())
        assertEquals("content", fileInfo.contentUri.scheme)
        assertTrue(fileInfo.contentUri.authority.orEmpty().endsWith(".fileprovider"))

        val chooser = VcfShareHelper.buildShareIntent(context, fileInfo.contentUri, "WhatsApp_Contacts_2026-12-22.vcf")
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue((chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        @Suppress("DEPRECATION")
        val targetIntent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(targetIntent)
        assertEquals(Intent.ACTION_SEND, targetIntent!!.action)
        assertEquals(VcfShareHelper.VCF_MIME_TYPE, targetIntent.type)
        assertNotNull(targetIntent.clipData)
        assertTrue((targetIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }
}
