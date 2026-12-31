package com.example

import com.example.data.AssistantStatus
import com.example.data.WhatsAppTarget
import com.example.monitor.OverlayVisibilityPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests overlay visibility across app switching between WhatsApp, WhatsApp Business,
 * and other apps, as well as Start / Pause / Stop states and target filtering.
 */
class ForegroundDetectionTest {

    private val bothTargets = setOf(
        WhatsAppTarget.PACKAGE_WHATSAPP,
        WhatsAppTarget.PACKAGE_WHATSAPP_BUSINESS
    )

    @Test
    fun `bubble visible when WhatsApp is foreground and assistant running`() {
        val visible = OverlayVisibilityPolicy.shouldShowBubble(
            assistantStatus = AssistantStatus.RUNNING,
            onlyShowInWhatsApp = true,
            hasUsageAccess = true,
            foregroundPackage = WhatsAppTarget.PACKAGE_WHATSAPP,
            enabledTargetPackages = bothTargets
        )
        assertTrue(visible)
    }

    @Test
    fun `bubble visible when WhatsApp Business is foreground and enabled`() {
        val visible = OverlayVisibilityPolicy.shouldShowBubble(
            assistantStatus = AssistantStatus.RUNNING,
            onlyShowInWhatsApp = true,
            hasUsageAccess = true,
            foregroundPackage = WhatsAppTarget.PACKAGE_WHATSAPP_BUSINESS,
            enabledTargetPackages = setOf(WhatsAppTarget.PACKAGE_WHATSAPP_BUSINESS)
        )
        assertTrue(visible)
    }

    @Test
    fun `bubble hidden when switching to another app or launcher`() {
        val otherApps = listOf(
            "com.android.launcher3",
            "com.android.chrome",
            "com.google.android.gm",
            null
        )
        otherApps.forEach { pkg ->
            val visible = OverlayVisibilityPolicy.shouldShowBubble(
                assistantStatus = AssistantStatus.RUNNING,
                onlyShowInWhatsApp = true,
                hasUsageAccess = true,
                foregroundPackage = pkg,
                enabledTargetPackages = bothTargets
            )
            assertFalse("Expected bubble hidden for $pkg", visible)
        }
    }

    @Test
    fun `bubble hidden for WhatsApp Business when only standard WhatsApp target is selected`() {
        val visible = OverlayVisibilityPolicy.shouldShowBubble(
            assistantStatus = AssistantStatus.RUNNING,
            onlyShowInWhatsApp = true,
            hasUsageAccess = true,
            foregroundPackage = WhatsAppTarget.PACKAGE_WHATSAPP_BUSINESS,
            enabledTargetPackages = setOf(WhatsAppTarget.PACKAGE_WHATSAPP)
        )
        assertFalse(visible)
    }

    @Test
    fun `bubble hidden when both targets are disabled`() {
        val visible = OverlayVisibilityPolicy.shouldShowBubble(
            assistantStatus = AssistantStatus.RUNNING,
            onlyShowInWhatsApp = true,
            hasUsageAccess = true,
            foregroundPackage = WhatsAppTarget.PACKAGE_WHATSAPP,
            enabledTargetPackages = emptySet()
        )
        assertFalse(visible)
    }

    @Test
    fun `bubble stays visible while paused on WhatsApp so user can resume or stop`() {
        val visibleOnWa = OverlayVisibilityPolicy.shouldShowBubble(
            assistantStatus = AssistantStatus.PAUSED,
            onlyShowInWhatsApp = true,
            hasUsageAccess = true,
            foregroundPackage = WhatsAppTarget.PACKAGE_WHATSAPP,
            enabledTargetPackages = bothTargets
        )
        val hiddenElsewhere = OverlayVisibilityPolicy.shouldShowBubble(
            assistantStatus = AssistantStatus.PAUSED,
            onlyShowInWhatsApp = true,
            hasUsageAccess = true,
            foregroundPackage = "com.android.settings",
            enabledTargetPackages = bothTargets
        )
        assertTrue(visibleOnWa)
        assertFalse(hiddenElsewhere)
    }

    @Test
    fun `bubble hidden when assistant is stopped or starting or errored`() {
        val inactiveStates = listOf(
            AssistantStatus.STOPPED,
            AssistantStatus.STARTING,
            AssistantStatus.ERROR
        )
        inactiveStates.forEach { state ->
            val visible = OverlayVisibilityPolicy.shouldShowBubble(
                assistantStatus = state,
                onlyShowInWhatsApp = false,
                hasUsageAccess = true,
                foregroundPackage = WhatsAppTarget.PACKAGE_WHATSAPP,
                enabledTargetPackages = bothTargets
            )
            assertFalse("Expected bubble hidden for state $state", visible)
        }
    }

    @Test
    fun `manual mode keeps bubble visible when usage access is missing or whatsapp-only is off`() {
        assertTrue(
            OverlayVisibilityPolicy.shouldShowBubble(
                assistantStatus = AssistantStatus.RUNNING,
                onlyShowInWhatsApp = false,
                hasUsageAccess = true,
                foregroundPackage = "com.android.chrome",
                enabledTargetPackages = bothTargets
            )
        )
        assertTrue(
            OverlayVisibilityPolicy.shouldShowBubble(
                assistantStatus = AssistantStatus.RUNNING,
                onlyShowInWhatsApp = true,
                hasUsageAccess = false,
                foregroundPackage = null,
                enabledTargetPackages = bothTargets
            )
        )
    }
}
