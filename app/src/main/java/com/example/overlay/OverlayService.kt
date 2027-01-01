package com.example.overlay

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AssistantSettings
import com.example.data.AssistantStateHolder
import com.example.data.AssistantStatus
import com.example.data.SettingsRepository
import com.example.data.WhatsAppTarget
import com.example.monitor.ForegroundAppMonitor
import com.example.monitor.OverlayVisibilityPolicy
import com.example.permission.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground Service managing the draggable floating assistant bubble, its menu,
 * Start/Pause/Stop lifecycle, and supported UsageStatsManager foreground WhatsApp detection.
 */
class OverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var foregroundAppMonitor: ForegroundAppMonitor

    private var bubbleView: FloatingBubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var menuView: FloatingMenuView? = null
    private var edgeSnapAnimator: ValueAnimator? = null
    private var monitorJob: Job? = null
    private var settingsJob: Job? = null

    private var currentSettings = AssistantSettings()
    private var startedAtMillis = System.currentTimeMillis()
    private var isPaused = false
    private var isBubbleAdded = false
    private var isBubbleCurrentlyVisible = false
    private var latestForegroundPackage: String? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        settingsRepository = SettingsRepository(applicationContext)
        foregroundAppMonitor = ForegroundAppMonitor(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAssistantAndSelf()
                return START_NOT_STICKY
            }

            ACTION_PAUSE -> {
                if (isBubbleAdded || monitorJob?.isActive == true) {
                    setPausedInternal(true)
                }
                return START_NOT_STICKY
            }

            ACTION_RESUME -> {
                if (isBubbleAdded || monitorJob?.isActive == true) {
                    setPausedInternal(false)
                }
                return START_NOT_STICKY
            }

            ACTION_RESET_POSITION -> {
                serviceScope.launch {
                    settingsRepository.resetBubblePosition()
                    resetBubbleToDefaultSpot()
                }
                return START_NOT_STICKY
            }

            ACTION_START, null -> {
                if (intent == null) {
                    // Never silently restart after process death / low-memory kill without explicit user action
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!PermissionHelper.canDrawOverlays(this)) {
                    AssistantStateHolder.setError(getString(R.string.msg_overlay_denied))
                    stopSelf()
                    return START_NOT_STICKY
                }

                startInForeground()

                if (!isBubbleAdded) {
                    AssistantStateHolder.setStarting()
                    startedAtMillis = System.currentTimeMillis()
                    isPaused = false
                    serviceScope.launch {
                        currentSettings = settingsRepository.settingsFlow.first()
                        val created = attachBubbleOverlay(currentSettings, initiallyVisible = false)
                        if (created) {
                            AssistantStateHolder.setRunning(isBubbleVisible = false)
                            evaluateAndApplyVisibility()
                            observeSettingsLive()
                            startForegroundMonitoring()
                        } else {
                            AssistantStateHolder.setError(getString(R.string.msg_start_failed))
                            stopAssistantAndSelf()
                        }
                    }
                } else if (isPaused) {
                    setPausedInternal(false)
                }
                return START_NOT_STICKY
            }

            else -> return START_NOT_STICKY
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        clampBubbleWithinBounds(snapIfEnabled = currentSettings.snapToEdge)
        if (menuView != null) {
            hideFloatingMenu()
            showFloatingMenu()
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL) {
            // Release expanded menu & cancel running snap animators under 4GB RAM pressure
            edgeSnapAnimator?.cancel()
            if (menuView != null) {
                hideFloatingMenu()
            }
        }
    }

    override fun onDestroy() {
        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = null
        monitorJob?.cancel()
        settingsJob?.cancel()
        removeAllOverlays()
        foregroundAppMonitor.reset()
        serviceScope.cancel()
        if (AssistantStateHolder.state.value.status != AssistantStatus.ERROR) {
            AssistantStateHolder.setStopped()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun setPausedInternal(paused: Boolean) {
        isPaused = paused
        bubbleView?.setAssistantPaused(paused)
        menuView?.updatePausedState(paused)
        if (paused) {
            AssistantStateHolder.setPaused()
        } else {
            AssistantStateHolder.setRunning(isBubbleVisible = isBubbleCurrentlyVisible)
        }
        updateNotification()
    }

    private fun observeSettingsLive() {
        settingsJob?.cancel()
        settingsJob = serviceScope.launch {
            settingsRepository.settingsFlow.collect { updated ->
                currentSettings = updated
                bubbleView?.applyAppearance(
                    sizeDp = updated.bubbleSize.sizeDp,
                    opacity = updated.bubbleOpacity,
                    haptics = updated.hapticFeedback
                )
                clampBubbleWithinBounds(snapIfEnabled = false)
                evaluateAndApplyVisibility()
            }
        }
    }

    private fun startForegroundMonitoring() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                // Stop safely if user revoked "Display over other apps" while service was active
                if (!PermissionHelper.canDrawOverlays(this@OverlayService)) {
                    AssistantStateHolder.setError(getString(R.string.msg_overlay_revoked))
                    stopAssistantAndSelf()
                    break
                }

                val isInteractive = foregroundAppMonitor.isScreenInteractive()
                val shouldPollUsage = isInteractive &&
                    currentSettings.onlyShowInWhatsApp &&
                    PermissionHelper.hasUsageStatsPermission(this@OverlayService)

                if (isInteractive) {
                    if (shouldPollUsage) {
                        // Execute synchronous UsageStatsManager Binder IPC strictly off the main thread
                        latestForegroundPackage = withContext(Dispatchers.IO) {
                            foregroundAppMonitor.getCurrentForegroundPackage()
                        }
                    }
                    evaluateAndApplyVisibility()
                } else {
                    // Hide menu safely and back off polling while screen is off to save battery
                    if (menuView != null) {
                        hideFloatingMenu()
                    }
                }

                val nextDelayMs = when {
                    !isInteractive -> IDLE_POLL_INTERVAL_MS
                    !shouldPollUsage -> IDLE_POLL_INTERVAL_MS
                    else -> ForegroundAppMonitor.POLL_INTERVAL_MS
                }
                delay(nextDelayMs)
            }
        }
    }

    private fun evaluateAndApplyVisibility() {
        val status = if (isPaused) AssistantStatus.PAUSED else AssistantStatus.RUNNING
        val hasUsageAccess = PermissionHelper.hasUsageStatsPermission(this)
        val isTargetActive = OverlayVisibilityPolicy.isTargetWhatsAppActive(
            foregroundPackage = latestForegroundPackage,
            enabledTargetPackages = currentSettings.enabledTargetPackages
        )
        val shouldShow = OverlayVisibilityPolicy.shouldShowBubble(
            assistantStatus = status,
            onlyShowInWhatsApp = currentSettings.onlyShowInWhatsApp,
            hasUsageAccess = hasUsageAccess,
            foregroundPackage = latestForegroundPackage,
            enabledTargetPackages = currentSettings.enabledTargetPackages
        )

        val changed = shouldShow != isBubbleCurrentlyVisible
        isBubbleCurrentlyVisible = shouldShow

        bubbleView?.visibility = if (shouldShow) View.VISIBLE else View.GONE
        if (!shouldShow && menuView != null) {
            hideFloatingMenu()
        }

        AssistantStateHolder.updateForegroundDetection(
            foregroundPackage = latestForegroundPackage,
            isTargetActive = isTargetActive,
            isBubbleVisible = shouldShow
        )

        if (changed) {
            updateNotification()
        }
    }

    private fun attachBubbleOverlay(settings: AssistantSettings, initiallyVisible: Boolean): Boolean {
        if (isBubbleAdded) return true

        val (screenWidth, screenHeight) = getScreenDimensions()
        val bubbleTotalPx = dp(settings.bubbleSize.sizeDp + BUBBLE_TOUCH_PADDING_DP)
        val marginPx = dp(EDGE_MARGIN_DP)

        val defaultX = screenWidth - bubbleTotalPx - marginPx
        val defaultY = (screenHeight * 0.28f).toInt()

        val initialX = if (settings.bubblePosX != AssistantSettings.UNSET_POSITION) {
            settings.bubblePosX.coerceIn(0, (screenWidth - bubbleTotalPx).coerceAtLeast(0))
        } else {
            defaultX
        }
        val initialY = if (settings.bubblePosY != AssistantSettings.UNSET_POSITION) {
            settings.bubblePosY.coerceIn(
                dp(TOP_SAFE_DP),
                (screenHeight - bubbleTotalPx - dp(BOTTOM_SAFE_DP)).coerceAtLeast(dp(TOP_SAFE_DP))
            )
        } else {
            defaultY
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        val view = FloatingBubbleView(
            context = this,
            onTap = { toggleFloatingMenu() },
            onDragMove = { dx, dy -> moveBubbleBy(dx, dy) },
            onDragEnd = { onBubbleDragFinished() }
        ).apply {
            applyAppearance(
                sizeDp = settings.bubbleSize.sizeDp,
                opacity = settings.bubbleOpacity,
                haptics = settings.hapticFeedback
            )
            setAssistantPaused(isPaused)
            visibility = if (initiallyVisible) View.VISIBLE else View.GONE
        }

        return runCatching {
            windowManager.addView(view, params)
            bubbleView = view
            bubbleParams = params
            isBubbleAdded = true
            isBubbleCurrentlyVisible = initiallyVisible
            true
        }.getOrDefault(false)
    }

    private fun moveBubbleBy(dx: Int, dy: Int) {
        val params = bubbleParams ?: return
        val view = bubbleView ?: return
        edgeSnapAnimator?.cancel()

        val (screenWidth, screenHeight) = getScreenDimensions()
        val widthPx = view.width.takeIf { it > 0 } ?: dp(currentSettings.bubbleSize.sizeDp + BUBBLE_TOUCH_PADDING_DP)
        val heightPx = view.height.takeIf { it > 0 } ?: dp(currentSettings.bubbleSize.sizeDp + BUBBLE_TOUCH_PADDING_DP)

        val minY = dp(TOP_SAFE_DP)
        val maxY = (screenHeight - heightPx - dp(BOTTOM_SAFE_DP)).coerceAtLeast(minY)
        val maxX = (screenWidth - widthPx).coerceAtLeast(0)

        params.x = (params.x + dx).coerceIn(0, maxX)
        params.y = (params.y + dy).coerceIn(minY, maxY)

        runCatching {
            windowManager.updateViewLayout(view, params)
        }
    }

    private fun onBubbleDragFinished() {
        val params = bubbleParams ?: return
        val view = bubbleView ?: return

        if (currentSettings.snapToEdge) {
            val (screenWidth, _) = getScreenDimensions()
            val widthPx = view.width.takeIf { it > 0 } ?: dp(currentSettings.bubbleSize.sizeDp + BUBBLE_TOUCH_PADDING_DP)
            val marginPx = dp(EDGE_MARGIN_DP)
            val center = params.x + widthPx / 2
            val targetX = if (center < screenWidth / 2) {
                marginPx
            } else {
                (screenWidth - widthPx - marginPx).coerceAtLeast(0)
            }
            animateBubbleXTo(targetX) {
                persistBubblePosition(targetX, params.y)
            }
        } else {
            persistBubblePosition(params.x, params.y)
        }
    }

    private fun animateBubbleXTo(targetX: Int, onComplete: () -> Unit) {
        val params = bubbleParams ?: return
        edgeSnapAnimator?.cancel()

        val startX = params.x
        if (startX == targetX) {
            onComplete()
            return
        }

        edgeSnapAnimator = ValueAnimator.ofInt(startX, targetX).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val v = bubbleView ?: return@addUpdateListener
                val p = bubbleParams ?: return@addUpdateListener
                p.x = anim.animatedValue as Int
                runCatching { windowManager.updateViewLayout(v, p) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    onComplete()
                }
            })
            start()
        }
    }

    private fun clampBubbleWithinBounds(snapIfEnabled: Boolean) {
        val params = bubbleParams ?: return
        val view = bubbleView ?: return
        val (screenWidth, screenHeight) = getScreenDimensions()
        val widthPx = view.width.takeIf { it > 0 } ?: dp(currentSettings.bubbleSize.sizeDp + BUBBLE_TOUCH_PADDING_DP)
        val heightPx = view.height.takeIf { it > 0 } ?: dp(currentSettings.bubbleSize.sizeDp + BUBBLE_TOUCH_PADDING_DP)
        val marginPx = dp(EDGE_MARGIN_DP)

        val minY = dp(TOP_SAFE_DP)
        val maxY = (screenHeight - heightPx - dp(BOTTOM_SAFE_DP)).coerceAtLeast(minY)
        val maxX = (screenWidth - widthPx - marginPx).coerceAtLeast(0)

        params.y = params.y.coerceIn(minY, maxY)
        params.x = if (snapIfEnabled) {
            val center = params.x + widthPx / 2
            if (center < screenWidth / 2) marginPx else maxX
        } else {
            params.x.coerceIn(0, (screenWidth - widthPx).coerceAtLeast(0))
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun resetBubbleToDefaultSpot() {
        val params = bubbleParams ?: return
        val view = bubbleView ?: return
        val (screenWidth, screenHeight) = getScreenDimensions()
        val widthPx = view.width.takeIf { it > 0 } ?: dp(currentSettings.bubbleSize.sizeDp + BUBBLE_TOUCH_PADDING_DP)
        val marginPx = dp(EDGE_MARGIN_DP)

        params.x = (screenWidth - widthPx - marginPx).coerceAtLeast(0)
        params.y = (screenHeight * 0.28f).toInt()
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun persistBubblePosition(x: Int, y: Int) {
        serviceScope.launch { settingsRepository.saveBubblePosition(x, y) }
    }

    private fun toggleFloatingMenu() {
        if (menuView == null) showFloatingMenu() else hideFloatingMenu()
    }

    private fun showFloatingMenu() {
        if (menuView != null) return

        val menu = FloatingMenuView(
            context = this,
            startedAtMillis = startedAtMillis,
            isPaused = isPaused,
            activeTargetPackage = if (
                OverlayVisibilityPolicy.isTargetWhatsAppActive(
                    latestForegroundPackage,
                    currentSettings.enabledTargetPackages
                )
            ) latestForegroundPackage else null,
            onDismiss = { hideFloatingMenu() },
            onOpenApp = {
                hideFloatingMenu()
                openMainApp(route = null)
            },
            onAddOpenGroup = {
                hideFloatingMenu()
                addOpenGroup()
            },
            onOpenGroups = {
                hideFloatingMenu()
                openMainApp(route = MainActivity.ROUTE_GROUPS)
            },
            onOpenContacts = {
                hideFloatingMenu()
                openMainApp(route = MainActivity.ROUTE_CONTACTS)
            },
            onStartResume = { setPausedInternal(false) },
            onPause = { setPausedInternal(true) },
            onStopAssistant = {
                hideFloatingMenu()
                stopAssistantAndSelf()
            }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        val added = runCatching {
            windowManager.addView(menu, params)
            true
        }.getOrDefault(false)

        if (added) {
            menuView = menu
            AssistantStateHolder.setMenuExpanded(true)
        }
    }

    private fun hideFloatingMenu() {
        menuView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        menuView = null
        AssistantStateHolder.setMenuExpanded(false)
    }

    private fun removeAllOverlays() {
        hideFloatingMenu()
        bubbleView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        bubbleView = null
        bubbleParams = null
        isBubbleAdded = false
        isBubbleCurrentlyVisible = false
    }

    private fun stopAssistantAndSelf() {
        monitorJob?.cancel()
        settingsJob?.cancel()
        removeAllOverlays()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (AssistantStateHolder.state.value.status != AssistantStatus.ERROR) {
            AssistantStateHolder.setStopped()
        }
        stopSelf()
    }

    private fun addOpenGroup() {
        val reader = GroupNameReaderService.instance
        if (reader == null) {
            toast("Switch on WhatsApp Contact Collector under Accessibility, then try again.")
            runCatching {
                startActivity(
                    Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }
        val name = reader.readOpenChatName()
        when {
            name == null -> toast("Open a group chat first, then tap Add this group.")
            name.startsWith("+") -> toast("That looks like one person, not a group.")
            else -> openMainApp(MainActivity.ROUTE_GROUPS, name)
        }
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
    }

    private fun openMainApp(route: String?, groupName: String? = null) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (route != null) {
                putExtra(MainActivity.EXTRA_OPEN_ROUTE, route)
            }
            if (groupName != null) {
                putExtra(MainActivity.EXTRA_GROUP_NAME, groupName)
            }
        }
        runCatching { startActivity(openIntent) }
    }

    private fun startInForeground() {
        val notification = buildNotification()
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseResumeActionIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, OverlayService::class.java).apply {
                action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isPaused) {
            getString(R.string.notif_title_paused)
        } else {
            getString(R.string.notif_title)
        }

        val text = when {
            !currentSettings.showDetailedNotification -> getString(R.string.notif_text_minimal)
            isPaused -> getString(R.string.notif_text_paused)
            currentSettings.onlyShowInWhatsApp &&
                PermissionHelper.hasUsageStatsPermission(this) &&
                !isBubbleCurrentlyVisible -> getString(R.string.notif_text_waiting)
            OverlayVisibilityPolicy.isTargetWhatsAppActive(
                latestForegroundPackage,
                currentSettings.enabledTargetPackages
            ) -> getString(
                R.string.notif_text_active_app,
                WhatsAppTarget.displayNameForPackage(latestForegroundPackage)
            )
            else -> getString(R.string.notif_text_visible)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_bubble)
            .setColor(ContextCompat.getColor(this, R.color.emerald_primary))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                R.drawable.ic_notif_bubble,
                getString(if (isPaused) R.string.notif_action_resume else R.string.notif_action_pause),
                pauseResumeActionIntent
            )
            .addAction(
                R.drawable.ic_notif_bubble,
                getString(R.string.notif_action_stop),
                stopPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            Pair(bounds.width(), bounds.height())
        } else {
            val dm = resources.displayMetrics
            Pair(dm.widthPixels, dm.heightPixels)
        }
    }

    private fun overlayWindowType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val ACTION_START = "com.example.action.START_ASSISTANT"
        const val ACTION_PAUSE = "com.example.action.PAUSE_ASSISTANT"
        const val ACTION_RESUME = "com.example.action.RESUME_ASSISTANT"
        const val ACTION_STOP = "com.example.action.STOP_ASSISTANT"
        const val ACTION_RESET_POSITION = "com.example.action.RESET_POSITION"

        private const val CHANNEL_ID = "floating_assistant_channel"
        private const val NOTIFICATION_ID = 1001
        private const val EDGE_MARGIN_DP = 10
        private const val TOP_SAFE_DP = 36
        private const val BOTTOM_SAFE_DP = 44
        private const val BUBBLE_TOUCH_PADDING_DP = 6
        private const val IDLE_POLL_INTERVAL_MS = 5_000L

        fun start(context: Context): Boolean {
            val intent = Intent(context, OverlayService::class.java).apply { action = ACTION_START }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun pause(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply { action = ACTION_PAUSE }
            runCatching { context.startService(intent) }
        }

        fun resume(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply { action = ACTION_RESUME }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, OverlayService::class.java))
            }
            AssistantStateHolder.setStopped()
        }

        fun resetPosition(context: Context) {
            if (AssistantStateHolder.state.value.status == AssistantStatus.RUNNING ||
                AssistantStateHolder.state.value.status == AssistantStatus.PAUSED
            ) {
                val intent = Intent(context, OverlayService::class.java).apply {
                    action = ACTION_RESET_POSITION
                }
                runCatching { context.startService(intent) }
            }
        }
    }
}
