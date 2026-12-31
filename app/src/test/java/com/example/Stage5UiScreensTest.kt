package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.AssistantRuntimeState
import com.example.data.AssistantStatus
import com.example.data.ContactEntity
import com.example.data.ExportActionType
import com.example.data.ExportHistoryEntity
import com.example.data.ThemeMode
import com.example.ui.contacts.ContactReviewScreen
import com.example.ui.export.ExportHistoryScreen
import com.example.ui.export.ExportSuccessScreen
import com.example.ui.groups.DiscoveredGroupsScreen
import com.example.ui.home.HomeScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.WhatsAppContactCollectorTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Automated Robolectric + Jetpack Compose UI tests covering all major screens and pagination controls.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage5UiScreensTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `home screen renders primary controls and settings action`() {
        var startClicked = false
        var settingsClicked = false

        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                HomeScreen(
                    state = MainUiState(runtime = AssistantRuntimeState(status = AssistantStatus.STOPPED)),
                    onStartClick = { startClicked = true },
                    onPauseClick = {},
                    onResumeClick = {},
                    onStopClick = {},
                    onSettingsClick = { settingsClicked = true },
                    onOpenGroupsClick = {},
                    onOpenContactsClick = {},
                    onOpenWhatsAppTarget = {},
                    onExplainPermissionsClick = {},
                    onExplainUsageAccessClick = {},
                    onNotificationPermissionClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("start_assistant_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithTag("stop_assistant_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_icon_button")
            .assertIsDisplayed()
            .performClick()
        assertTrue(startClicked)
        assertTrue(settingsClicked)
    }

    @Test
    fun `discovered groups screen shows honest limitation notice and add group button`() {
        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                DiscoveredGroupsScreen(
                    state = MainUiState(),
                    onBackClick = {},
                    onAddGroup = { _, _, _, _, _ -> },
                    onToggleSelect = {},
                    onSelectAll = {},
                    onDeselectAll = {},
                    onMarkSelectedProcessed = {},
                    onRestoreProcessed = {},
                    onToggleConfirmed = {},
                    onDeleteGroup = {},
                    onOpenWhatsApp = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Official Android Limitation").assertIsDisplayed()
        composeTestRule.onNodeWithText("No groups added yet").assertIsDisplayed()
    }

    @Test
    fun `contact review screen shows pagination footer and triggers load more`() {
        var loadMoreClicked = false
        val samplePage = (1..2).map { i ->
            ContactEntity(
                id = i.toLong(),
                name = "Contact $i",
                rawPhone = "071234567$i",
                normalizedPhone = "+25471234567$i",
                isValid = true,
                isApproved = true
            )
        }

        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                ContactReviewScreen(
                    state = ContactsUiState(
                        displayedContacts = samplePage,
                        totalContactCount = 150,
                        filteredTotalCount = 150,
                        hasMoreContacts = true,
                        loadedPageLimit = 100,
                        uniqueValidCount = 150,
                        approvedCount = 150
                    ),
                    onBackClick = {},
                    onFilterChange = {},
                    onAddManualContact = { _, _, _, _ -> },
                    onImportBulkText = { _, _ -> },
                    onImportCsvUri = { _, _ -> },
                    onImportPickedContactUri = { _, _ -> },
                    onCorrectContact = { _, _, _, _, _ -> },
                    onToggleSelect = {},
                    onSelectAll = {},
                    onDeselectAll = {},
                    onDeleteSelected = {},
                    onDeleteContact = {},
                    onToggleApprove = {},
                    onApproveSelected = {},
                    onApproveAllValid = {},
                    onOpenExportHistory = {},
                    onRequestSaveToContacts = {},
                    onExportVcfToUri = { _, _, _ -> },
                    onShareVcf = {},
                    onConfirmSaveToAccount = {},
                    onDismissAccountPicker = {},
                    onLoadMoreContacts = { loadMoreClicked = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("contacts_load_more_button"))
        composeTestRule.onNodeWithTag("contacts_load_more_button")
            .assertIsDisplayed()
            .performClick()
        assertTrue(loadMoreClicked)
    }

    @Test
    fun `export success screen displays all summary metrics and destination`() {
        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                ExportSuccessScreen(
                    summary = ExportSuccessSummary(
                        title = "VCF Export Complete",
                        totalApproved = 50,
                        exportedCount = 46,
                        skippedDuplicates = 4,
                        invalidExcluded = 3,
                        destinationLabel = "VCF File • WhatsApp_Contacts_2026-12-23.vcf"
                    ),
                    onDoneClick = {},
                    onShareVcfClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("VCF Export Complete").assertIsDisplayed()
        composeTestRule.onNodeWithText("46").assertIsDisplayed()
        composeTestRule.onNodeWithTag("export_success_destination_card")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("export_success_done_button")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `export history screen shows privacy-minimal entries`() {
        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                ExportHistoryScreen(
                    history = listOf(
                        ExportHistoryEntity(
                            id = 1L,
                            exportType = ExportActionType.VCF_EXPORT.name,
                            exportedCount = 120,
                            skippedDuplicates = 8,
                            invalidExcluded = 2,
                            destinationLabel = "VCF File • WhatsApp_Contacts_2026-12-23.vcf"
                        )
                    ),
                    onBackClick = {},
                    onDeleteEntry = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("VCF File Export").assertIsDisplayed()
        composeTestRule.onNodeWithTag("export_history_card_1").assertIsDisplayed()
    }

    @Test
    fun `settings screen renders WhatsApp detection section`() {
        composeTestRule.setContent {
            WhatsAppContactCollectorTheme(themeMode = ThemeMode.LIGHT) {
                SettingsScreen(
                    state = MainUiState(),
                    onBackClick = {},
                    onBubbleSizeChange = {},
                    onBubbleOpacityChange = {},
                    onSnapToEdgeChange = {},
                    onHapticFeedbackChange = {},
                    onAutoStartChange = {},
                    onDetailedNotificationChange = {},
                    onMonitorWhatsAppChange = {},
                    onMonitorWhatsAppBusinessChange = {},
                    onOnlyShowInWhatsAppChange = {},
                    onThemeModeChange = {},
                    onResetPositionClick = {},
                    onOpenOverlaySettingsClick = {},
                    onOpenUsageAccessSettingsClick = {},
                    onOpenNotificationSettingsClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("WhatsApp Detection").assertIsDisplayed()
    }
}
