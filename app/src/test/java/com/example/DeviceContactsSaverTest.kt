package com.example

import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import com.example.data.ContactEntity
import com.example.export.ContactsAccountOption
import com.example.export.DeviceContactsSaver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceContactsSaverTest {

    private lateinit var context: Context
    private lateinit var fakeProvider: FakeContactsProvider

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        FakeContactsProvider.reset()
        fakeProvider = Robolectric.setupContentProvider(FakeContactsProvider::class.java, ContactsContract.AUTHORITY)
    }

    private fun contact(
        id: Long,
        name: String,
        rawPhone: String,
        normalizedPhone: String,
        isValid: Boolean = true,
        isApproved: Boolean = true
    ) = ContactEntity(
        id = id,
        name = name,
        rawPhone = rawPhone,
        normalizedPhone = normalizedPhone,
        isValid = isValid,
        validationMessage = "",
        sourceGroups = "Group A",
        notes = "",
        isApproved = isApproved
    )

    @Test
    fun `loadAvailableAccounts discovers Samsung Google and local device accounts`() {
        FakeContactsProvider.accountsRows = listOf(
            "user@gmail.com" to "com.google",
            "samsung_user" to "com.osp.app.signin",
            "vnd.sec.contact.phone" to "vnd.sec.contact.phone"
        )

        val accounts = DeviceContactsSaver.loadAvailableAccounts(context.contentResolver)
        assertTrue(accounts.contains(ContactsAccountOption.DEVICE_LOCAL))
        assertTrue(accounts.any { it.displayLabel.startsWith("Google") })
        assertTrue(accounts.any { it.displayLabel.startsWith("Samsung Account") })
        assertTrue(accounts.any { it.displayLabel.startsWith("Samsung Phone") })
    }

    @Test
    fun `saveApprovedContacts skips existing normalized phone numbers and refuses unapproved or invalid`() {
        FakeContactsProvider.existingPhones = listOf("0712 345 678", "+254110000111")

        val candidates = listOf(
            contact(1, "Existing One", "0712345678", "+254712345678", isApproved = true),
            contact(2, "New Contact", "0722999888", "+254722999888", isApproved = true),
            contact(3, "Unapproved", "0733111222", "+254733111222", isApproved = false),
            contact(4, "Invalid", "0712", "", isValid = false, isApproved = true)
        )

        val outcome = DeviceContactsSaver.saveApprovedContacts(
            context = context,
            candidates = candidates,
            account = ContactsAccountOption("Google • user@gmail.com", "user@gmail.com", "com.google"),
            totalInvalidInSource = 1
        )

        assertFalse(outcome.interrupted)
        assertEquals(3, outcome.totalApprovedInput)
        assertEquals(1, outcome.savedCount)
        assertEquals(1, outcome.skippedDuplicates)
        assertEquals(2, outcome.invalidExcluded)
        assertEquals(1, FakeContactsProvider.batchCalls)
        assertTrue(FakeContactsProvider.insertedPhones.contains("+254722999888"))
        assertFalse(FakeContactsProvider.insertedPhones.contains("+254712345678"))
        assertFalse(FakeContactsProvider.insertedPhones.contains("+254733111222"))
    }

    @Test
    fun `saveApprovedContacts chunks large contact lists into batches under Binder ceiling`() {
        val candidates = (0 until 175).map { index ->
            val suffix = index.toString().padStart(8, '0')
            contact(index.toLong() + 1, "User $index", "07$suffix", "+2547$suffix")
        }

        val outcome = DeviceContactsSaver.saveApprovedContacts(
            context = context,
            candidates = candidates,
            account = ContactsAccountOption.DEVICE_LOCAL
        )

        assertFalse(outcome.interrupted)
        assertEquals(175, outcome.savedCount)
        assertEquals(3, FakeContactsProvider.batchCalls) // 80 + 80 + 15
        assertEquals(175, FakeContactsProvider.insertedPhones.size)
    }

    @Test
    fun `saveApprovedContacts reports partial count when interrupted mid-batch`() {
        val candidates = (0 until 170).map { index ->
            val suffix = index.toString().padStart(8, '0')
            contact(index.toLong() + 1, "User $index", "07$suffix", "+2547$suffix")
        }
        FakeContactsProvider.failOnBatchNumber = 2

        val outcome = DeviceContactsSaver.saveApprovedContacts(
            context = context,
            candidates = candidates,
            account = ContactsAccountOption.DEVICE_LOCAL
        )

        assertTrue(outcome.interrupted)
        assertEquals(80, outcome.savedCount)
        assertTrue(outcome.errorMessage.orEmpty().contains("80"))
    }

    class FakeContactsProvider : ContentProvider() {
        companion object {
            var accountsRows: List<Pair<String, String>> = emptyList()
            var existingPhones: List<String> = emptyList()
            var insertedPhones: MutableList<String> = mutableListOf()
            var batchCalls: Int = 0
            var failOnBatchNumber: Int = -1

            fun reset() {
                accountsRows = emptyList()
                existingPhones = emptyList()
                insertedPhones = mutableListOf()
                batchCalls = 0
                failOnBatchNumber = -1
            }
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            return when (uri) {
                ContactsContract.RawContacts.CONTENT_URI -> {
                    MatrixCursor(
                        arrayOf(
                            ContactsContract.RawContacts.ACCOUNT_NAME,
                            ContactsContract.RawContacts.ACCOUNT_TYPE
                        )
                    ).apply {
                        accountsRows.forEach { (name, type) -> addRow(arrayOf(name, type)) }
                    }
                }

                ContactsContract.CommonDataKinds.Phone.CONTENT_URI -> {
                    MatrixCursor(arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)).apply {
                        existingPhones.forEach { phone -> addRow(arrayOf(phone)) }
                    }
                }

                else -> MatrixCursor(emptyArray())
            }
        }

        override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
            batchCalls++
            if (failOnBatchNumber in 1..batchCalls) {
                throw IllegalStateException("Simulated batch interruption")
            }
            val results = arrayOfNulls<ContentProviderResult>(operations.size)
            for (index in operations.indices) {
                val op = operations[index]
                val values = op.resolveValueBackReferences(results, index)
                if (values?.getAsString(ContactsContract.Data.MIMETYPE) == ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE) {
                    values.getAsString(ContactsContract.CommonDataKinds.Phone.NUMBER)?.let { insertedPhones.add(it) }
                }
                results[index] = ContentProviderResult(
                    Uri.withAppendedPath(ContactsContract.RawContacts.CONTENT_URI, (index + 1).toString())
                )
            }
            @Suppress("UNCHECKED_CAST")
            return results as Array<ContentProviderResult>
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
