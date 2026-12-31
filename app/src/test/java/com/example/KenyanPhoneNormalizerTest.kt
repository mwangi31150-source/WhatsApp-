package com.example

import com.example.contacts.KenyanPhoneNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KenyanPhoneNormalizerTest {

    @Test
    fun `normalizes local 07 and 01 Kenyan numbers`() {
        val safaricom = KenyanPhoneNormalizer.normalize("0712345678")
        assertTrue(safaricom.isValid)
        assertEquals("+254712345678", safaricom.normalizedNumber)

        val newPrefix = KenyanPhoneNormalizer.normalize("0112 345 678")
        assertTrue(newPrefix.isValid)
        assertEquals("+254112345678", newPrefix.normalizedNumber)
    }

    @Test
    fun `normalizes +254 254 00254 and redundant trunk zero formats`() {
        val cases = mapOf(
            "+254722123456" to "+254722123456",
            "+254 722-123-456" to "+254722123456",
            "254722123456" to "+254722123456",
            "00254110999888" to "+254110999888",
            "+254 0712 345 678" to "+254712345678",
            "+2540112345678" to "+254112345678",
            "\u202A+254 (701) 555-666\u202C" to "+254701555666"
        )
        cases.forEach { (raw, expected) ->
            val result = KenyanPhoneNormalizer.normalize(raw)
            assertTrue("Expected valid for '$raw' but got: ${result.validationMessage}", result.isValid)
            assertEquals("Mismatch for '$raw'", expected, result.normalizedNumber)
        }
    }

    @Test
    fun `rejects invalid incomplete and non-Kenyan numbers without inventing digits`() {
        val invalidInputs = listOf(
            "",
            "   ",
            "071234",           // incomplete
            "+2547123456",      // too short
            "071234567890",     // too long
            "712345678",        // missing leading 0 / +254 (must not invent!)
            "112345678",        // missing leading 0 / +254 (must not invent!)
            "0201234567",       // Nairobi landline, not 07/01 mobile
            "0812345678",       // unsupported prefix
            "+14155551234",     // non-Kenyan country code
            "0712abc678",       // contains letters
            "++254712345678",   // double plus
            "254+712345678"     // misplaced plus
        )
        invalidInputs.forEach { raw ->
            val result = KenyanPhoneNormalizer.normalize(raw)
            assertFalse("Expected invalid for '$raw' but normalized to '${result.normalizedNumber}'", result.isValid)
            assertEquals("", result.normalizedNumber)
            assertTrue("Expected clear reason for '$raw'", result.validationMessage.isNotBlank())
        }
    }
}
