package com.example.contacts

import java.io.BufferedReader

/** What a WhatsApp "Export chat" text file tells us about a group's members. */
data class ChatExportSummary(
    /** Numbers that posted, joined or were added, minus those that later left. */
    val numbers: List<String>,
    /** Senders shown by saved name only; the export holds no number for them. */
    val namedOnly: Int
)

/**
 * Reads a chat export the user shared from WhatsApp. Only sender names and membership notices
 * are used: numbers typed inside messages are ignored. Membership notices are matched in English.
 */
object WhatsAppChatExportParser {

    // "12/31/26, 21:05 - ..." (Android) or "[31/12/2026, 9:05:11 pm] ..." (iPhone)
    private val messageStart = Regex(
        "^\\[?\\d{1,4}[/.-]\\d{1,2}[/.-]\\d{1,4},? \\d{1,2}[:.]\\d{2}(?:[:.]\\d{2})?(?: ?[AaPp]\\.? ?[Mm]\\.?)?(?:\\] ?| - )"
    )
    private val invisible = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")
    private val phone = Regex("\\+\\d[\\d \\-()]{6,18}\\d")
    private val fileNamePrefix = Regex("^WhatsApp Chat (?:with|-) ", RegexOption.IGNORE_CASE)

    fun groupNameFromFileName(fileName: String): String =
        fileName.trim()
            .replace(Regex("\\.(txt|zip)$", RegexOption.IGNORE_CASE), "")
            .replace(fileNamePrefix, "")
            .replace("|", " ")
            .trim()

    /** Returns null when the text does not look like a WhatsApp export. */
    fun parse(reader: BufferedReader, maxLines: Int = 200_000): ChatExportSummary? {
        val numbers = LinkedHashSet<String>()
        val names = HashSet<String>()
        var recognised = false

        fun numbersIn(text: String) = phone.findAll(text).map { canonical(it.value) }.toList()

        for (rawLine in reader.lineSequence().take(maxLines)) {
            val line = rawLine.replace(invisible, "").replace('\u00A0', ' ').replace('\u202F', ' ')
            val stamp = messageStart.find(line) ?: continue
            recognised = true
            val body = line.substring(stamp.range.last + 1)
            val colon = body.indexOf(": ")
            // Notices such as 'changed the subject to "a: b"' contain a colon but have no sender.
            if (colon > 0 && '"' !in body.substring(0, colon)) {
                val sender = body.substring(0, colon).removePrefix("~").trim()
                if (phone.matches(sender)) numbers.add(canonical(sender)) else names.add(sender)
            } else if ('"' !in body) {
                when {
                    " changed their phone number" in body || " changed to " in body -> {
                        val found = numbersIn(body)
                        if (found.size == 2) {
                            numbers.remove(found[0])
                            numbers.add(found[1])
                        }
                    }
                    body.endsWith(" left") -> numbersIn(body).forEach(numbers::remove)
                    " removed " in body -> numbersIn(body.substringAfter(" removed ")).forEach(numbers::remove)
                    " added " in body -> numbers.addAll(numbersIn(body))
                    " was added" in body || " joined " in body -> numbers.addAll(numbersIn(body))
                }
            }
        }
        return if (recognised) ChatExportSummary(numbers.toList(), names.size) else null
    }

    private fun canonical(raw: String): String = "+" + raw.filter { it.isDigit() }
}
