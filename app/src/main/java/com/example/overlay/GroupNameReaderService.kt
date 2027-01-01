package com.example.overlay

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Reads one thing only: the title of the chat currently open in WhatsApp, and only when the user
 * taps "Add this group". It ignores events and never reads messages or member lists.
 */
class GroupNameReaderService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /** Null when no WhatsApp chat is on screen. */
    fun readOpenChatName(): String? {
        for (window in windows) {
            val root = window.root ?: continue
            val pkg = root.packageName?.toString() ?: continue
            if (pkg !in WHATSAPP_PACKAGES) continue
            val title = root.findAccessibilityNodeInfosByViewId("$pkg:id/conversation_contact_name")
                .firstOrNull()?.text?.toString()?.trim()
            if (!title.isNullOrEmpty()) return title
        }
        return null
    }

    companion object {
        private val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

        /** Set while the user has the service switched on in Android settings. */
        var instance: GroupNameReaderService? = null
            private set
    }
}
