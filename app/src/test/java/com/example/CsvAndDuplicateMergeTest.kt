package com.example

import com.example.contacts.ContactImportProcessor
import com.example.contacts.CsvContactParser
import com.example.contacts.RawImportedContact
import com.example.data.ContactEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvAndDuplicateMergeTest {

    @Test
    fun `parses CSV with BOM quoted commas headers and groups`() {
        val csv = """
            Name,Phone Number,Source Group
            "Mwangi, Jane",0712 345 678,"Sales Team"
            John Kamau,+254712345678,Field Ops
            Mary,0112345678,Community
        """.trimIndent().let { "\uFEFF$it" }

        val rows = CsvContactParser.parseCsv(csv)
        assertEquals(3, rows.size)
        assertEquals("Mwangi, Jane", rows[0].name)
        assertEquals("0712 345 678", rows[0].rawPhone)
        assertEquals("Sales Team", rows[0].sourceGroup)
        assertEquals("John Kamau", rows[1].name)
        assertEquals("Field Ops", rows[1].sourceGroup)
    }

    @Test
    fun `parses semicolon CSV and headerless phone lines`() {
        val semicolonCsv = "name;mobile\nAmina;0722111222\n;0110333444"
        val parsedSemi = CsvContactParser.parseCsv(semicolonCsv)
        assertEquals(2, parsedSemi.size)
        assertEquals("Amina", parsedSemi[0].name)
        assertEquals("0722111222", parsedSemi[0].rawPhone)
        assertEquals("", parsedSemi[1].name)
        assertEquals("0110333444", parsedSemi[1].rawPhone)

        val headerless = "0712345678\n0112345678"
        val parsedPlain = CsvContactParser.parseBulkText(headerless)
        assertEquals(2, parsedPlain.size)
        assertEquals("0712345678", parsedPlain[0].rawPhone)
        assertEquals("0112345678", parsedPlain[1].rawPhone)
    }

    @Test
    fun `parses Google Contacts exports`() {
        val old = CsvContactParser.parseCsv(
            "Name,Given Name,Phone 1 - Type,Phone 1 - Value\nJane Doe,Jane,Mobile,0712345678"
        )
        assertEquals("Jane Doe", old[0].name)
        assertEquals("0712345678", old[0].rawPhone)

        val current = CsvContactParser.parseCsv(
            "First Name,Last Name,Labels,Phone 1 - Value,Phone 2 - Value\n" +
                "Jane,Doe,* myContacts ::: Friends,0712345678 ::: 0722345678,0112345678"
        )
        assertEquals(3, current.size)
        assertEquals("Jane Doe", current[0].name)
        assertEquals("Friends", current[0].sourceGroup)
    }

    @Test
    fun `parses mixed pasted lines`() {
        val rows = CsvContactParser.parseBulkText("0712345678\nJane, 0722345678\n0733345678;Ali")
        assertEquals("Jane", rows[1].name)
        assertEquals("0722345678", rows[1].rawPhone)
        assertEquals("Ali", rows[2].name)
    }

    @Test
    fun `keeps quoted line breaks and survives a stray quote`() {
        val multi = CsvContactParser.parseCsv("name,phone,notes\nJane,0712345678,\"one\ntwo\"")
        assertEquals(1, multi.size)
        assertEquals("one\ntwo", multi[0].notes)

        val stray = CsvContactParser.parseCsv("name,phone\n\"Jane,0712345678\nAli,0722345678")
        assertEquals("0722345678", stray.last().rawPhone)
    }

    @Test
    fun `detects duplicates across multiple source groups and preserves group associations`() {
        val existing = listOf(
            ContactEntity(
                id = 10L,
                name = "",
                rawPhone = "0712345678",
                normalizedPhone = "+254712345678",
                isValid = true,
                sourceGroups = "Group Alpha",
                notes = "Initial import"
            )
        )

        val incoming = listOf(
            RawImportedContact(name = "Jane Doe", rawPhone = "+254 712 345 678", sourceGroup = "Group Beta"),
            RawImportedContact(name = "Peter", rawPhone = "0110222333", sourceGroup = "Group Beta"),
            RawImportedContact(name = "Peter Duplicate", rawPhone = "254110222333", sourceGroup = "Group Gamma"),
            RawImportedContact(name = "Bad Entry", rawPhone = "07123", sourceGroup = "Group Beta")
        )

        val plan = ContactImportProcessor.buildImportPlan(
            existingContacts = existing,
            incoming = incoming,
            fallbackSourceGroup = "Fallback"
        )

        assertEquals(4, plan.totalRows)
        assertEquals(1, plan.uniqueValidAdded) // Only Peter is new valid
        assertEquals(2, plan.duplicatesRemoved) // Jane matched existing + Peter matched batch
        assertEquals(1, plan.invalidCount)      // 07123 is invalid

        // Existing contact merged name & preserved both Group Alpha and Group Beta
        assertEquals(1, plan.toUpdate.size)
        val mergedJane = plan.toUpdate.first()
        assertEquals(10L, mergedJane.id)
        assertEquals("Jane Doe", mergedJane.name)
        assertEquals(listOf("Group Alpha", "Group Beta"), mergedJane.sourceGroupList)

        // New batch contact merged Group Beta & Group Gamma
        val peter = plan.toInsert.first { it.isValid }
        assertEquals("+254110222333", peter.normalizedPhone)
        assertEquals(listOf("Group Beta", "Group Gamma"), peter.sourceGroupList)

        // Invalid entry retained for review/correction
        val invalid = plan.toInsert.first { !it.isValid }
        assertEquals("07123", invalid.rawPhone)
        assertTrue(invalid.validationMessage.isNotBlank())
    }
}
