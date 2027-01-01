package com.example

import com.example.contacts.WhatsAppChatExportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhatsAppChatExportParserTest {

    private fun parse(text: String) = WhatsAppChatExportParser.parse(text.trimIndent().reader().buffered())

    @Test
    fun `collects senders and joiners but not numbers inside messages`() {
        val result = parse(
            """
            31/12/2026, 21:05 - Messages and calls are end-to-end encrypted.
            31/12/2026, 21:05 - +254 712 345678: call 0799 000000 or +254 799 000000
            31/12/2026, 21:06 - Jane: hello
            12/31/26, 9:07${'\u202F'}pm - +254 722 345678 joined using this group's invite link
            31/12/2026, 21:08 - Jane added ${'\u202A'}+254 110 345678${'\u202C'} and +254 733 345678
            [31/12/2026, 9:09:10 pm] ~ +254 744 345678: hi
            """
        )!!
        assertEquals(
            listOf("+254712345678", "+254722345678", "+254110345678", "+254733345678", "+254744345678"),
            result.numbers
        )
        assertEquals(1, result.namedOnly)
    }

    @Test
    fun `drops members who left or were removed and follows number changes`() {
        val result = parse(
            """
            1/1/27, 08:00 - +254 712 345678: hi
            1/1/27, 08:01 - +254 722 345678: hi
            1/1/27, 08:02 - +254 733 345678: hi
            1/1/27, 08:03 - +254 712 345678 left
            1/1/27, 08:04 - Jane removed +254 722 345678
            1/1/27, 08:05 - +254 733 345678 changed to +254 744 345678
            """
        )!!
        assertEquals(listOf("+254744345678"), result.numbers)
    }

    @Test
    fun `rejects other text and reads the group name from the file name`() {
        assertNull(parse("just some notes\n+254 712 345678"))
        assertEquals("Youth Group", WhatsAppChatExportParser.groupNameFromFileName("WhatsApp Chat with Youth Group.txt"))
    }
}
