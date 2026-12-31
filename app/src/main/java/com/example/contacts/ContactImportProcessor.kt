package com.example.contacts

import com.example.data.ContactEntity

/**
 * Result of running normalization and duplicate merging on an incoming contact batch.
 */
data class ContactImportPlan(
    val toInsert: List<ContactEntity>,
    val toUpdate: List<ContactEntity>,
    val totalRows: Int,
    val uniqueValidAdded: Int,
    val duplicatesRemoved: Int,
    val invalidCount: Int
)

/**
 * Pure Kotlin processor that normalizes incoming contacts, detects duplicates using
 * normalized Kenyan phone numbers, safely merges duplicate records while preserving
 * all source-group associations, and tracks invalid entries without inventing digits.
 */
object ContactImportProcessor {

    const val GROUP_DELIMITER = "||"

    fun splitSourceGroups(encoded: String): List<String> {
        if (encoded.isBlank()) return emptyList()
        return encoded.split(GROUP_DELIMITER)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    fun mergeSourceGroups(existingEncoded: String, incomingGroup: String): String {
        val merged = mutableListOf<String>()
        val seenLower = mutableSetOf<String>()

        fun addIfNew(value: String) {
            val trimmed = value.trim()
            if (trimmed.isNotEmpty() && seenLower.add(trimmed.lowercase())) {
                merged.add(trimmed)
            }
        }

        splitSourceGroups(existingEncoded).forEach(::addIfNew)
        splitSourceGroups(incomingGroup).forEach(::addIfNew)
        return merged.joinToString(GROUP_DELIMITER)
    }

    fun mergeNames(existingName: String, incomingName: String): String {
        val existingClean = existingName.trim()
        val incomingClean = incomingName.trim()
        return when {
            existingClean.isNotEmpty() -> existingClean
            else -> incomingClean
        }
    }

    fun mergeNotes(existingNotes: String, incomingNotes: String): String {
        val a = existingNotes.trim()
        val b = incomingNotes.trim()
        return when {
            a.isEmpty() -> b
            b.isEmpty() || a.equals(b, ignoreCase = true) || a.contains(b, ignoreCase = true) -> a
            else -> "$a • $b"
        }
    }

    fun buildImportPlan(
        existingContacts: List<ContactEntity>,
        incoming: List<RawImportedContact>,
        fallbackSourceGroup: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ContactImportPlan {
        // Track existing valid records by normalized phone with pre-sized capacity for large datasets
        val existingByPhone = HashMap<String, ContactEntity>(existingContacts.size.coerceAtLeast(16) * 4 / 3 + 1)
        for (existing in existingContacts) {
            if (existing.isValid && existing.normalizedPhone.isNotEmpty()) {
                existingByPhone[existing.normalizedPhone] = existing
            }
        }

        val updatedExistingIds = HashSet<Long>()
        val newValidByPhone = LinkedHashMap<String, ContactEntity>(incoming.size.coerceAtLeast(16) * 4 / 3 + 1)
        val invalidToInsert = ArrayList<ContactEntity>()

        var duplicatesRemoved = 0
        var invalidCount = 0

        for (raw in incoming) {
            val normalized = KenyanPhoneNormalizer.normalize(raw.rawPhone)
            val effectiveGroup = raw.sourceGroup.trim().ifEmpty { fallbackSourceGroup.trim() }

            if (!normalized.isValid) {
                invalidCount++
                invalidToInsert.add(
                    ContactEntity(
                        name = raw.name.trim(),
                        rawPhone = raw.rawPhone.trim(),
                        normalizedPhone = "",
                        isValid = false,
                        validationMessage = normalized.validationMessage,
                        sourceGroups = mergeSourceGroups("", effectiveGroup),
                        isSelected = false,
                        notes = raw.notes.trim(),
                        importedAtMillis = nowMillis,
                        updatedAtMillis = nowMillis
                    )
                )
                continue
            }

            val key = normalized.normalizedNumber
            val existingMatch = existingByPhone[key]
            val batchMatch = newValidByPhone[key]

            when {
                existingMatch != null -> {
                    duplicatesRemoved++
                    val mergedName = mergeNames(existingMatch.name, raw.name)
                    val mergedGroups = mergeSourceGroups(existingMatch.sourceGroups, effectiveGroup)
                    val mergedNotes = mergeNotes(existingMatch.notes, raw.notes)
                    // Avoid redundant SQLite UPDATE writes when a duplicate adds no new information
                    if (mergedName != existingMatch.name ||
                        mergedGroups != existingMatch.sourceGroups ||
                        mergedNotes != existingMatch.notes
                    ) {
                        val merged = existingMatch.copy(
                            name = mergedName,
                            sourceGroups = mergedGroups,
                            notes = mergedNotes,
                            updatedAtMillis = nowMillis
                        )
                        existingByPhone[key] = merged
                        updatedExistingIds.add(merged.id)
                    }
                }

                batchMatch != null -> {
                    duplicatesRemoved++
                    val mergedName = mergeNames(batchMatch.name, raw.name)
                    val mergedGroups = mergeSourceGroups(batchMatch.sourceGroups, effectiveGroup)
                    val mergedNotes = mergeNotes(batchMatch.notes, raw.notes)
                    if (mergedName != batchMatch.name ||
                        mergedGroups != batchMatch.sourceGroups ||
                        mergedNotes != batchMatch.notes
                    ) {
                        newValidByPhone[key] = batchMatch.copy(
                            name = mergedName,
                            sourceGroups = mergedGroups,
                            notes = mergedNotes,
                            updatedAtMillis = nowMillis
                        )
                    }
                }

                else -> {
                    newValidByPhone[key] = ContactEntity(
                        name = raw.name.trim(),
                        rawPhone = raw.rawPhone.trim(),
                        normalizedPhone = key,
                        isValid = true,
                        validationMessage = normalized.validationMessage,
                        sourceGroups = mergeSourceGroups("", effectiveGroup),
                        isSelected = false,
                        notes = raw.notes.trim(),
                        importedAtMillis = nowMillis,
                        updatedAtMillis = nowMillis
                    )
                }
            }
        }

        val toUpdate = if (updatedExistingIds.isEmpty()) {
            emptyList()
        } else {
            existingByPhone.values.filter { it.id in updatedExistingIds }
        }
        val toInsert = if (invalidToInsert.isEmpty()) {
            newValidByPhone.values.toList()
        } else {
            ArrayList<ContactEntity>(newValidByPhone.size + invalidToInsert.size).apply {
                addAll(newValidByPhone.values)
                addAll(invalidToInsert)
            }
        }

        return ContactImportPlan(
            toInsert = toInsert,
            toUpdate = toUpdate,
            totalRows = incoming.size,
            uniqueValidAdded = newValidByPhone.size,
            duplicatesRemoved = duplicatesRemoved,
            invalidCount = invalidCount
        )
    }
}
