package com.example.contacts

/**
 * Result of normalizing and validating a phone number string.
 * Strictly deterministic: never invents or guesses missing digits.
 */
data class PhoneNormalizationResult(
    val rawInput: String,
    val normalizedNumber: String,
    val isValid: Boolean,
    val validationMessage: String,
    val detectedFormat: String
)

/**
 * Normalizes Kenyan mobile phone numbers into E.164 international format (+2547XXXXXXXX or +2541XXXXXXXX).
 * Supported inputs:
 * - +2547XXXXXXXX / +2541XXXXXXXX
 * - 2547XXXXXXXX / 2541XXXXXXXX
 * - 002547XXXXXXXX / 002541XXXXXXXX
 * - +25407XXXXXXXX / +25401XXXXXXXX (strips redundant trunk 0 only; no digits invented)
 * - 07XXXXXXXX / 01XXXXXXXX
 */
object KenyanPhoneNormalizer {

    private val invisibleAndFormattingRegex = Regex("[\\s\\-().,\\u200E\\u200F\\u202A-\\u202E\\u00A0]+")
    private val validLettersCheckRegex = Regex("[A-Za-z]")
    private val kenyanE164Regex = Regex("^\\+254[71]\\d{8}$")

    fun normalize(rawInput: String): PhoneNormalizationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return invalid(rawInput, "Phone number is empty.")
        }

        if (validLettersCheckRegex.containsMatchIn(trimmed)) {
            return invalid(rawInput, "Phone number contains letters.")
        }

        val cleaned = trimmed.replace(invisibleAndFormattingRegex, "")
        if (cleaned.isEmpty()) {
            return invalid(rawInput, "Phone number contains no digits.")
        }

        // Reject malformed '+' signs anywhere other than leading position or doubled '++'
        val plusCount = cleaned.count { it == '+' }
        if (plusCount > 1 || (plusCount == 1 && !cleaned.startsWith("+"))) {
            return invalid(rawInput, "Invalid '+' placement in phone number.")
        }

        val candidateWithMeta: Pair<String, String>? = when {
            cleaned.startsWith("+2540") && cleaned.length == 14 && (cleaned[5] == '7' || cleaned[5] == '1') -> {
                "+254${cleaned.substring(5)}" to "+254 07/01 (trunk 0 removed)"
            }
            cleaned.startsWith("+254") -> {
                cleaned to "+254 international"
            }
            cleaned.startsWith("002540") && cleaned.length == 15 && (cleaned[6] == '7' || cleaned[6] == '1') -> {
                "+254${cleaned.substring(6)}" to "00254 07/01 (trunk 0 removed)"
            }
            cleaned.startsWith("00254") -> {
                "+254${cleaned.substring(5)}" to "00254 international"
            }
            cleaned.startsWith("2540") && cleaned.length == 13 && (cleaned[4] == '7' || cleaned[4] == '1') -> {
                "+254${cleaned.substring(4)}" to "254 07/01 (trunk 0 removed)"
            }
            cleaned.startsWith("254") -> {
                "+$cleaned" to "254 international"
            }
            cleaned.startsWith("07") || cleaned.startsWith("01") -> {
                "+254${cleaned.substring(1)}" to "Local 07/01"
            }
            cleaned.startsWith("+") -> {
                return invalid(rawInput, "Only Kenyan (+254 / 07 / 01) mobile numbers are supported.")
            }
            cleaned.startsWith("7") || cleaned.startsWith("1") -> {
                // Never invent a missing leading '0' or '+254'
                val digitCount = cleaned.count { it.isDigit() }
                val message = if (digitCount < 9) {
                    "Incomplete number ($digitCount digits). Expected 07/01 or +254 format."
                } else {
                    "Missing country code (+254) or leading 0."
                }
                return invalid(rawInput, message)
            }
            else -> null
        }

        if (candidateWithMeta == null) {
            return invalid(rawInput, "Unsupported prefix. Use +254, 07, or 01 format.")
        }

        val (candidate, formatLabel) = candidateWithMeta
        val digitsOnly = candidate.removePrefix("+")
        if (!digitsOnly.all { it.isDigit() }) {
            return invalid(rawInput, "Phone number contains invalid symbols.")
        }

        if (kenyanE164Regex.matches(candidate)) {
            return PhoneNormalizationResult(
                rawInput = rawInput,
                normalizedNumber = candidate,
                isValid = true,
                validationMessage = "Valid Kenyan mobile number",
                detectedFormat = formatLabel
            )
        }

        val subscriberPart = if (digitsOnly.startsWith("254")) {
            digitsOnly.removePrefix("254")
        } else {
            digitsOnly
        }
        val reason = when {
            subscriberPart.isNotEmpty() && subscriberPart[0] != '7' && subscriberPart[0] != '1' ->
                "Invalid Kenyan mobile prefix (must start with 07, 01, +2547, or +2541)."
            digitsOnly.length < 12 ->
                "Incomplete number (${digitsOnly.length - 3} of 9 subscriber digits)."
            digitsOnly.length > 12 ->
                "Too many digits (${digitsOnly.length - 3} instead of 9 subscriber digits)."
            else ->
                "Invalid Kenyan mobile number structure."
        }
        return invalid(rawInput, reason)
    }

    private fun invalid(rawInput: String, message: String): PhoneNormalizationResult =
        PhoneNormalizationResult(
            rawInput = rawInput,
            normalizedNumber = "",
            isValid = false,
            validationMessage = message,
            detectedFormat = "Invalid"
        )
}
