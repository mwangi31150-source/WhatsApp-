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
    private val phoneHeaders = setOf(
        "phone", "phone number", "phonenumber", "number", "mobile", "tel", "telephone", "whatsapp"
    )
    private val groupHeaders = setOf("group", "group name", "source", "source group", "label")
    private val notesHeaders = setOf("note", "notes", "comment", "comments")

    fun parseCsv(content: String): List<RawImportedContact> {
        if (content.isBlank()) return emptyList()
        return BufferedReader(StringReader(content)).use { parseCsvReader(it) }
    }

    /**
     * Streams a CSV file line-by-line without allocating a full-file raw String or line array.
     */
    fun parseCsvReader(reader: BufferedReader): List<RawImportedContact> {
        var firstNonEmptyLine: String? = null
        while (true) {
            val rawLine = reader.readLine() ?: break
            val cleaned = rawLine.removePrefix("\uFEFF").trim()
            if (cleaned.isNotEmpty()) {
                firstNonEmptyLine = cleaned
                break
            }
        }
        val headerOrFirst = firstNonEmptyLine ?: return emptyList()

        val delimiter = detectDelimiter(headerOrFirst)
        val firstRow = splitCsvLine(headerOrFirst, delimiter).map { it.trim() }
        val lowerHeaders = firstRow.map { it.lowercase() }

        val hasHeaderRow = lowerHeaders.any { it in phoneHeaders || it in nameHeaders || it in groupHeaders }
        val nameIdx: Int
        val phoneIdx: Int
        val groupIdx: Int
        val notesIdx: Int

        if (hasHeaderRow) {
            nameIdx = lowerHeaders.indexOfFirst { it in nameHeaders }
            phoneIdx = lowerHeaders.indexOfFirst { it in phoneHeaders }
            groupIdx = lowerHeaders.indexOfFirst { it in groupHeaders }
            notesIdx = lowerHeaders.indexOfFirst { it in notesHeaders }
        } else {
            // Heuristic headerless row: support "phone", "name,phone", "phone,name", or "name,phone,group"
            val firstLooksPhone = firstRow.size == 1 ||
                (firstRow.isNotEmpty() && KenyanPhoneNormalizer.normalize(firstRow[0]).isValid)
            if (firstRow.size == 1) {
                nameIdx = -1
                phoneIdx = 0
                groupIdx = -1
                notesIdx = -1
            } else if (firstLooksPhone) {
                phoneIdx = 0
                nameIdx = 1
                groupIdx = if (firstRow.size >= 3) 2 else -1
                notesIdx = if (firstRow.size >= 4) 3 else -1
            } else {
                nameIdx = 0
                phoneIdx = 1
                groupIdx = if (firstRow.size >= 3) 2 else -1
                notesIdx = if (firstRow.size >= 4) 3 else -1
            }
        }

        val results = ArrayList<RawImportedContact>()
        val fallbackPhoneIdx = if (firstRow.size > 1 && nameIdx == 0) 1 else 0

        fun processLine(line: String) {
            val cols = splitCsvLine(line, delimiter)
            if (phoneIdx == -1) {
                val phone = cols.getOrNull(fallbackPhoneIdx)?.trim().orEmpty()
                val name = if (nameIdx >= 0) cols.getOrNull(nameIdx)?.trim().orEmpty() else ""
                if (phone.isNotEmpty() || name.isNotEmpty()) {
                    results.add(RawImportedContact(name = name, rawPhone = phone))
                }
            } else {
                val rawPhone = cols.getOrNull(phoneIdx)?.trim().orEmpty()
                val name = if (nameIdx >= 0) cols.getOrNull(nameIdx)?.trim().orEmpty() else ""
                val group = if (groupIdx >= 0) cols.getOrNull(groupIdx)?.trim().orEmpty() else ""
                val notes = if (notesIdx >= 0) cols.getOrNull(notesIdx)?.trim().orEmpty() else ""
                if (rawPhone.isNotEmpty() || name.isNotEmpty()) {
                    results.add(
                        RawImportedContact(
                            name = name,
                            rawPhone = rawPhone,
                            sourceGroup = group,
                            notes = notes
                        )
                    )
                }
            }
        }

        if (!hasHeaderRow) {
            processLine(headerOrFirst)
        }

        while (true) {
            val rawLine = reader.readLine() ?: break
            val trimmed = rawLine.trim()
            if (trimmed.isNotEmpty()) {
                processLine(trimmed)
            }
        }
        return results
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
