package com.example.export

import com.example.contacts.KenyanPhoneNormalizer
import com.example.data.ContactEntity
import java.io.BufferedWriter
import java.io.IOException
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VcfExportPlan(
    val contactsToExport: List<ContactEntity>,
    val totalApprovedInput: Int,
    val exportedCount: Int,
    val skippedDuplicates: Int,
    val invalidExcluded: Int
)

sealed class VcfWriteResult {
    data class Success(
        val plan: VcfExportPlan,
        val fileName: String,
        val bytesWritten: Long
    ) : VcfWriteResult()

    data class Failure(
        val message: String,
        val interrupted: Boolean = false
    ) : VcfWriteResult()
}

/**
 * Generates standards-compliant RFC 2426 vCard 3.0 files in UTF-8 with CRLF line endings,
 * proper escaping of special characters, and UTF-8 safe line folding.
 * Universally compatible with Samsung Contacts, Google Contacts, and iOS.
 */
object VcfExporter {

    private const val CRLF = "\r\n"
    private const val MAX_LINE_OCTETS = 75

    fun buildDefaultFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val datePart = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
        return "WhatsApp_Contacts_$datePart.vcf"
    }

    /**
     * Filters strictly to approved contacts, excludes invalid entries, and removes duplicates
     * by normalized Kenyan phone number so no duplicate vCards are ever written.
     */
    fun buildExportPlan(
        candidates: List<ContactEntity>,
        totalInvalidInSource: Int = 0
    ): VcfExportPlan {
        val approved = candidates.filter { it.isApproved }
        val seenPhones = HashSet<String>()
        val uniqueValid = ArrayList<ContactEntity>(approved.size)
        var skippedDuplicates = 0
        var invalidExcluded = totalInvalidInSource

        for (contact in approved) {
            if (!contact.isValid || contact.normalizedPhone.isBlank()) {
                invalidExcluded++
                continue
            }
            val normalizedCheck = KenyanPhoneNormalizer.normalize(contact.normalizedPhone)
            if (!normalizedCheck.isValid) {
                invalidExcluded++
                continue
            }
            val key = normalizedCheck.normalizedNumber
            if (seenPhones.add(key)) {
                uniqueValid.add(contact.copy(normalizedPhone = key))
            } else {
                skippedDuplicates++
            }
        }

        return VcfExportPlan(
            contactsToExport = uniqueValid,
            totalApprovedInput = approved.size,
            exportedCount = uniqueValid.size,
            skippedDuplicates = skippedDuplicates,
            invalidExcluded = invalidExcluded
        )
    }

    /**
     * Renders a single contact into an RFC 2426 vCard 3.0 block with CRLF line endings.
     */
    fun formatVCard(contact: ContactEntity): String {
        val phone = contact.normalizedPhone.ifBlank {
            KenyanPhoneNormalizer.normalize(contact.rawPhone).normalizedNumber
        }
        val cleanName = contact.name.trim().ifEmpty { phone }
        val (firstName, lastName) = splitName(cleanName)

        val escapedFn = escapeVCardValue(cleanName)
        val escapedN = "${escapeVCardValue(lastName)};${escapeVCardValue(firstName)};;;"
        val escapedNote = buildNoteText(contact)?.let { escapeVCardValue(it) }

        return buildString {
            append("BEGIN:VCARD").append(CRLF)
            append("VERSION:3.0").append(CRLF)
            append(foldLine("N;CHARSET=UTF-8:$escapedN")).append(CRLF)
            append(foldLine("FN;CHARSET=UTF-8:$escapedFn")).append(CRLF)
            append(foldLine("TEL;TYPE=CELL,VOICE:$phone")).append(CRLF)
            if (!escapedNote.isNullOrBlank()) {
                append(foldLine("NOTE;CHARSET=UTF-8:$escapedNote")).append(CRLF)
            }
            append("END:VCARD").append(CRLF)
        }
    }

    /**
     * Streams the full combined VCF file in UTF-8. Supports large contact lists cleanly
     * and checks [isCancelled] between records so interrupted exports stop safely.
     */
    fun writeVcfToStream(
        plan: VcfExportPlan,
        outputStream: OutputStream,
        fileName: String,
        isCancelled: () -> Boolean = { false }
    ): VcfWriteResult {
        var bytesWritten = 0L
        return try {
            BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8), 16 * 1024).use { writer ->
                for (contact in plan.contactsToExport) {
                    if (isCancelled()) {
                        return VcfWriteResult.Failure(
                            message = "Export was interrupted before completion.",
                            interrupted = true
                        )
                    }
                    val card = formatVCard(contact)
                    writer.write(card)
                    bytesWritten += card.toByteArray(StandardCharsets.UTF_8).size
                }
                writer.flush()
            }
            VcfWriteResult.Success(
                plan = plan,
                fileName = fileName,
                bytesWritten = bytesWritten
            )
        } catch (e: IOException) {
            VcfWriteResult.Failure(
                message = "Export interrupted: ${e.message ?: "Unable to write VCF file."}",
                interrupted = true
            )
        } catch (e: SecurityException) {
            VcfWriteResult.Failure(
                message = "Permission denied while writing destination file.",
                interrupted = false
            )
        }
    }

    /**
     * Escapes RFC 2426 special characters: backslash, semicolon, comma, and newlines.
     */
    fun escapeVCardValue(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace("\r", "\\n")
            .replace(";", "\\;")
            .replace(",", "\\,")
    }

    /**
     * Folds long lines at 75 UTF-8 octets without ever splitting a multi-byte character.
     */
    fun foldLine(line: String): String {
        val rawBytes = line.toByteArray(StandardCharsets.UTF_8)
        if (rawBytes.size <= MAX_LINE_OCTETS) return line

        val result = StringBuilder()
        var currentLineBytes = 0
        var i = 0
        while (i < line.length) {
            val codePoint = line.codePointAt(i)
            val charStr = String(Character.toChars(codePoint))
            val charByteLen = charStr.toByteArray(StandardCharsets.UTF_8).size
            val limit = if (result.isEmpty()) MAX_LINE_OCTETS else MAX_LINE_OCTETS - 1

            if (currentLineBytes > 0 && currentLineBytes + charByteLen > limit) {
                result.append(CRLF).append(' ')
                currentLineBytes = 0
            }
            result.append(charStr)
            currentLineBytes += charByteLen
            i += Character.charCount(codePoint)
        }
        return result.toString()
    }

    private fun splitName(fullName: String): Pair<String, String> {
        val parts = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "" to ""
            parts.size == 1 -> parts[0] to ""
            else -> parts.dropLast(1).joinToString(" ") to parts.last()
        }
    }

    private fun buildNoteText(contact: ContactEntity): String? {
        val parts = mutableListOf<String>()
        if (contact.sourceGroupList.isNotEmpty()) {
            parts.add("Groups: ${contact.sourceGroupList.joinToString(", ")}")
        }
        if (contact.notes.isNotBlank()) {
            parts.add(contact.notes.trim())
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" | ")
    }
}
