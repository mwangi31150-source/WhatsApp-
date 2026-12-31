package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AssistantStatus {
    STOPPED,
    STARTING,
    RUNNING,
    PAUSED,
    ERROR
}

data class AssistantRuntimeState(
    val status: AssistantStatus = AssistantStatus.STOPPED,
    val isMenuExpanded: Boolean = false,
    val isBubbleVisible: Boolean = false,
    val activeForegroundPackage: String? = null,
    val isTargetWhatsAppActive: Boolean = false,
    val startedAtMillis: Long? = null,
    val pausedAtMillis: Long? = null,
    val errorMessage: String? = null
)

/**
 * In-process state holder syncing OverlayService, foreground detection, and Compose UI immediately.
 */
object AssistantStateHolder {
    private val _state = MutableStateFlow(AssistantRuntimeState())
    val state: StateFlow<AssistantRuntimeState> = _state.asStateFlow()

    fun setStarting() {
        _state.value = AssistantRuntimeState(
            status = AssistantStatus.STARTING,
            isMenuExpanded = false,
            isBubbleVisible = false,
            activeForegroundPackage = null,
            isTargetWhatsAppActive = false,
            startedAtMillis = null,
            pausedAtMillis = null,
            errorMessage = null
        )
    }

    fun setRunning(isBubbleVisible: Boolean = _state.value.isBubbleVisible) {
        val current = _state.value
        _state.value = current.copy(
            status = AssistantStatus.RUNNING,
            startedAtMillis = current.startedAtMillis ?: System.currentTimeMillis(),
            pausedAtMillis = null,
            isBubbleVisible = isBubbleVisible,
            errorMessage = null
        )
    }

    fun setPaused() {
        val current = _state.value
        if (current.status != AssistantStatus.RUNNING && current.status != AssistantStatus.PAUSED) {
            return
        }
        _state.value = current.copy(
            status = AssistantStatus.PAUSED,
            pausedAtMillis = current.pausedAtMillis ?: System.currentTimeMillis(),
            errorMessage = null
        )
    }

    fun setStopped() {
        _state.value = AssistantRuntimeState(
            status = AssistantStatus.STOPPED,
            isMenuExpanded = false,
            isBubbleVisible = false,
            activeForegroundPackage = null,
            isTargetWhatsAppActive = false,
            startedAtMillis = null,
            pausedAtMillis = null,
            errorMessage = null
        )
    }

    fun setError(message: String) {
        _state.value = AssistantRuntimeState(
            status = AssistantStatus.ERROR,
            isMenuExpanded = false,
            isBubbleVisible = false,
            activeForegroundPackage = null,
            isTargetWhatsAppActive = false,
            startedAtMillis = null,
            pausedAtMillis = null,
            errorMessage = message
        )
    }

    fun setMenuExpanded(expanded: Boolean) {
        _state.value = _state.value.copy(isMenuExpanded = expanded)
    }

    fun updateForegroundDetection(
        foregroundPackage: String?,
        isTargetActive: Boolean,
        isBubbleVisible: Boolean
    ) {
        _state.value = _state.value.copy(
            activeForegroundPackage = foregroundPackage,
            isTargetWhatsAppActive = isTargetActive,
            isBubbleVisible = isBubbleVisible
        )
    }
}
