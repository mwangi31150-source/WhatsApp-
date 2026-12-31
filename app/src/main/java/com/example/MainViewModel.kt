package com.example

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.AssistantRuntimeState
import com.example.data.AssistantSettings
import com.example.data.AssistantStateHolder
import com.example.data.AssistantStatus
import com.example.data.BubbleSize
import com.example.data.GroupEntity
import com.example.data.GroupRepository
import com.example.data.SettingsRepository
import com.example.data.ThemeMode
import com.example.data.WhatsAppTarget
import com.example.overlay.OverlayService
import com.example.permission.PermissionHelper
import com.example.permission.PermissionStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val settings: AssistantSettings = AssistantSettings(),
    val runtime: AssistantRuntimeState = AssistantRuntimeState(),
    val permissions: PermissionStatus = PermissionStatus(),
    val pendingGroups: List<GroupEntity> = emptyList(),
    val processedGroups: List<GroupEntity> = emptyList(),
    val showPermissionDialog: Boolean = false,
    val showUsageAccessDialog: Boolean = false
)

sealed interface UiEvent {
    data class ShowMessage(val resId: Int, val formatArg: String? = null) : UiEvent
    data object RequestNotificationPermission : UiEvent
    data object OpenOverlaySettings : UiEvent
    data object OpenUsageAccessSettings : UiEvent
    data object OpenNotificationSettings : UiEvent
}

private data class DialogVisibilityState(
    val showOverlayDialog: Boolean = false,
    val showUsageDialog: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    private val groupRepository = GroupRepository(AppDatabase.getInstance(application).groupDao())

    private val permissionsFlow = MutableStateFlow(PermissionHelper.checkPermissions(application))
    private val dialogStateFlow = MutableStateFlow(DialogVisibilityState())
    private var hasAttemptedAutoStart = false

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 10)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<MainUiState> = combine(
        combine(
            settingsRepository.settingsFlow,
            AssistantStateHolder.state,
            permissionsFlow
        ) { settings, runtime, permissions ->
            Triple(settings, runtime, permissions)
        },
        combine(
            groupRepository.pendingGroups,
            groupRepository.processedGroups,
            dialogStateFlow
        ) { pending, processed, dialogs ->
            Triple(pending, processed, dialogs)
        }
    ) { (settings, runtime, permissions), (pending, processed, dialogs) ->
        MainUiState(
            settings = settings,
            runtime = runtime,
            permissions = permissions,
            pendingGroups = pending,
            processedGroups = processed,
            showPermissionDialog = dialogs.showOverlayDialog,
            showUsageAccessDialog = dialogs.showUsageDialog
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(
            permissions = PermissionHelper.checkPermissions(application)
        )
    )

    init {
        viewModelScope.launch {
            val initialSettings = settingsRepository.settingsFlow.first()
            val perms = PermissionHelper.checkPermissions(getApplication())
            permissionsFlow.value = perms
            if (!hasAttemptedAutoStart &&
                initialSettings.autoStartOnOpen &&
                perms.hasOverlayPermission &&
                AssistantStateHolder.state.value.status == AssistantStatus.STOPPED
            ) {
                hasAttemptedAutoStart = true
                startAssistantInternal()
            }
        }
    }

    fun refreshPermissions() {
        val app = getApplication<Application>()
        val perms = PermissionHelper.checkPermissions(app)
        permissionsFlow.value = perms
        val dialogs = dialogStateFlow.value
        if (perms.hasOverlayPermission && dialogs.showOverlayDialog) {
            dialogStateFlow.value = dialogs.copy(showOverlayDialog = false)
        }
        if (perms.hasUsageStatsPermission && dialogs.showUsageDialog) {
            dialogStateFlow.value = dialogs.copy(showUsageDialog = false)
        }
        val currentStatus = AssistantStateHolder.state.value.status
        if (!perms.hasOverlayPermission &&
            (currentStatus == AssistantStatus.RUNNING || currentStatus == AssistantStatus.PAUSED || currentStatus == AssistantStatus.STARTING)
        ) {
            OverlayService.stop(app)
            AssistantStateHolder.setError(app.getString(R.string.msg_overlay_revoked))
        }
    }

    fun onStartClicked() {
        refreshPermissions()
        val perms = permissionsFlow.value
        if (!perms.hasOverlayPermission) {
            dialogStateFlow.value = dialogStateFlow.value.copy(showOverlayDialog = true)
            return
        }
        if (AssistantStateHolder.state.value.status == AssistantStatus.PAUSED) {
            onResumeClicked()
            return
        }
        startAssistantInternal()
    }

    private fun startAssistantInternal() {
        val app = getApplication<Application>()
        val started = OverlayService.start(app)
        if (started) {
            _events.tryEmit(UiEvent.ShowMessage(R.string.msg_assistant_started))
        } else {
            AssistantStateHolder.setError(app.getString(R.string.msg_start_failed))
            _events.tryEmit(UiEvent.ShowMessage(R.string.msg_start_failed))
        }
    }

    fun onPauseClicked() {
        OverlayService.pause(getApplication())
        _events.tryEmit(UiEvent.ShowMessage(R.string.msg_assistant_paused))
    }

    fun onResumeClicked() {
        OverlayService.resume(getApplication())
        _events.tryEmit(UiEvent.ShowMessage(R.string.msg_assistant_resumed))
    }

    fun onStopClicked() {
        OverlayService.stop(getApplication())
        _events.tryEmit(UiEvent.ShowMessage(R.string.msg_assistant_stopped))
    }

    // Dialog controls
    fun openPermissionDialog() {
        dialogStateFlow.value = dialogStateFlow.value.copy(showOverlayDialog = true)
    }

    fun dismissPermissionDialog() {
        dialogStateFlow.value = dialogStateFlow.value.copy(showOverlayDialog = false)
    }

    fun confirmOpenOverlaySettings() {
        dialogStateFlow.value = dialogStateFlow.value.copy(showOverlayDialog = false)
        _events.tryEmit(UiEvent.OpenOverlaySettings)
    }

    fun openUsageAccessDialog() {
        dialogStateFlow.value = dialogStateFlow.value.copy(showUsageDialog = true)
    }

    fun dismissUsageAccessDialog() {
        dialogStateFlow.value = dialogStateFlow.value.copy(showUsageDialog = false)
    }

    fun confirmOpenUsageAccessSettings() {
        dialogStateFlow.value = dialogStateFlow.value.copy(showUsageDialog = false)
        _events.tryEmit(UiEvent.OpenUsageAccessSettings)
    }

    fun onNotificationPermissionAction() {
        val perms = PermissionHelper.checkPermissions(getApplication())
        permissionsFlow.value = perms
        if (!perms.hasNotificationPermission) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                _events.tryEmit(UiEvent.RequestNotificationPermission)
            } else {
                _events.tryEmit(UiEvent.OpenNotificationSettings)
            }
        } else {
            _events.tryEmit(UiEvent.OpenNotificationSettings)
        }
    }

    // User-directed WhatsApp navigation
    fun openWhatsAppTarget(target: WhatsAppTarget) {
        val app = getApplication<Application>()
        val opened = PermissionHelper.launchWhatsAppApp(app, target.packageName)
        if (!opened) {
            _events.tryEmit(
                UiEvent.ShowMessage(R.string.msg_whatsapp_not_installed, target.displayName)
            )
        }
    }

    // Group persistence actions
    fun addGroup(
        name: String,
        target: WhatsAppTarget,
        notes: String,
        confirmedByUser: Boolean,
        openAppAfterSave: Boolean
    ) {
        viewModelScope.launch {
            groupRepository.addGroup(
                name = name,
                target = target,
                notes = notes,
                confirmedByUser = confirmedByUser
            )
            _events.tryEmit(UiEvent.ShowMessage(R.string.msg_group_added))
            if (openAppAfterSave) {
                openWhatsAppTarget(target)
            }
        }
    }

    fun toggleGroupSelection(group: GroupEntity) {
        viewModelScope.launch { groupRepository.toggleSelection(group) }
    }

    fun selectAllGroups() {
        viewModelScope.launch { groupRepository.selectAllPending() }
    }

    fun deselectAllGroups() {
        viewModelScope.launch { groupRepository.deselectAllPending() }
    }

    fun markSelectedGroupsProcessed() {
        viewModelScope.launch {
            val count = groupRepository.markSelectedAsProcessed()
            if (count > 0) {
                _events.tryEmit(UiEvent.ShowMessage(R.string.msg_groups_processed, count.toString()))
            }
        }
    }

    fun restoreProcessedGroup(group: GroupEntity) {
        viewModelScope.launch {
            groupRepository.restoreProcessedGroup(group)
            _events.tryEmit(UiEvent.ShowMessage(R.string.msg_group_restored))
        }
    }

    fun toggleGroupConfirmed(group: GroupEntity) {
        viewModelScope.launch { groupRepository.toggleUserConfirmed(group) }
    }

    fun deleteGroup(group: GroupEntity) {
        viewModelScope.launch {
            groupRepository.deleteGroup(group)
            _events.tryEmit(UiEvent.ShowMessage(R.string.msg_group_deleted))
        }
    }

    fun deleteAllGroups() {
        viewModelScope.launch {
            groupRepository.deleteAllGroups()
        }
    }

    // Settings actions
    fun setBubbleSize(size: BubbleSize) {
        viewModelScope.launch { settingsRepository.setBubbleSize(size) }
    }

    fun setBubbleOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepository.setBubbleOpacity(opacity) }
    }

    fun setSnapToEdge(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSnapToEdge(enabled) }
    }

    fun setHapticFeedback(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setHapticFeedback(enabled) }
    }

    fun setAutoStartOnOpen(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoStartOnOpen(enabled) }
    }

    fun setShowDetailedNotification(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowDetailedNotification(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setMonitorWhatsApp(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setMonitorWhatsApp(enabled) }
    }

    fun setMonitorWhatsAppBusiness(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setMonitorWhatsAppBusiness(enabled) }
    }

    fun setOnlyShowInWhatsApp(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setOnlyShowInWhatsApp(enabled) }
    }

    fun resetBubblePosition() {
        viewModelScope.launch {
            settingsRepository.resetBubblePosition()
            OverlayService.resetPosition(getApplication())
            _events.tryEmit(UiEvent.ShowMessage(R.string.settings_reset_position_done))
        }
    }
}
