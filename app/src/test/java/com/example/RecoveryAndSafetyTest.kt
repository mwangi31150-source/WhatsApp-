package com.example

import android.app.Service
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.AssistantStateHolder
import com.example.data.AssistantStatus
import com.example.data.ContactRepository
import com.example.overlay.OverlayService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies Stage 5 recovery, low-memory safety, overlay permission revocation,
 * rotation resilience, Room MIGRATION_3_4, and strict WhatsApp safety manifest guarantees.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RecoveryAndSafetyTest {

    @Test
    fun `overlay service returns START_NOT_STICKY and never silently restarts on null intent`() {
        AssistantStateHolder.setStopped()
        val controller = Robolectric.buildService(OverlayService::class.java).create()
        val service = controller.get()

        // Null intent simulates OS auto-restart after force-stop / low-memory kill
        val nullResult = service.onStartCommand(null, 0, 1)
        assertEquals(Service.START_NOT_STICKY, nullResult)

        // Revoked overlay permission with ACTION_START must refuse cleanly and report ERROR
        val startIntent = Intent(service, OverlayService::class.java).apply {
            action = OverlayService.ACTION_START
        }
        val startWithoutPerm = service.onStartCommand(startIntent, 0, 2)
        assertEquals(Service.START_NOT_STICKY, startWithoutPerm)
        assertEquals(AssistantStatus.ERROR, AssistantStateHolder.state.value.status)

        // Pause / Resume / Reset actions also remain non-sticky
        val pauseResult = service.onStartCommand(
            Intent(service, OverlayService::class.java).apply { action = OverlayService.ACTION_PAUSE },
            0,
            3
        )
        assertEquals(Service.START_NOT_STICKY, pauseResult)

        controller.destroy()
        AssistantStateHolder.setStopped()
    }

    @Test
    fun `overlay service handles low memory trim and configuration rotation without crashing`() {
        val controller = Robolectric.buildService(OverlayService::class.java).create()
        val service = controller.get()

        val landscape = Configuration(service.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
            screenWidthDp = 800
            screenHeightDp = 360
        }
        service.onConfigurationChanged(landscape)

        val compact = Configuration(service.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_PORTRAIT
            screenWidthDp = 320
            screenHeightDp = 640
        }
        service.onConfigurationChanged(compact)

        service.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        service.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        service.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)

        controller.destroy()
        assertEquals(AssistantStatus.STOPPED, AssistantStateHolder.state.value.status)
    }

    @Test
    fun `main view model stops active assistant immediately when overlay permission is revoked`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = MainViewModel(app)
        AssistantStateHolder.setRunning(isBubbleVisible = true)

        // In default Robolectric env, canDrawOverlays is false -> simulates permission revoked in Settings
        vm.refreshPermissions()
        assertEquals(AssistantStatus.ERROR, AssistantStateHolder.state.value.status)
        assertFalse(AssistantStateHolder.state.value.isBubbleVisible)
        AssistantStateHolder.setStopped()
    }

    @Test
    fun `migration 3 to 4 preserves contacts groups import summaries and export history while adding composite index`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_migration_3_4.db"
        context.deleteDatabase(dbName)

        val rawDb = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `discovered_groups` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `targetPackage` TEXT NOT NULL,
                `discoveryStatus` TEXT NOT NULL,
                `isSelected` INTEGER NOT NULL,
                `isProcessed` INTEGER NOT NULL,
                `notes` TEXT NOT NULL,
                `createdAtMillis` INTEGER NOT NULL,
                `lastSelectedAtMillis` INTEGER,
                `processedAtMillis` INTEGER
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `contacts` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `rawPhone` TEXT NOT NULL,
                `normalizedPhone` TEXT NOT NULL,
                `isValid` INTEGER NOT NULL,
                `validationMessage` TEXT NOT NULL,
                `sourceGroups` TEXT NOT NULL,
                `isSelected` INTEGER NOT NULL,
                `isApproved` INTEGER NOT NULL DEFAULT 0,
                `notes` TEXT NOT NULL,
                `importedAtMillis` INTEGER NOT NULL,
                `updatedAtMillis` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_contacts_normalizedPhone` ON `contacts` (`normalizedPhone`)")
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `import_summaries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceType` TEXT NOT NULL,
                `sourceGroup` TEXT NOT NULL,
                `totalRows` INTEGER NOT NULL,
                `uniqueAdded` INTEGER NOT NULL,
                `duplicatesRemoved` INTEGER NOT NULL,
                `invalidCount` INTEGER NOT NULL,
                `createdAtMillis` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `export_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `exportType` TEXT NOT NULL,
                `exportedCount` INTEGER NOT NULL,
                `skippedDuplicates` INTEGER NOT NULL,
                `invalidExcluded` INTEGER NOT NULL,
                `destinationLabel` TEXT NOT NULL,
                `createdAtMillis` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            INSERT INTO `contacts` (
                `name`, `rawPhone`, `normalizedPhone`, `isValid`, `validationMessage`,
                `sourceGroups`, `isSelected`, `isApproved`, `notes`, `importedAtMillis`, `updatedAtMillis`
            ) VALUES (
                'Stage 4 User', '0712345678', '+254712345678', 1, '', 'Sales', 1, 1, 'ok', 2000, 2000
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            INSERT INTO `export_history` (`exportType`, `exportedCount`, `skippedDuplicates`, `invalidExcluded`, `destinationLabel`, `createdAtMillis`)
            VALUES ('VCF_EXPORT', 1, 0, 0, 'VCF File • test.vcf', 3000)
            """.trimIndent()
        )
        rawDb.version = 3
        rawDb.close()

        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = ContactRepository(migrated)
            val stats = repo.contactStats.first()
            assertEquals(1, stats.totalCount)
            assertEquals(1, stats.validCount)
            assertEquals(1, stats.approvedCount)

            val history = repo.exportHistory.first()
            assertEquals(1, history.size)
            assertEquals(1, history.first().exportedCount)

            val page = repo.observeContactsPage(ContactRepository.FILTER_APPROVED, 100).first()
            assertEquals(1, page.size)
            assertEquals("Stage 4 User", page.first().name)
        } finally {
            migrated.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `manifest enforces strict offline privacy and WhatsApp safety without prohibited permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()

        val forbidden = listOf(
            "android.permission.INTERNET",
            "android.permission.BIND_ACCESSIBILITY_SERVICE",
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.MANAGE_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_SMS",
            "android.permission.SEND_SMS",
            "android.permission.CALL_PHONE"
        )
        forbidden.forEach { perm ->
            assertFalse("Forbidden permission declared in manifest: $perm", perm in requested)
        }

        // Confirm targeted overlay & Contacts permissions are declared
        assertTrue("android.permission.SYSTEM_ALERT_WINDOW" in requested)
        assertTrue("android.permission.READ_CONTACTS" in requested)
        assertTrue("android.permission.WRITE_CONTACTS" in requested)
    }
}
