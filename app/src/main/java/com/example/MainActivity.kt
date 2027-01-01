package com.example

import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import android.Manifest
import com.example.ui.groups.ChatImportDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.data.AppDatabase
import com.example.export.VcfShareHelper
import com.example.permission.PermissionHelper
import com.example.security.BiometricAvailability
import com.example.security.BiometricHelper
import com.example.security.PinSecurityManager
import com.example.security.PinVerificationResult
import com.example.ui.components.ContactsPermissionExplanationDialog
import com.example.ui.components.PermissionExplanationDialog
import com.example.ui.components.UsageAccessExplanationDialog
import com.example.ui.contacts.ContactReviewScreen
import com.example.ui.export.ExportHistoryScreen
import com.example.ui.export.ExportSuccessScreen
import com.example.ui.groups.DiscoveredGroupsScreen
import com.example.ui.home.HomeScreen
import com.example.ui.privacy.PrivacyManagementScreen
import com.example.ui.privacy.PrivacyPolicyScreen
import com.example.ui.security.AppLockScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.WhatsAppContactCollectorTheme
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val contactsViewModel: ContactsViewModel by viewModels()
    private lateinit var pinSecurityManager: PinSecurityManager

    private var pendingDeepLinkRoute by mutableStateOf<String?>(null)
    private var appLockStatus by mutableStateOf(com.example.security.AppLockStatus())
    private var isAppLocked by mutableStateOf(false)
    private var lockErrorMessage by mutableStateOf<String?>(null)
    private var biometricPromptActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pinSecurityManager = PinSecurityManager(
            context = this,
            elapsedMillis = android.os.SystemClock::elapsedRealtime
        )
        appLockStatus = pinSecurityManager.getStatus()
        isAppLocked = if (savedInstanceState != null) {
            savedInstanceState.getBoolean(STATE_IS_LOCKED, appLockStatus.isLockEnabled)
        } else {
            appLockStatus.isLockEnabled
        }
        applyWindowSecurityFlag()
        pendingDeepLinkRoute = intent?.getStringExtra(EXTRA_OPEN_ROUTE)
        // Not again after rotation or when reopened from Recents.
        if (savedInstanceState == null &&
            (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        ) {
            handleSharedChat(intent)
            handleProposedGroup(intent)
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val contactsState by contactsViewModel.uiState.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }
            val navController = rememberNavController()
            val context = LocalContext.current
            val coroutineScope = rememberCoroutineScope()

            val biometricAvailability = remember { BiometricHelper.checkAvailability(context) }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshPermissions()
            }

            // Requested ONLY when the user taps Save to Android Contacts
            val contactsPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val allGranted = results[Manifest.permission.READ_CONTACTS] == true &&
                    results[Manifest.permission.WRITE_CONTACTS] == true
                contactsViewModel.onContactsPermissionResult(allGranted)
            }

            // Support deep linking from the floating assistant menu into Groups or Contact Review
            LaunchedEffect(pendingDeepLinkRoute, isAppLocked) {
                if (isAppLocked) return@LaunchedEffect
                val route = pendingDeepLinkRoute ?: return@LaunchedEffect
                pendingDeepLinkRoute = null
                if (route == ROUTE_GROUPS || route == ROUTE_CONTACTS || route == ROUTE_PRIVACY) {
                    navController.navigate(route) {
                        launchSingleTop = true
                    }
                }
            }

            LaunchedEffect(Unit) {
                contactsViewModel.messages.collect { message ->
                    snackbarHostState.showSnackbar(message)
                }
            }

            LaunchedEffect(Unit) {
                contactsViewModel.events.collect { event ->
                    when (event) {
                        ContactsUiEvent.OpenSuccessScreen -> {
                            navController.navigate(ROUTE_EXPORT_SUCCESS) {
                                launchSingleTop = true
                            }
                        }

                        is ContactsUiEvent.LaunchShareSheet -> {
                            val launched = VcfShareHelper.launchShareChooser(
                                context = context,
                                contentUri = event.uri,
                                fileName = event.fileName
                            )
                            if (!launched) {
                                snackbarHostState.showSnackbar("No app available to share the VCF file.")
                            }
                        }

                        ContactsUiEvent.RequestContactsPermissions -> {
                            contactsPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CONTACTS,
                                    Manifest.permission.WRITE_CONTACTS
                                )
                            )
                        }

                        is ContactsUiEvent.ShowMessage -> {
                            snackbarHostState.showSnackbar(event.text)
                        }
                    }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.events.collect { event ->
                    when (event) {
                        is UiEvent.ShowMessage -> {
                            val text = if (event.formatArg != null) {
                                context.getString(event.resId, event.formatArg)
                            } else {
                                context.getString(event.resId)
                            }
                            snackbarHostState.showSnackbar(text)
                        }

                        UiEvent.RequestNotificationPermission -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }

                        UiEvent.OpenOverlaySettings -> {
                            val opened = PermissionHelper.safelyLaunchIntent(
                                context,
                                PermissionHelper.buildOverlayPermissionIntent(context)
                            )
                            if (!opened) {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.msg_settings_open_failed)
                                )
                            }
                        }

                        UiEvent.OpenUsageAccessSettings -> {
                            val opened = PermissionHelper.safelyLaunchIntent(
                                context = context,
                                intent = PermissionHelper.buildUsageAccessSettingsIntent(context),
                                fallbackIntent = PermissionHelper.buildUsageAccessSettingsFallbackIntent()
                            )
                            if (!opened) {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.msg_settings_open_failed)
                                )
                            }
                        }

                        UiEvent.OpenNotificationSettings -> {
                            val opened = PermissionHelper.safelyLaunchIntent(
                                context,
                                PermissionHelper.buildAppNotificationSettingsIntent(context)
                            )
                            if (!opened) {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.msg_settings_open_failed)
                                )
                            }
                        }
                    }
                }
            }

            WhatsAppContactCollectorTheme(themeMode = state.settings.themeMode) {
                if (isAppLocked && appLockStatus.isLockEnabled) {
                    val canUseBiometric = appLockStatus.isBiometricEnabled &&
                        biometricAvailability == BiometricAvailability.AVAILABLE

                    AppLockScreen(
                        showBiometricButton = canUseBiometric,
                        errorMessage = lockErrorMessage,
                        lockoutUntilEpochMs = appLockStatus.lockoutUntilEpochMs,
                        onSubmitPin = { candidate ->
                            when (val result = pinSecurityManager.verifyPin(candidate)) {
                                PinVerificationResult.Success -> {
                                    appLockStatus = pinSecurityManager.getStatus()
                                    lockErrorMessage = null
                                    isAppLocked = false
                                }

                                is PinVerificationResult.Invalid -> {
                                    appLockStatus = pinSecurityManager.getStatus()
                                    lockErrorMessage = getString(
                                        R.string.app_lock_invalid_pin,
                                        result.remainingBeforeLockout
                                    )
                                }

                                is PinVerificationResult.LockedOut -> {
                                    appLockStatus = pinSecurityManager.getStatus()
                                    lockErrorMessage = getString(
                                        R.string.app_lock_lockout_msg,
                                        result.remainingSeconds
                                    )
                                }

                                PinVerificationResult.NotConfigured -> {
                                    isAppLocked = false
                                }
                            }
                        },
                        onBiometricClick = {
                            if (canUseBiometric && !appLockStatus.isLockedOut()) {
                                biometricPromptActive = true
                                BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    title = getString(R.string.app_name),
                                    subtitle = getString(R.string.app_lock_subtitle),
                                    negativeButtonText = "Use PIN",
                                    onSuccess = {
                                        biometricPromptActive = false
                                        pinSecurityManager.onBiometricUnlockSucceeded()
                                        appLockStatus = pinSecurityManager.getStatus()
                                        lockErrorMessage = null
                                        isAppLocked = false
                                    },
                                    onError = { err ->
                                        biometricPromptActive = false
                                        lockErrorMessage = err
                                    },
                                    onFallbackToPin = {
                                        biometricPromptActive = false
                                    }
                                )
                            }
                        },
                        onClearError = { lockErrorMessage = null }
                    )
                } else {
                    val chatImport by contactsViewModel.chatImport.collectAsStateWithLifecycle()
                    chatImport?.let { preview ->
                        ChatImportDialog(
                            preview = preview,
                            onConfirm = {
                                contactsViewModel.confirmChatImport()
                                navController.navigate(ROUTE_CONTACTS) { launchSingleTop = true }
                            },
                            onDismiss = contactsViewModel::dismissChatImport
                        )
                    }
                    val pendingGroupName by contactsViewModel.pendingGroupName.collectAsStateWithLifecycle()
                    pendingGroupName?.let { name ->
                        AlertDialog(
                            onDismissRequest = contactsViewModel::dismissPendingGroup,
                            title = { Text("Add this group?") },
                            text = { Text(name) },
                            confirmButton = {
                                TextButton(onClick = contactsViewModel::confirmPendingGroup) { Text("Add") }
                            },
                            dismissButton = {
                                TextButton(onClick = contactsViewModel::dismissPendingGroup) { Text("Cancel") }
                            }
                        )
                    }
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
                    ) { innerPadding ->
                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_HOME
                        ) {
                            composable(ROUTE_HOME) {
                                HomeScreen(
                                    state = state,
                                    onStartClick = viewModel::onStartClicked,
                                    onPauseClick = viewModel::onPauseClicked,
                                    onResumeClick = viewModel::onResumeClicked,
                                    onStopClick = viewModel::onStopClicked,
                                    onSettingsClick = {
                                        navController.navigate(ROUTE_SETTINGS) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenGroupsClick = {
                                        navController.navigate(ROUTE_GROUPS) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenContactsClick = {
                                        navController.navigate(ROUTE_CONTACTS) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenWhatsAppTarget = viewModel::openWhatsAppTarget,
                                    onExplainPermissionsClick = viewModel::openPermissionDialog,
                                    onExplainUsageAccessClick = viewModel::openUsageAccessDialog,
                                    onNotificationPermissionClick = viewModel::onNotificationPermissionAction,
                                    onOpenPrivacyCenterClick = {
                                        contactsViewModel.refreshGeneratedExportFiles()
                                        navController.navigate(ROUTE_PRIVACY) {
                                            launchSingleTop = true
                                        }
                                    },
                                    contactsSummaryText = "${contactsState.uniqueValidCount} unique • ${contactsState.totalDuplicatesRemoved} dup merged • ${contactsState.invalidCount} invalid",
                                    contentPadding = innerPadding
                                )
                            }

                            composable(ROUTE_GROUPS) {
                                val chatPicker = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.OpenDocument()
                                ) { uri -> uri?.let(contactsViewModel::previewChatExport) }
                                DiscoveredGroupsScreen(
                                    onImportChat = { chatPicker.launch(arrayOf("text/plain")) },
                                    state = state,
                                    onBackClick = { navController.popBackStack() },
                                    onAddGroup = viewModel::addGroup,
                                    onToggleSelect = viewModel::toggleGroupSelection,
                                    onSelectAll = viewModel::selectAllGroups,
                                    onDeselectAll = viewModel::deselectAllGroups,
                                    onMarkSelectedProcessed = viewModel::markSelectedGroupsProcessed,
                                    onRestoreProcessed = viewModel::restoreProcessedGroup,
                                    onToggleConfirmed = viewModel::toggleGroupConfirmed,
                                    onDeleteGroup = viewModel::deleteGroup,
                                    onOpenWhatsApp = viewModel::openWhatsAppTarget
                                )
                            }

                            composable(ROUTE_CONTACTS) {
                                ContactReviewScreen(
                                    state = contactsState,
                                    onBackClick = { navController.popBackStack() },
                                    onFilterChange = contactsViewModel::setFilter,
                                    onAddManualContact = contactsViewModel::addManualContact,
                                    onImportBulkText = contactsViewModel::importBulkText,
                                    onImportCsvUri = contactsViewModel::importFromCsvUri,
                                    onImportPickedContactUri = contactsViewModel::importFromPickedContactUri,
                                    onCorrectContact = contactsViewModel::correctContact,
                                    onToggleSelect = contactsViewModel::toggleSelection,
                                    onSelectAll = contactsViewModel::selectAll,
                                    onDeselectAll = contactsViewModel::deselectAll,
                                    onDeleteSelected = contactsViewModel::deleteSelected,
                                    onDeleteContact = contactsViewModel::deleteContact,
                                    onToggleApprove = contactsViewModel::toggleApproved,
                                    onApproveSelected = contactsViewModel::approveSelected,
                                    onApproveAllValid = contactsViewModel::approveAllValid,
                                    onOpenExportHistory = {
                                        navController.navigate(ROUTE_EXPORT_HISTORY) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onRequestSaveToContacts = { scope ->
                                        val hasRead = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.READ_CONTACTS
                                        ) == PackageManager.PERMISSION_GRANTED
                                        val hasWrite = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.WRITE_CONTACTS
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasRead && hasWrite) {
                                            contactsViewModel.openAccountPickerForScope(scope)
                                        } else {
                                            contactsViewModel.openContactsPermissionDialog(scope)
                                        }
                                    },
                                    onExportVcfToUri = contactsViewModel::exportVcfToUri,
                                    onShareVcf = contactsViewModel::shareVcf,
                                    onConfirmSaveToAccount = contactsViewModel::saveApprovedToDeviceContacts,
                                    onDismissAccountPicker = contactsViewModel::dismissAccountPickerDialog,
                                    onLoadMoreContacts = contactsViewModel::loadMoreContacts
                                )
                            }

                            composable(ROUTE_EXPORT_SUCCESS) {
                                ExportSuccessScreen(
                                    summary = contactsState.lastExportSuccess,
                                    onDoneClick = {
                                        contactsViewModel.clearLastExportSuccess()
                                        navController.popBackStack()
                                    },
                                    onShareVcfClick = { summary ->
                                        val uri = summary.shareUri ?: return@ExportSuccessScreen
                                        val name = summary.shareFileName ?: "WhatsApp_Contacts.vcf"
                                        val launched = VcfShareHelper.launchShareChooser(
                                            context = context,
                                            contentUri = uri,
                                            fileName = name
                                        )
                                        if (!launched) {
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar("No app available to share VCF.")
                                            }
                                        }
                                    }
                                )
                            }

                            composable(ROUTE_EXPORT_HISTORY) {
                                ExportHistoryScreen(
                                    history = contactsState.exportHistory,
                                    onBackClick = { navController.popBackStack() },
                                    onDeleteEntry = contactsViewModel::deleteExportHistoryEntry
                                )
                            }

                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(
                                    state = state,
                                    onBackClick = { navController.popBackStack() },
                                    onBubbleSizeChange = viewModel::setBubbleSize,
                                    onBubbleOpacityChange = viewModel::setBubbleOpacity,
                                    onSnapToEdgeChange = viewModel::setSnapToEdge,
                                    onHapticFeedbackChange = viewModel::setHapticFeedback,
                                    onAutoStartChange = viewModel::setAutoStartOnOpen,
                                    onDetailedNotificationChange = viewModel::setShowDetailedNotification,
                                    onMonitorWhatsAppChange = viewModel::setMonitorWhatsApp,
                                    onMonitorWhatsAppBusinessChange = viewModel::setMonitorWhatsAppBusiness,
                                    onOnlyShowInWhatsAppChange = viewModel::setOnlyShowInWhatsApp,
                                    onThemeModeChange = viewModel::setThemeMode,
                                    onResetPositionClick = viewModel::resetBubblePosition,
                                    onOpenOverlaySettingsClick = viewModel::openPermissionDialog,
                                    onOpenUsageAccessSettingsClick = viewModel::openUsageAccessDialog,
                                    onOpenNotificationSettingsClick = viewModel::onNotificationPermissionAction,
                                    onOpenPrivacyCenterClick = {
                                        contactsViewModel.refreshGeneratedExportFiles()
                                        navController.navigate(ROUTE_PRIVACY) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenPrivacyPolicyClick = {
                                        navController.navigate(ROUTE_PRIVACY_POLICY) {
                                            launchSingleTop = true
                                        }
                                    }
                                )
                            }

                            composable(ROUTE_PRIVACY) {
                                LaunchedEffect(Unit) {
                                    contactsViewModel.refreshGeneratedExportFiles()
                                }
                                val hasContactsPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_CONTACTS
                                ) == PackageManager.PERMISSION_GRANTED &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.WRITE_CONTACTS
                                    ) == PackageManager.PERMISSION_GRANTED

                                PrivacyManagementScreen(
                                    mainState = state,
                                    contactsState = contactsState,
                                    encryptionDetail = AppDatabase.encryptionStatusDetail,
                                    isDatabaseEncrypted = AppDatabase.isDatabaseEncrypted,
                                    appLockStatus = appLockStatus,
                                    biometricAvailability = biometricAvailability,
                                    hasContactsPermission = hasContactsPerm,
                                    onBackClick = { navController.popBackStack() },
                                    onViewContactsClick = {
                                        navController.navigate(ROUTE_CONTACTS) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onDeleteSelectedContacts = contactsViewModel::deleteSelected,
                                    onDeleteAllContacts = contactsViewModel::deleteAllContacts,
                                    onClearImportHistory = contactsViewModel::clearImportHistory,
                                    onClearExportHistory = contactsViewModel::clearExportHistory,
                                    onDeleteAllGroups = {
                                        contactsViewModel.deleteAllGroups()
                                    },
                                    onDeleteExportFile = contactsViewModel::deleteGeneratedExportFile,
                                    onDeleteAllExportFiles = contactsViewModel::deleteAllGeneratedExportFiles,
                                    onSetPin = { newPin ->
                                        val res = pinSecurityManager.setPin(newPin)
                                        if (res.isSuccess) {
                                            appLockStatus = pinSecurityManager.getStatus()
                                            applyWindowSecurityFlag()
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar("App PIN lock enabled.")
                                            }
                                            null
                                        } else {
                                            res.exceptionOrNull()?.message ?: "Could not enable PIN."
                                        }
                                    },
                                    onChangePin = { currentPin, newPin ->
                                        when (val res = pinSecurityManager.changePin(currentPin, newPin)) {
                                            PinVerificationResult.Success -> {
                                                appLockStatus = pinSecurityManager.getStatus()
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar("App PIN updated.")
                                                }
                                                null
                                            }
                                            is PinVerificationResult.Invalid -> "Current PIN is incorrect (${res.remainingBeforeLockout} left)."
                                            is PinVerificationResult.LockedOut -> "Locked out for ${res.remainingSeconds}s."
                                            PinVerificationResult.NotConfigured -> "PIN is not configured."
                                        }
                                    },
                                    onDisableLock = { currentPin ->
                                        when (val res = pinSecurityManager.disableLock(currentPin)) {
                                            PinVerificationResult.Success -> {
                                                appLockStatus = pinSecurityManager.getStatus()
                                                isAppLocked = false
                                                applyWindowSecurityFlag()
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar("App lock disabled.")
                                                }
                                                null
                                            }
                                            is PinVerificationResult.Invalid -> "Current PIN is incorrect (${res.remainingBeforeLockout} left)."
                                            is PinVerificationResult.LockedOut -> "Locked out for ${res.remainingSeconds}s."
                                            PinVerificationResult.NotConfigured -> null
                                        }
                                    },
                                    onToggleBiometric = { enabled ->
                                        pinSecurityManager.setBiometricEnabled(enabled)
                                        appLockStatus = pinSecurityManager.getStatus()
                                    },
                                    onLockNowClick = {
                                        appLockStatus = pinSecurityManager.getStatus()
                                        if (appLockStatus.isLockEnabled) {
                                            lockErrorMessage = null
                                            isAppLocked = true
                                        }
                                    },
                                    onOpenOverlaySettings = viewModel::openPermissionDialog,
                                    onOpenUsageAccessSettings = viewModel::openUsageAccessDialog,
                                    onOpenNotificationSettings = viewModel::onNotificationPermissionAction,
                                    onOpenPrivacyPolicy = {
                                        navController.navigate(ROUTE_PRIVACY_POLICY) {
                                            launchSingleTop = true
                                        }
                                    }
                                )
                            }

                            composable(ROUTE_PRIVACY_POLICY) {
                                PrivacyPolicyScreen(
                                    onBackClick = { navController.popBackStack() }
                                )
                            }
                        }
                    }

                    if (state.showPermissionDialog) {
                        PermissionExplanationDialog(
                            onConfirmOpenSettings = viewModel::confirmOpenOverlaySettings,
                            onDismiss = viewModel::dismissPermissionDialog
                        )
                    }

                    if (state.showUsageAccessDialog) {
                        UsageAccessExplanationDialog(
                            onConfirmOpenSettings = viewModel::confirmOpenUsageAccessSettings,
                            onDismiss = viewModel::dismissUsageAccessDialog
                        )
                    }

                    if (contactsState.showContactsPermissionDialog) {
                        ContactsPermissionExplanationDialog(
                            onConfirmRequest = contactsViewModel::confirmContactsPermissionDialog,
                            onDismiss = contactsViewModel::dismissContactsPermissionDialog
                        )
                    }
                }
            }
        }
    }

    private fun handleProposedGroup(intent: Intent?) {
        intent?.getStringExtra(EXTRA_GROUP_NAME)?.let(contactsViewModel::proposeGroup)
    }

    /** Picks up a chat export sent to this app from WhatsApp's share sheet. */
    private fun handleSharedChat(intent: Intent?) {
        @Suppress("DEPRECATION")
        val uris: List<android.net.Uri> = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE ->
                intent.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> return
        }
        uris.firstOrNull()?.let(contactsViewModel::previewChatExport)
    }

    private fun applyWindowSecurityFlag() {
        if (appLockStatus.isLockEnabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_IS_LOCKED, isAppLocked)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSharedChat(intent)
        handleProposedGroup(intent)
        intent.getStringExtra(EXTRA_OPEN_ROUTE)?.let {
            pendingDeepLinkRoute = it
        }
    }

    override fun onResume() {
        super.onResume()
        appLockStatus = pinSecurityManager.getStatus()
        applyWindowSecurityFlag()
        viewModel.refreshPermissions()
    }

    override fun onStop() {
        super.onStop()
        if (appLockStatus.isLockEnabled && !isChangingConfigurations && !biometricPromptActive) {
            isAppLocked = true
        }
    }

    companion object {
        const val ROUTE_HOME = "home"
        const val ROUTE_GROUPS = "discovered_groups"
        const val ROUTE_CONTACTS = "contact_review"
        const val ROUTE_EXPORT_SUCCESS = "export_success"
        const val ROUTE_EXPORT_HISTORY = "export_history"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_PRIVACY = "privacy_center"
        const val ROUTE_PRIVACY_POLICY = "privacy_policy"
        const val EXTRA_OPEN_ROUTE = "com.example.extra.OPEN_ROUTE"
        const val EXTRA_GROUP_NAME = "com.example.extra.GROUP_NAME"
        private const val STATE_IS_LOCKED = "state_is_locked"
    }
}
