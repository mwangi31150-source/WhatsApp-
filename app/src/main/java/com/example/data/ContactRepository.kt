package com.example.data

import androidx.room.withTransaction
import com.example.contacts.ContactImportProcessor
import com.example.contacts.KenyanPhoneNormalizer
import com.example.contacts.RawImportedContact
import kotlinx.coroutines.flow.Flow

data class ImportOutcome(
    val totalRows: Int,
    val uniqueAdded: Int,
    val duplicatesRemoved: Int,
    val invalidCount: Int
)

sealed class CorrectionOutcome {
    data class Updated(val contact: ContactEntity) : CorrectionOutcome()
    data class MergedIntoExisting(val mergedContact: ContactEntity) : CorrectionOutcome()
}

/**
 * Local-only repository managing contacts, normalization, duplicate merging,
 * source-group preservation, and import summary persistence.
 */
class ContactRepository(
    private val database: AppDatabase,
    private val contactDao: ContactDao = database.contactDao()
) {

    val allContacts: Flow<List<ContactEntity>> = contactDao.observeAllContacts()
    val contactStats: Flow<ContactStatsRow> = contactDao.observeContactStats()
    val importTotals: Flow<ImportTotalsRow> = contactDao.observeImportTotals()
    val importSummaries: Flow<List<ImportSummaryEntity>> = contactDao.observeRecentImportSummaries(MAX_RECENT_SUMMARIES)
    val exportHistory: Flow<List<ExportHistoryEntity>> = contactDao.observeExportHistory()

    fun observeContactsPage(filterKey: String, limit: Int): Flow<List<ContactEntity>> {
        val safeLimit = limit.coerceAtLeast(DEFAULT_PAGE_SIZE)
        return when (filterKey) {
            FILTER_VALID -> contactDao.observeValidPage(safeLimit)
            FILTER_APPROVED -> contactDao.observeApprovedPage(safeLimit)
            FILTER_INVALID -> contactDao.observeInvalidPage(safeLimit)
            FILTER_SELECTED -> contactDao.observeSelectedPage(safeLimit)
            else -> contactDao.observeAllPage(safeLimit)
        }
    }

    suspend fun getApprovedValidSnapshot(selectedOnly: Boolean): List<ContactEntity> {
        return if (selectedOnly) {
            contactDao.getSelectedApprovedValidSnapshot()
        } else {
            contactDao.getAllApprovedValidSnapshot()
        }
    }

    suspend fun getInvalidCount(): Int = contactDao.getInvalidCount()

    suspend fun importContacts(
        incoming: List<RawImportedContact>,
        sourceType: ImportSourceType,
        fallbackSourceGroup: String = "",
        recordSummary: Boolean = true
    ): ImportOutcome {
        if (incoming.isEmpty()) {
            return ImportOutcome(totalRows = 0, uniqueAdded = 0, duplicatesRemoved = 0, invalidCount = 0)
        }

        val now = System.currentTimeMillis()
        return database.withTransaction {
            val existing = contactDao.getValidContactsSnapshot()
            val plan = ContactImportProcessor.buildImportPlan(
                existingContacts = existing,
                incoming = incoming,
                fallbackSourceGroup = fallbackSourceGroup,
                nowMillis = now
            )

            // Chunk writes to stay safely within SQLite variable limits on 5,000–10,000+ rows
            if (plan.toUpdate.isNotEmpty()) {
                for (chunk in plan.toUpdate.chunked(SQLITE_BATCH_SIZE)) {
                    contactDao.updateAll(chunk)
                }
            }
            if (plan.toInsert.isNotEmpty()) {
                for (chunk in plan.toInsert.chunked(SQLITE_BATCH_SIZE)) {
                    contactDao.insertAll(chunk)
                }
            }

            if (recordSummary) {
                contactDao.insertImportSummary(
                    ImportSummaryEntity(
                        sourceType = sourceType.name,
                        sourceGroup = fallbackSourceGroup.trim(),
                        totalRows = plan.totalRows,
                        uniqueAdded = plan.uniqueValidAdded,
                        duplicatesRemoved = plan.duplicatesRemoved,
                        invalidCount = plan.invalidCount,
                        createdAtMillis = now
                    )
                )
            }

            ImportOutcome(
                totalRows = plan.totalRows,
                uniqueAdded = plan.uniqueValidAdded,
                duplicatesRemoved = plan.duplicatesRemoved,
                invalidCount = plan.invalidCount
            )
        }
    }

    /**
     * Re-validates and updates an edited contact. If the corrected number now matches
     * an existing valid contact, merges both records safely and removes the duplicate row.
     */
    suspend fun correctContact(
        contact: ContactEntity,
        newName: String,
        newRawPhone: String,
        newSourceGroup: String,
        newNotes: String
    ): CorrectionOutcome {
        val now = System.currentTimeMillis()
        val normalized = KenyanPhoneNormalizer.normalize(newRawPhone)
        val mergedGroups = if (newSourceGroup.isBlank()) {
            contact.sourceGroups
        } else {
            ContactImportProcessor.mergeSourceGroups(newSourceGroup, "")
        }

        return database.withTransaction {
            if (normalized.isValid) {
                val duplicate = contactDao.findValidByNormalizedPhone(normalized.normalizedNumber)
                if (duplicate != null && duplicate.id != contact.id) {
                    val merged = duplicate.copy(
                        name = ContactImportProcessor.mergeNames(duplicate.name, newName),
                        sourceGroups = ContactImportProcessor.mergeSourceGroups(
                            duplicate.sourceGroups,
                            mergedGroups
                        ),
                        notes = ContactImportProcessor.mergeNotes(duplicate.notes, newNotes),
                        updatedAtMillis = now
                    )
                    contactDao.update(merged)
                    contactDao.deleteById(contact.id)
                    contactDao.insertImportSummary(
                        ImportSummaryEntity(
                            sourceType = ImportSourceType.MANUAL.name,
                            sourceGroup = merged.sourceGroupList.firstOrNull().orEmpty(),
                            totalRows = 0,
                            uniqueAdded = 0,
                            duplicatesRemoved = 1,
                            invalidCount = 0,
                            createdAtMillis = now
                        )
                    )
                    return@withTransaction CorrectionOutcome.MergedIntoExisting(merged)
                }
            }

            val updated = contact.copy(
                name = newName.trim(),
                rawPhone = newRawPhone.trim(),
                normalizedPhone = normalized.normalizedNumber,
                isValid = normalized.isValid,
                validationMessage = normalized.validationMessage,
                sourceGroups = mergedGroups,
                notes = newNotes.trim(),
                updatedAtMillis = now
            )
            contactDao.update(updated)
            CorrectionOutcome.Updated(updated)
        }
    }

    suspend fun toggleSelection(contact: ContactEntity) {
        contactDao.setSelected(contact.id, !contact.isSelected)
    }

    suspend fun selectAll() {
        contactDao.setAllSelected(true)
    }

    suspend fun deselectAll() {
        contactDao.setAllSelected(false)
    }

    suspend fun deleteSelected(): Int = contactDao.deleteSelected()

    suspend fun deleteContact(contact: ContactEntity) {
        contactDao.delete(contact)
    }

    suspend fun toggleApproved(contact: ContactEntity) {
        if (!contact.isValid) return
        contactDao.setApproved(contact.id, !contact.isApproved)
    }

    suspend fun approveSelected(): Int = contactDao.setSelectedApproved(true)

    suspend fun approveAllValid(): Int = contactDao.setAllValidApproved(true)

    suspend fun recordExportHistory(
        exportType: ExportActionType,
        exportedCount: Int,
        skippedDuplicates: Int,
        invalidExcluded: Int,
        destinationLabel: String
    ): Long {
        return contactDao.insertExportHistory(
            ExportHistoryEntity(
                exportType = exportType.name,
                exportedCount = exportedCount,
                skippedDuplicates = skippedDuplicates,
                invalidExcluded = invalidExcluded,
                destinationLabel = destinationLabel,
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteExportHistoryEntry(entry: ExportHistoryEntity) {
        contactDao.deleteExportHistoryById(entry.id)
    }

    suspend fun deleteAllContacts(): Int = contactDao.deleteAllContacts()

    suspend fun clearImportHistory(): Int = contactDao.clearImportSummaries()

    suspend fun clearExportHistory(): Int = contactDao.clearExportHistory()

    companion object {
        const val SQLITE_BATCH_SIZE = 500
        const val DEFAULT_PAGE_SIZE = 100
        const val MAX_RECENT_SUMMARIES = 20

        const val FILTER_ALL = "ALL"
        const val FILTER_VALID = "VALID"
        const val FILTER_APPROVED = "APPROVED"
        const val FILTER_INVALID = "INVALID"
        const val FILTER_SELECTED = "SELECTED"
    }
}
