package com.example.data

enum class BubbleSize(val sizeDp: Int) {
    COMPACT(52),
    STANDARD(60),
    LARGE(68);

    companion object {
        fun fromName(name: String?): BubbleSize =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}

enum class ThemeMode {
    LIGHT,
    SYSTEM,
    DARK;

    companion object {
        fun fromName(name: String?): ThemeMode =
            entries.firstOrNull { it.name == name } ?: LIGHT
    }
}

/**
 * All user preferences stored strictly on-device via Android DataStore.
 */
data class AssistantSettings(
    val bubbleSize: BubbleSize = BubbleSize.STANDARD,
    val bubbleOpacity: Float = 0.96f,
    val snapToEdge: Boolean = true,
    val hapticFeedback: Boolean = true,
    val autoStartOnOpen: Boolean = false,
    val showDetailedNotification: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val bubblePosX: Int = UNSET_POSITION,
    val bubblePosY: Int = UNSET_POSITION,
    // Stage 2: configurable WhatsApp target detection
    val monitorWhatsApp: Boolean = true,
    val monitorWhatsAppBusiness: Boolean = true,
    val onlyShowInWhatsApp: Boolean = true
) {
    val enabledTargetPackages: Set<String>
        get() = buildSet {
            if (monitorWhatsApp) add(WhatsAppTarget.PACKAGE_WHATSAPP)
            if (monitorWhatsAppBusiness) add(WhatsAppTarget.PACKAGE_WHATSAPP_BUSINESS)
        }

    companion object {
        const val UNSET_POSITION = -1
        const val MIN_OPACITY = 0.60f
        const val MAX_OPACITY = 1.00f
    }
}
