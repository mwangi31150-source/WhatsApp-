package com.example.monitor

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.example.data.AssistantStatus
import com.example.permission.PermissionHelper

/**
 * Pure policy engine deciding whether the floating assistant bubble should be visible
 * for a given foreground package, service state, and user settings.
 * Extracted for deterministic local unit testing.
 */
object OverlayVisibilityPolicy {

    fun isTargetWhatsAppActive(
        foregroundPackage: String?,
        enabledTargetPackages: Set<String>
    ): Boolean {
        if (foregroundPackage.isNullOrBlank() || enabledTargetPackages.isEmpty()) {
            return false
        }
        return foregroundPackage in enabledTargetPackages
    }

    fun shouldShowBubble(
        assistantStatus: AssistantStatus,
        onlyShowInWhatsApp: Boolean,
        hasUsageAccess: Boolean,
        foregroundPackage: String?,
        enabledTargetPackages: Set<String>
    ): Boolean {
        if (assistantStatus != AssistantStatus.RUNNING && assistantStatus != AssistantStatus.PAUSED) {
            return false
        }
        // If user disables WhatsApp-only mode OR Usage Access isn't granted, stay manually visible
        if (!onlyShowInWhatsApp || !hasUsageAccess) {
            return true
        }
        return isTargetWhatsAppActive(foregroundPackage, enabledTargetPackages)
    }
}

/**
 * Officially supported Android foreground-app detector using UsageStatsManager.
 * Does NOT use AccessibilityService or private WhatsApp APIs.
 */
class ForegroundAppMonitor(private val context: Context) {

    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private var lastKnownForegroundPackage: String? = null
    private var lastQueryTimestampMs: Long = 0L

    fun isScreenInteractive(): Boolean {
        return powerManager?.isInteractive ?: true
    }

    /**
     * Queries recent UsageEvents to determine the latest resumed foreground package.
     * Returns null when Usage Access is missing or unavailable.
     */
    fun getCurrentForegroundPackage(nowMillis: Long = System.currentTimeMillis()): String? {
        val manager = usageStatsManager ?: return null
        if (!PermissionHelper.hasUsageStatsPermission(context)) {
            lastKnownForegroundPackage = null
            return null
        }

        val lookbackStart = if (lastQueryTimestampMs > 0L && nowMillis > lastQueryTimestampMs) {
            // Small overlap prevents missing boundary events
            (lastQueryTimestampMs - EVENT_OVERLAP_MS).coerceAtLeast(nowMillis - MAX_LOOKBACK_MS)
        } else {
            nowMillis - INITIAL_LOOKBACK_MS
        }

        val events = runCatching {
            manager.queryEvents(lookbackStart, nowMillis)
        }.getOrNull() ?: return lastKnownForegroundPackage

        val event = UsageEvents.Event()
        var latestResumedPackage: String? = null
        var latestResumedTime = -1L

        val resumedEventType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_FOREGROUND
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == resumedEventType && !event.packageName.isNullOrBlank()) {
                if (event.timeStamp >= latestResumedTime) {
                    latestResumedTime = event.timeStamp
                    latestResumedPackage = event.packageName
                }
            }
        }

        lastQueryTimestampMs = nowMillis
        if (latestResumedPackage != null) {
            lastKnownForegroundPackage = latestResumedPackage
        } else if (lastKnownForegroundPackage == null) {
            // Fallback cold-start query over recent interval stats
            lastKnownForegroundPackage = queryMostRecentFromStats(manager, nowMillis)
        }
        return lastKnownForegroundPackage
    }

    fun reset() {
        lastKnownForegroundPackage = null
        lastQueryTimestampMs = 0L
    }

    private fun queryMostRecentFromStats(manager: UsageStatsManager, nowMillis: Long): String? {
        val stats = runCatching {
            manager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                nowMillis - FALLBACK_STATS_WINDOW_MS,
                nowMillis
            )
        }.getOrNull() ?: return null

        return stats
            .filter { !it.packageName.isNullOrBlank() && it.lastTimeUsed > 0L }
            .maxByOrNull { it.lastTimeUsed }
            ?.packageName
    }

    companion object {
        const val POLL_INTERVAL_MS = 1_500L
        private const val EVENT_OVERLAP_MS = 500L
        private const val INITIAL_LOOKBACK_MS = 20_000L
        private const val MAX_LOOKBACK_MS = 60_000L
        private const val FALLBACK_STATS_WINDOW_MS = 5 * 60_000L
    }
}
