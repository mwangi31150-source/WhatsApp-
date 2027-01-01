package com.example.export

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.Context
import android.provider.ContactsContract
import com.example.contacts.KenyanPhoneNormalizer
import com.example.data.ContactEntity

/**
 * Represents a writable Contacts account discovered via ContactsProvider (e.g., Samsung, Google, or local device).
 */
data class ContactsAccountOption(
    val displayLabel: String,
    val accountName: String?,
    val accountType: String?
) {
    companion object {
        val DEVICE_LOCAL = ContactsAccountOption(
            displayLabel = "Phone / Device Local",
            accountName = null,
            accountType = null
        )
    }
}

data class DeviceSaveOutcome(
    val totalApprovedInput: Int,
    val savedCount: Int,
    val skippedDuplicates: Int,
    val invalidExcluded: Int,
    val accountLabel: String,
    val interrupted: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Safely saves strictly approved, valid contacts into Android's Contacts Provider
 * (compatible with Samsung Contacts, Google Contacts, and AOSP).
 * Checks existing normalized phone numbers first so existing entries are never overwritten.
 */
object DeviceContactsSaver {

    // Stay comfortably under Android's 500-operation ContentProvider batch transaction ceiling
    private const val MAX_CONTACTS_PER_BATCH = 80

    fun loadAvailableAccounts(contentResolver: ContentResolver): List<ContactsAccountOption> {
        val accounts = linkedMapOf<String, ContactsAccountOption>()
        accounts["__LOCAL__"] = ContactsAccountOption.DEVICE_LOCAL

        runCatching {
            contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.RawContacts.ACCOUNT_NAME,
                    ContactsContract.RawContacts.ACCOUNT_TYPE
                ),
                "${ContactsContract.RawContacts.ACCOUNT_NAME} IS NOT NULL AND ${ContactsContract.RawContacts.ACCOUNT_TYPE} IS NOT NULL",
                null,
                null
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                val typeCol = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                while (cursor.moveToNext()) {
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val type = if (typeCol >= 0) cursor.getString(typeCol) else null
                    if (!name.isNullOrBlank() && !type.isNullOrBlank()) {
                        val key = "$type::$name"
                        if (!accounts.containsKey(key)) {
                            accounts[key] = ContactsAccountOption(
                                displayLabel = formatAccountLabel(name, type),
                                accountName = name,
                                accountType = type
                            )
                        }
                    }
                }
            }
        }
        return accounts.values.toList()
    }

    /**
     * Queries existing device phonebook numbers and returns a set of normalized E.164 keys
     * (plus stripped raw digit strings for non-Kenyan or unusual formats).
     * Returns null when the phonebook cannot be read, so callers never mistake that for empty.
     */
    fun loadExistingPhoneKeys(contentResolver: ContentResolver): Set<String>? {
        val existing = HashSet<String>()
        val read = runCatching {
            val cursor = contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null
            ) ?: return null
            cursor.use {
                val numCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val raw = if (numCol >= 0) cursor.getString(numCol) else null
                    if (!raw.isNullOrBlank()) {
                        val normalized = KenyanPhoneNormalizer.normalize(raw)
                        if (normalized.isValid) {
                            existing.add(normalized.normalizedNumber)
                        } else {
                            existing.add(stripToDigitsAndPlus(raw))
                        }
                    }
                }
            }
        }
        return if (read.isSuccess) existing else null
    }

    fun saveApprovedContacts(
        context: Context,
        candidates: List<ContactEntity>,
        account: ContactsAccountOption,
        totalInvalidInSource: Int = 0,
        isCancelled: () -> Boolean = { false }
    ): DeviceSaveOutcome {
        return saveApprovedContacts(
            contentResolver = context.contentResolver,
            candidates = candidates,
            account = account,
            totalInvalidInSource = totalInvalidInSource,
            isCancelled = isCancelled
        )
    }

    fun saveApprovedContacts(
        contentResolver: ContentResolver,
        candidates: List<ContactEntity>,
        account: ContactsAccountOption,
        totalInvalidInSource: Int = 0,
        isCancelled: () -> Boolean = { false }
    ): DeviceSaveOutcome {
        // Strictly refuse unapproved or invalid entries
        val plan = VcfExporter.buildExportPlan(
            candidates = candidates,
            totalInvalidInSource = totalInvalidInSource
        )
        if (plan.contactsToExport.isEmpty()) {
            return DeviceSaveOutcome(
                totalApprovedInput = plan.totalApprovedInput,
                savedCount = 0,
                skippedDuplicates = plan.skippedDuplicates,
                invalidExcluded = plan.invalidExcluded,
                accountLabel = account.displayLabel
            )
        }

        val existingPhoneKeys = loadExistingPhoneKeys(contentResolver)
            ?: return DeviceSaveOutcome(
                totalApprovedInput = plan.totalApprovedInput,
                savedCount = 0,
                skippedDuplicates = plan.skippedDuplicates,
                invalidExcluded = plan.invalidExcluded,
                accountLabel = account.displayLabel,
                interrupted = true,
                errorMessage = "Could not read your existing contacts, so nothing was saved."
            )
        val toInsert = ArrayList<ContactEntity>()
        var skippedDuplicates = plan.skippedDuplicates

        for (contact in plan.contactsToExport) {
            if (isCancelled()) {
                return DeviceSaveOutcome(
                    totalApprovedInput = plan.totalApprovedInput,
                    savedCount = 0,
                    skippedDuplicates = skippedDuplicates,
                    invalidExcluded = plan.invalidExcluded,
                    accountLabel = account.displayLabel,
                    interrupted = true,
                    errorMessage = "Save was interrupted before inserting contacts."
                )
            }
            val key = contact.normalizedPhone
            if (key in existingPhoneKeys || stripToDigitsAndPlus(contact.rawPhone) in existingPhoneKeys) {
                skippedDuplicates++
            } else {
                toInsert.add(contact)
            }
        }

        var savedCount = 0
        for (chunk in toInsert.chunked(MAX_CONTACTS_PER_BATCH)) {
            if (isCancelled()) {
                return DeviceSaveOutcome(
                    totalApprovedInput = plan.totalApprovedInput,
                    savedCount = savedCount,
                    skippedDuplicates = skippedDuplicates,
                    invalidExcluded = plan.invalidExcluded,
                    accountLabel = account.displayLabel,
                    interrupted = true,
                    errorMessage = "Save interrupted after $savedCount contact(s)."
                )
            }

            val operations = ArrayList<ContentProviderOperation>(chunk.size * 4)
            for (contact in chunk) {
                val rawContactInsertIndex = operations.size

                operations.add(
                    ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, account.accountType)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, account.accountName)
                        .build()
                )

                val displayName = contact.name.trim().ifEmpty { contact.normalizedPhone }
                operations.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, displayName)
                        .build()
                )

                operations.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, contact.normalizedPhone)
                        .withValue(
                            ContactsContract.CommonDataKinds.Phone.TYPE,
                            ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        )
                        .build()
                )

                if (contact.sourceGroupList.isNotEmpty() || contact.notes.isNotBlank()) {
                    val noteText = buildList {
                        if (contact.sourceGroupList.isNotEmpty()) {
                            add("Groups: ${contact.sourceGroupList.joinToString(", ")}")
                        }
                        if (contact.notes.isNotBlank()) {
                            add(contact.notes.trim())
                        }
                    }.joinToString(" | ")
                    operations.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawContactInsertIndex)
                            .withValue(
                                ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
                            )
                            .withValue(ContactsContract.CommonDataKinds.Note.NOTE, noteText)
                            .build()
                    )
                }
            }

            val batchError = runCatching {
                contentResolver.applyBatch(ContactsContract.AUTHORITY, operations)
                savedCount += chunk.size
                null
            }.exceptionOrNull()

            if (batchError != null) {
                return DeviceSaveOutcome(
                    totalApprovedInput = plan.totalApprovedInput,
                    savedCount = savedCount,
                    skippedDuplicates = skippedDuplicates,
                    invalidExcluded = plan.invalidExcluded,
                    accountLabel = account.displayLabel,
                    interrupted = true,
                    errorMessage = "Saved $savedCount contact(s) before error: ${batchError.message}"
                )
            }
        }

        return DeviceSaveOutcome(
            totalApprovedInput = plan.totalApprovedInput,
            savedCount = savedCount,
            skippedDuplicates = skippedDuplicates,
            invalidExcluded = plan.invalidExcluded,
            accountLabel = account.displayLabel
        )
    }

    private fun stripToDigitsAndPlus(raw: String): String =
        raw.filter { it.isDigit() || it == '+' }

    private fun formatAccountLabel(name: String, type: String): String {
        val provider = when {
            type.contains("google", ignoreCase = true) -> "Google"
            type.contains("osp.app.signin", ignoreCase = true) -> "Samsung Account"
            type.contains("sec.contact.phone", ignoreCase = true) -> "Samsung Phone"
            type.contains("sim", ignoreCase = true) -> "SIM"
            else -> type.substringAfterLast('.')
        }
        return "$provider • $name"
    }
}
