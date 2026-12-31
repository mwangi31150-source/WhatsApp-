package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.contacts.RawImportedContact
import com.example.data.AppDatabase
import com.example.data.ContactEntity
import com.example.data.ContactRepository
import com.example.data.ExportActionType
import com.example.data.GroupRepository
import com.example.data.ImportSourceType
import com.example.data.ThemeMode
import com.example.data.WhatsAppTarget
import com.example.export.VcfExporter
import com.example.export.VcfShareHelper
import com.example.security.AppLockStatus
import com.example.security.BiometricAvailability
import com.example.security.DatabaseEncryptionMigrator
import com.example.security.DatabaseKeyManager
import com.example.security.DatabaseMigrationStatus
import com.example.security.PinSecurityManager
import com.example.security.PinVerificationResult
import com.example.ui.privacy.PrivacyManagementScreen
import com.example.ui.privacy.PrivacyPolicyScreen
import com.example.ui.security.AppLockScreen
import com.example.ui.theme.WhatsAppContactCollectorTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.KeyGenerator

/**
 * Stage 6 automated security, encryption-helper, PIN/lockout, file-confinement,
 * complete deletion, manifest/backup audit, and Compose UI tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage6SecurityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `pin is never stored in plaintext and uses unique random salt`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_pin_storage_${System.nanoTime()}"
        val manager = PinSecurityManager(context, prefsName = prefsName)

        val pin = "482917"
        assertTrue(manager.setPin(pin).isSuccess)

        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val rawValues = prefs.all.values.joinToString("|")
        assertFalse("Plaintext PIN must never appear in SharedPreferences", rawValues.contains(pin))
        val firstHash = prefs.getString("pin_hash", null)
        val firstSalt = prefs.getString("pin_salt", null)
        assertTrue(!firstHash.isNullOrBlank())
        assertTrue(!firstSalt.isNullOrBlank())

        // Re-setting the exact same PIN must produce a fresh salt and distinct hash
        assertTrue(manager.setPin(pin).isSuccess)
        val secondHash = prefs.getString("pin_hash", null)
        val secondSalt = prefs.getString("pin_salt", null)
        assertNotEquals(firstSalt, secondSalt)
        assertNotEquals(firstHash, secondHash)

        assertTrue(manager.verifyPin(pin) is PinVerificationResult.Success)
        assertTrue(manager.verifyPin("000000") is PinVerificationResult.Invalid)
    }

    @Test
    fun `pin enforces escalating retry lockouts and survives restart`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var fakeNow = 1_000_000L
        val prefsName = "test_pin_lockout_${System.nanoTime()}"
        val manager = PinSecurityManager(context, clockMillis = { fakeNow }, prefsName = prefsName)
        assertTrue(manager.setPin("2580").isSuccess)

        // First 4 failures stay invalid without lockout
        repeat(4) { idx ->
            val res = manager.verifyPin("1111")
            assertTrue(res is PinVerificationResult.Invalid)
            assertEquals(idx + 1, (res as PinVerificationResult.Invalid).failedAttempts)
        }

        // 5th failure triggers 30s lockout
        val fifth = manager.verifyPin("1111")
        assertTrue(fifth is PinVerificationResult.LockedOut)
        assertEquals(30L, (fifth as PinVerificationResult.LockedOut).remainingSeconds)

        // Recreate manager (simulating force-stop / restart) — lockout must persist
        val restarted = PinSecurityManager(context, clockMillis = { fakeNow + 10_000L }, prefsName = prefsName)
        val duringLockout = restarted.verifyPin("2580") // even correct PIN is blocked during timeout
        assertTrue(duringLockout is PinVerificationResult.LockedOut)
        assertEquals(20L, (duringLockout as PinVerificationResult.LockedOut).remainingSeconds)

        // After 30s expires, failures 6..7 stay locked at 30s, 8 escalates to 120s, 10 escalates to 300s
        fakeNow += 31_000L
        val sixth = restarted.verifyPin("1111") // 6
        assertTrue(sixth is PinVerificationResult.LockedOut)
        assertEquals(30L, (sixth as PinVerificationResult.LockedOut).remainingSeconds)

        fakeNow += 31_000L
        val seventh = restarted.verifyPin("1111") // 7
        assertTrue(seventh is PinVerificationResult.LockedOut)
        assertEquals(30L, (seventh as PinVerificationResult.LockedOut).remainingSeconds)

        fakeNow += 31_000L
        val eighth = restarted.verifyPin("1111") // 8
        assertTrue(eighth is PinVerificationResult.LockedOut)
        assertEquals(120L, (eighth as PinVerificationResult.LockedOut).remainingSeconds)

        fakeNow += 121_000L
        val ninth = restarted.verifyPin("1111") // 9
        assertTrue(ninth is PinVerificationResult.LockedOut)
        assertEquals(120L, (ninth as PinVerificationResult.LockedOut).remainingSeconds)

        fakeNow += 121_000L
        val tenth = restarted.verifyPin("1111") // 10
        assertTrue(tenth is PinVerificationResult.LockedOut)
        assertEquals(300L, (tenth as PinVerificationResult.LockedOut).remainingSeconds)

        // Correct PIN after lockout clears failure counter
        fakeNow += 301_000L
        assertTrue(restarted.verifyPin("2580") is PinVerificationResult.Success)
        assertEquals(0, restarted.getStatus().failedAttempts)
    }

    @Test
    fun `change and disable pin require verifying current pin`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_pin_manage_${System.nanoTime()}"
        val manager = PinSecurityManager(context, prefsName = prefsName)
        assertTrue(manager.setPin("1234").isSuccess)

        assertTrue(manager.changePin("9999", "5678") is PinVerificationResult.Invalid)
        assertTrue(manager.disableLock("9999") is PinVerificationResult.Invalid)
        assertTrue(manager.getStatus().isLockEnabled)

        assertTrue(manager.changePin("1234", "5678") is PinVerificationResult.Success)
        assertTrue(manager.verifyPin("1234") is PinVerificationResult.Invalid)
        assertTrue(manager.verifyPin("5678") is PinVerificationResult.Success)

        assertTrue(manager.disableLock("5678") is PinVerificationResult.Success)
        assertFalse(manager.getStatus().isLockEnabled)
        assertFalse(manager.getStatus().isPinConfigured)
    }

    @Test
    fun `database key manager wraps with AES-GCM uniquely and rejects tampering`() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val secretKey = keyGen.generateKey()

        val p1 = DatabaseKeyManager.generateRandomPassphrase()
        val p2 = DatabaseKeyManager.generateRandomPassphrase()
        assertEquals(32, p1.size)
        assertEquals(32, p2.size)
        assertFalse("Random passphrases must differ", p1.contentEquals(p2))

        val hex1 = DatabaseKeyManager.toHexPassphrase(p1)
        val hex2 = DatabaseKeyManager.toHexPassphrase(p2)
        assertEquals(64, hex1.length)
        assertTrue(hex1.all { it in '0'..'9' || it in 'a'..'f' })
        assertNotEquals(hex1, hex2)
        assertFalse(hex1.toByteArray(Charsets.US_ASCII).contains(0.toByte()))

        val wrappedA = DatabaseKeyManager.wrapWithKey(p1, secretKey)
        val wrappedB = DatabaseKeyManager.wrapWithKey(p1, secretKey)
        assertFalse("Each GCM wrap must use a fresh random IV", wrappedA.contentEquals(wrappedB))

        val unwrapped = DatabaseKeyManager.unwrapWithKey(wrappedA, secretKey)
        assertArrayEquals(p1, unwrapped)

        // Flip a byte in ciphertext and ensure GCM authentication rejects it
        val tampered = wrappedA.copyOf()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0xFF).toByte()
        try {
            DatabaseKeyManager.unwrapWithKey(tampered, secretKey)
            fail("Tampered ciphertext must throw during GCM unwrap")
        } catch (_: Exception) {
            // Expected
        }
    }

    @Test
    fun `database encryption migrator identifies plaintext sqlite headers accurately`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "db_mig_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            val missing = File(tempDir, "missing.db")
            assertFalse(DatabaseEncryptionMigrator.isUnencryptedSqliteFile(missing))
            assertEquals(
                DatabaseMigrationStatus.NotNeeded,
                DatabaseEncryptionMigrator.migrateToEncryptedIfNeeded(missing, ByteArray(32) { 1 })
            )

            val plain = File(tempDir, "plain.db")
            plain.writeBytes("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(64))
            assertTrue(DatabaseEncryptionMigrator.isUnencryptedSqliteFile(plain))

            val encrypted = File(tempDir, "encrypted.db")
            encrypted.writeBytes(DatabaseKeyManager.generateRandomPassphrase(96))
            assertFalse(DatabaseEncryptionMigrator.isUnencryptedSqliteFile(encrypted))
            assertEquals(
                DatabaseMigrationStatus.AlreadyEncrypted,
                DatabaseEncryptionMigrator.migrateToEncryptedIfNeeded(encrypted, ByteArray(32) { 2 })
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `vcf export file helper enforces path confinement and supports full cleanup`() {
        runCatching {
            val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        VcfShareHelper.deleteAllGeneratedExportFiles(context)

        val plan = VcfExporter.buildExportPlan(
            candidates = listOf(
                ContactEntity(
                    name = "Amina",
                    rawPhone = "0712345678",
                    normalizedPhone = "+254712345678",
                    isValid = true,
                    isApproved = true
                )
            ),
            totalInvalidInSource = 0
        )
        val prepared = VcfShareHelper.prepareShareFile(context, plan, "test_stage6.vcf").getOrThrow()

        // Content URI must never leak app-private raw file paths
        val uriString = prepared.contentUri.toString()
        assertTrue(uriString.startsWith("content://"))
        assertFalse(uriString.contains(context.dataDir.absolutePath))

        // Share intent must grant temporary read-only URI permission
        val shareIntent = VcfShareHelper.buildShareIntent(context, prepared.contentUri, "test_stage6.vcf")
        assertTrue((shareIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        val listed = VcfShareHelper.listGeneratedExportFiles(context)
        assertEquals(1, listed.size)
        assertEquals("test_stage6.vcf", listed.first().fileName)

        // Create a sentinel file outside cache/exports and verify path traversal cannot delete it
        val sentinel = File(context.cacheDir, "sentinel_do_not_delete.txt").apply { writeText("safe") }
        try {
            assertFalse(VcfShareHelper.deleteGeneratedExportFile(context, "../sentinel_do_not_delete.txt"))
            assertFalse(VcfShareHelper.deleteGeneratedExportFile(context, "../../databases/test.db"))
            assertTrue("Traversal target must remain intact", sentinel.exists())

            assertTrue(VcfShareHelper.deleteGeneratedExportFile(context, "test_stage6.vcf"))
            assertTrue(VcfShareHelper.listGeneratedExportFiles(context).isEmpty())
        } finally {
            sentinel.delete()
            VcfShareHelper.deleteAllGeneratedExportFiles(context)
        }
    }

    @Test
    fun `complete data deletion erases contacts groups import summaries and export history`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val contactRepo = ContactRepository(db)
            val groupRepo = GroupRepository(db.groupDao())

            contactRepo.importContacts(
                incoming = listOf(
                    RawImportedContact("Jane", "0711111111", "Team A"),
                    RawImportedContact("John", "0722222222", "Team B")
                ),
                sourceType = ImportSourceType.MANUAL
            )
            contactRepo.recordExportHistory(ExportActionType.VCF_EXPORT, 2, 0, 0, "test.vcf")
            groupRepo.addGroup("Team A", WhatsAppTarget.WHATSAPP)

            assertEquals(2, contactRepo.contactStats.first().totalCount)
            assertEquals(1, contactRepo.importSummaries.first().size)
            assertEquals(1, contactRepo.exportHistory.first().size)
            assertEquals(1, groupRepo.allGroups.first().size)

            assertEquals(2, contactRepo.deleteAllContacts())
            assertEquals(1, contactRepo.clearImportHistory())
            assertEquals(1, contactRepo.clearExportHistory())
            assertEquals(1, groupRepo.deleteAllGroups())

            assertEquals(0, contactRepo.contactStats.first().totalCount)
            assertTrue(contactRepo.importSummaries.first().isEmpty())
            assertTrue(contactRepo.exportHistory.first().isEmpty())
            assertTrue(groupRepo.allGroups.first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `manifest disables cloud backup and excludes sensitive permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val appInfo = pkgInfo.applicationInfo
        assertTrue(appInfo != null)
        assertFalse(
            "allowBackup must be false so contacts are never uploaded to cloud backups",
            (appInfo!!.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        )

        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        val forbidden = listOf(
            "android.permission.INTERNET",
            "android.permission.BIND_ACCESSIBILITY_SERVICE",
            "android.permission.READ_SMS",
            "android.permission.SEND_SMS",
            "android.permission.READ_CALL_LOG",
            "android.permission.WRITE_CALL_LOG",
            "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.MANAGE_EXTERNAL_STORAGE"
        )
        val violations = forbidden.filter { it in requested }
        assertTrue("Prohibited permissions found: $violations", violations.isEmpty())
    }

    @Test
    fun `privacy management and policy and app lock screens render cleanly`() {
        var submittedPin = ""
        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                AppLockScreen(
                    showBiometricButton = true,
                    errorMessage = null,
                    lockoutUntilEpochMs = 0L,
                    onSubmitPin = { submittedPin = it },
                    onBiometricClick = {},
                    onClearError = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pin_key_1").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("pin_key_2").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("pin_key_3").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("pin_key_4").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("app_lock_unlock_button").performScrollTo().performClick()
        assertEquals("1234", submittedPin)
    }

    @Test
    fun `privacy center and policy screens display key disclosures`() {
        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                PrivacyManagementScreen(
                    mainState = MainUiState(),
                    contactsState = ContactsUiState(totalContactCount = 3, selectedCount = 1),
                    encryptionDetail = "Encrypted with SQLCipher (AES-256) • Keystore-protected",
                    isDatabaseEncrypted = true,
                    appLockStatus = AppLockStatus(isPinConfigured = false, isLockEnabled = false),
                    biometricAvailability = BiometricAvailability.AVAILABLE,
                    hasContactsPermission = false,
                    onBackClick = {},
                    onViewContactsClick = {},
                    onDeleteSelectedContacts = {},
                    onDeleteAllContacts = {},
                    onClearImportHistory = {},
                    onClearExportHistory = {},
                    onDeleteAllGroups = {},
                    onDeleteExportFile = {},
                    onDeleteAllExportFiles = {},
                    onSetPin = { null },
                    onChangePin = { _, _ -> null },
                    onDisableLock = { null },
                    onToggleBiometric = {},
                    onLockNowClick = {},
                    onOpenOverlaySettings = {},
                    onOpenUsageAccessSettings = {},
                    onOpenNotificationSettings = {},
                    onOpenPrivacyPolicy = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("privacy_encryption_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("privacy_delete_all_contacts_row").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("privacy_open_policy_row").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `privacy policy screen confirms offline local storage and deletion`() {
        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                PrivacyPolicyScreen(onBackClick = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("What Information Is Stored").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("No Server Uploads or Tracking").performScrollTo().assertIsDisplayed()
    }
}
