package com.example.contacts

import java.io.BufferedReader
import java.io.StringReader

/**
 * Lightweight raw contact parsed from manual entry, CSV import, bulk paste, or contact picker.
 */
data class RawImportedContact(
    val name: String,
    val rawPhone: String,
    val sourceGroup: String = "",
    val notes: String = ""
)

/**
 * Pure Kotlin CSV & bulk text parser with RFC-4180 quote handling, BOM stripping,
 * delimiter detection (comma/semicolon/tab), flexible header matching, and low-memory streaming.
 */
object CsvContactParser {

    private val nameHeaders = setOf("name", "fullname", "full name", "contact", "contact name", "person")
    private val namePartHeaders = listOf("first name", "middle name", "last name")
    private val phoneHeaders = setOf(
        "phone", "phone number", "phonenumber", "number", "mobile", "tel", "telephone", "whatsapp"
    )
    private val googlePhoneHeader = Regex("^phone \\d+ - value$")
    private val groupHeaders = setOf(
        "group", "group name", "source", "source group", "label", "labels", "group membership"
    )
    private val notesHeaders = setOf("note", "notes", "comment", "comments")

    /** Google Contacts joins several values in one cell with this separator. */
    private const val GOOGLE_MULTI_VALUE = ":::"

    /** Longest quoted field, in lines, before a quote is treated as a stray character. */
    private const val MAX_RECORD_LINES = 50

    fun parseCsv(content: String): List<RawImportedContact> {
        if (content.isBlank()) return emptyList()
        return BufferedReader(StringReader(content)).use { parseCsvReader(it) }
    }

    /**
     * Streams a CSV file record-by-record without allocating a full-file raw String or line array.
     * A quoted field may span several lines.
     */
    fun parseCsvReader(reader: BufferedReader): List<RawImportedContact> {
        val pending = ArrayDeque<String>()
        fun nextLine(): String? = pending.removeFirstOrNull() ?: reader.readLine()

        var delimiter = ','

        fun nextRecord(): String? {
            var first: String
            do {
                first = nextLine()?.removePrefix("\uFEFF") ?: return null
            } while (first.isBlank())

            if (!endsInsideQuotes(first, delimiter)) return first

            val extra = ArrayList<String>()
            val record = StringBuilder(first)
            while (extra.size < MAX_RECORD_LINES) {
                val line = nextLine() ?: break
                extra.add(line)
                record.append('\n').append(line)
                if (!endsInsideQuotes(record, delimiter)) return record.toString()
            }
            // The quote never closed: keep the first line alone and re-read the rest normally.
            for (i in extra.indices.reversed()) pending.addFirst(extra[i])
            return first
        }

        var firstLine: String
        do {
            firstLine = nextLine()?.removePrefix("\uFEFF") ?: return emptyList()
        } while (firstLine.isBlank())
        delimiter = detectDelimiter(firstLine)
        pending.addFirst(firstLine)

        val headerOrFirst = nextRecord() ?: return emptyList()
        val lowerHeaders = splitCsvLine(headerOrFirst, delimiter).map { it.trim().lowercase() }

        val hasHeaderRow = lowerHeaders.any {
            it in phoneHeaders || it in nameHeaders || it in groupHeaders ||
                it in namePartHeaders || googlePhoneHeader.matches(it)
        }

        val results = ArrayList<RawImportedContact>()

        if (!hasHeaderRow) {
            var record: String? = headerOrFirst
            while (record != null) {
                parseHeaderlessRecord(record, delimiter)?.let(results::add)
                // Pasted lists can mix layouts, so the delimiter is chosen for each line.
                record = nextLine()
                while (record != null && record.isBlank()) record = nextLine()
                if (record != null) delimiter = detectDelimiter(record)
            }
            return results
        }

        val nameIdx = lowerHeaders.indexOfFirst { it in nameHeaders }
        val namePartIdx = namePartHeaders.map { lowerHeaders.indexOf(it) }.filter { it >= 0 }
        val googlePhoneIdx = lowerHeaders.indices.filter { googlePhoneHeader.matches(lowerHeaders[it]) }
        val phoneIdx = lowerHeaders.indexOfFirst { it in phoneHeaders }
        val groupIdx = lowerHeaders.indexOfFirst { it in groupHeaders }
        val notesIdx = lowerHeaders.indexOfFirst { it in notesHeaders }
        val fallbackPhoneIdx = if (lowerHeaders.size > 1 && nameIdx == 0) 1 else 0
        val phoneColumns = when {
            googlePhoneIdx.isNotEmpty() -> googlePhoneIdx
            phoneIdx >= 0 -> listOf(phoneIdx)
            else -> listOf(fallbackPhoneIdx)
        }

        while (true) {
            val record = nextRecord() ?: break
            val cols = splitCsvLine(record, delimiter)
            fun cell(i: Int) = cols.getOrNull(i)?.trim().orEmpty()

            val name = cell(nameIdx).ifEmpty {
                namePartIdx.map(::cell).filter { it.isNotEmpty() }.joinToString(" ")
            }
            val group = cleanGroups(cell(groupIdx))
            val notes = cell(notesIdx)
            val phones = phoneColumns
                .flatMap { cell(it).split(GOOGLE_MULTI_VALUE) }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            if (phones.isEmpty() && name.isEmpty()) continue
            for (phone in phones.ifEmpty { listOf("") }) {
                results.add(RawImportedContact(name = name, rawPhone = phone, sourceGroup = group, notes = notes))
            }
        }
        return results
    }

    /** "phone", "name,phone", "phone,name" or "name,phone,group,notes", decided per line. */
    private fun parseHeaderlessRecord(record: String, delimiter: Char): RawImportedContact? {
        val cols = splitCsvLine(record, delimiter).map { it.trim() }
        if (cols.all { it.isEmpty() }) return null
        if (cols.size == 1) return RawImportedContact(name = "", rawPhone = cols[0])

        fun isValid(s: String) = KenyanPhoneNormalizer.normalize(s).isValid
        val phoneFirst = when {
            isValid(cols[0]) -> true
            isValid(cols[1]) -> false
            else -> cols[0].count { it.isDigit() } > cols[1].count { it.isDigit() }
        }
        return RawImportedContact(
            name = cols[if (phoneFirst) 1 else 0],
            rawPhone = cols[if (phoneFirst) 0 else 1],
            sourceGroup = cols.getOrElse(2) { "" },
            notes = cols.getOrElse(3) { "" }
        )
    }

    /** Turns Google's "* myContacts ::: Friends" into the app's group encoding. */
    private fun cleanGroups(raw: String): String {
        if (GOOGLE_MULTI_VALUE !in raw && !raw.startsWith("* ")) return raw
        return raw.split(GOOGLE_MULTI_VALUE)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("* ") }
            .joinToString(ContactImportProcessor.GROUP_DELIMITER)
    }

    /** True when [text] stops inside a field that was opened with a quote. */
    private fun endsInsideQuotes(text: CharSequence, delimiter: Char): Boolean {
        var inQuotes = false
        var atFieldStart = true
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') i++ else inQuotes = false
                }
            } else if (ch == '"' && atFieldStart) {
                inQuotes = true
            }
            atFieldStart = !inQuotes && (ch == delimiter || (atFieldStart && ch == ' '))
            i++
        }
        return inQuotes
    }

    /**
     * Parses free-form pasted text where each line is a phone number or "Name, Phone".
     */
    fun parseBulkText(text: String): List<RawImportedContact> {
        return parseCsv(text)
    }

    private fun detectDelimiter(sampleLine: String): Char {
        val commas = sampleLine.count { it == ',' }
        val semicolons = sampleLine.count { it == ';' }
        val tabs = sampleLine.count { it == '\t' }
        return when {
            semicolons > commas && semicolons >= tabs -> ';'
            tabs > commas && tabs > semicolons -> '\t'
            else -> ','
        }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
