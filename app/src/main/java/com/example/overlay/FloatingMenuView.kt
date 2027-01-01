package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.WhatsAppTarget
import java.util.Locale

/**
 * Compact green-and-white floating assistant menu displayed when tapping the bubble.
 * Includes live status, Start/Resume, Pause, Stop controls, and quick access to Discovered Groups.
 */
@SuppressLint("ViewConstructor")
class FloatingMenuView(
    context: Context,
    private val startedAtMillis: Long,
    private var isPaused: Boolean,
    private val activeTargetPackage: String?,
    private val onDismiss: () -> Unit,
    private val onOpenApp: () -> Unit,
    private val onOpenGroups: () -> Unit,
    private val onOpenContacts: () -> Unit,
    private val onStartResume: () -> Unit,
    private val onPause: () -> Unit,
    private val onStopAssistant: () -> Unit,
    private val onAddOpenGroup: () -> Unit = {}
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val timerHandler = Handler(Looper.getMainLooper())

    private lateinit var statusDotView: View
    private lateinit var statusBannerView: LinearLayout
    private lateinit var statusTitleView: TextView
    private lateinit var uptimeTextView: TextView
    private lateinit var startResumeButton: TextView
    private lateinit var pauseButton: TextView
    private lateinit var cardView: LinearLayout

    private val expandableDetails = mutableListOf<View>()

    private val uptimeRunnable = object : Runnable {
        override fun run() {
            if (::uptimeTextView.isInitialized) {
                if (isPaused) {
                    uptimeTextView.text = context.getString(R.string.overlay_status_paused)
                } else {
                    val elapsedSec = ((System.currentTimeMillis() - startedAtMillis) / 1000L).coerceAtLeast(0L)
                    val mins = elapsedSec / 60L
                    val secs = elapsedSec % 60L
                    val appLabel = activeTargetPackage?.let {
                        WhatsAppTarget.displayNameForPackage(it)
                    }
                    uptimeTextView.text = if (appLabel != null) {
                        String.format(Locale.getDefault(), "%s • %02d:%02d", appLabel, mins, secs)
                    } else {
                        String.format(Locale.getDefault(), "Uptime %02d:%02d", mins, secs)
                    }
                }
            }
            timerHandler.postDelayed(this, 1000L)
        }
    }

    init {
        setBackgroundColor(Color.parseColor("#52081F13"))
        setOnClickListener { onDismiss() }
        isFocusableInTouchMode = true
        setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                onDismiss()
                true
            } else {
                false
            }
        }

        val screenWidthPx = resources.displayMetrics.widthPixels
        val targetWidthPx = (screenWidthPx - dp(36)).coerceAtMost(dp(360)).coerceAtLeast(dp(260))

        cardView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedRect("#FFFFFF", radiusDp = 24, strokeHex = "#D3E1D9", strokeDp = 1)
            elevation = 16f * density
            setPadding(dp(18), dp(16), dp(18), dp(16))
            setOnClickListener { }
            alpha = 0f
            scaleX = 0.94f
            scaleY = 0.94f
        }
        val card = cardView

        card.addView(buildHeaderRow())
        card.addView(spacer(12))

        val scrollBody = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 1. Live Status Banner
        scrollBody.addView(buildStatusBanner())
        scrollBody.addView(spacer(12))

        // 2. Start/Resume, Pause & Stop Controls Row
        scrollBody.addView(buildControlRow())
        scrollBody.addView(spacer(12))

        scrollBody.addView(
            buildReadyActionItem(
                iconRes = android.R.drawable.ic_menu_add,
                title = context.getString(R.string.overlay_add_group_action),
                onClick = onAddOpenGroup
            )
        )
        scrollBody.addView(spacer(8))

        // 3. Discovered Groups direct link
        scrollBody.addView(
            buildReadyActionItem(
                iconRes = android.R.drawable.ic_menu_agenda,
                title = context.getString(R.string.overlay_groups_action),
                onClick = onOpenGroups
            )
        )
        scrollBody.addView(spacer(8))

        // 4. Contact Review direct link
        scrollBody.addView(
            buildReadyActionItem(
                iconRes = android.R.drawable.ic_menu_myplaces,
                title = context.getString(R.string.module_review_title),
                onClick = onOpenContacts
            )
        )
        scrollBody.addView(spacer(8))

        // 5. Scan Information (honest note)
        scrollBody.addView(
            buildPlaceholderItem(
                iconRes = android.R.drawable.ic_menu_search,
                title = context.getString(R.string.module_scan_title),
                detail = context.getString(R.string.overlay_scan_detail),
                badgeText = context.getString(R.string.badge_placeholder)
            )
        )

        val scrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(scrollBody)
        }
        card.addView(
            scrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (resources.displayMetrics.heightPixels < dp(580)) {
                    height = (resources.displayMetrics.heightPixels * 0.62f).toInt().coerceAtLeast(dp(200))
                }
            }
        )

        val cardParams = LayoutParams(targetWidthPx, LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        addView(card, cardParams)

        applyPausedVisuals(isPaused)

        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .start()
    }

    fun updatePausedState(paused: Boolean) {
        isPaused = paused
        applyPausedVisuals(paused)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestFocus()
        timerHandler.post(uptimeRunnable)
    }

    override fun onDetachedFromWindow() {
        timerHandler.removeCallbacks(uptimeRunnable)
        if (::cardView.isInitialized) {
            cardView.animate().cancel()
        }
        super.onDetachedFromWindow()
    }

    private fun applyPausedVisuals(paused: Boolean) {
        if (paused) {
            statusBannerView.background = roundedRect("#FFF6E0", 16, "#EED49B", 1)
            statusDotView.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#B26A00"))
            }
            statusTitleView.text = context.getString(R.string.status_paused)
            statusTitleView.setTextColor(Color.parseColor("#6B3F00"))
            uptimeTextView.text = context.getString(R.string.overlay_status_paused)
            uptimeTextView.setTextColor(Color.parseColor("#8A5400"))

            startResumeButton.isEnabled = true
            startResumeButton.alpha = 1f
            pauseButton.isEnabled = false
            pauseButton.alpha = 0.45f
        } else {
            statusBannerView.background = roundedRect("#E3F5EB", 16, "#BCE6CE", 1)
            statusDotView.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0F8A4D"))
            }
            statusTitleView.text = if (activeTargetPackage != null) {
                context.getString(
                    R.string.status_active_whatsapp,
                    WhatsAppTarget.displayNameForPackage(activeTargetPackage)
                )
            } else {
                context.getString(R.string.overlay_status_active)
            }
            statusTitleView.setTextColor(Color.parseColor("#05331C"))
            uptimeTextView.setTextColor(Color.parseColor("#2B6E4E"))

            startResumeButton.isEnabled = false
            startResumeButton.alpha = 0.45f
            pauseButton.isEnabled = true
            pauseButton.alpha = 1f
        }
    }

    private fun buildHeaderRow(): View {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            val logoFrame = FrameLayout(context).apply {
                background = roundedRect("#0F8A4D", radiusDp = 12)
                val img = ImageView(context).apply {
                    setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ic_bubble_logo))
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                addView(img, LayoutParams(dp(22), dp(22), Gravity.CENTER))
            }
            addView(logoFrame, LinearLayout.LayoutParams(dp(38), dp(38)))

            val titleCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)

                val title = TextView(context).apply {
                    text = context.getString(R.string.overlay_menu_title)
                    setTextColor(Color.parseColor("#102018"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTypeface(typeface, Typeface.BOLD)
                }
                val subtitle = TextView(context).apply {
                    text = context.getString(R.string.app_subtitle)
                    setTextColor(Color.parseColor("#45594E"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                }
                addView(title)
                addView(subtitle)
            }
            addView(
                titleCol,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )

            val openAppBtn = TextView(context).apply {
                text = context.getString(R.string.action_open_app)
                setTextColor(Color.parseColor("#0F8A4D"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                minHeight = dp(48)
                setPadding(dp(10), 0, dp(10), 0)
                background = rippleRoundedRect("#E9F6EE", "#1F0F8A4D", 12)
                isClickable = true
                isFocusable = true
                setOnClickListener { onOpenApp() }
            }
            addView(openAppBtn, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(48)))

            val closeBtn = FrameLayout(context).apply {
                contentDescription = context.getString(R.string.action_close)
                background = rippleRoundedRect("#F0F6F2", "#1F102018", 24)
                isClickable = true
                isFocusable = true
                setOnClickListener { onDismiss() }

                val closeText = TextView(context).apply {
                    text = "×"
                    setTextColor(Color.parseColor("#354A3E"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                    gravity = Gravity.CENTER
                }
                addView(closeText, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            }
            addView(
                closeBtn,
                LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(6) }
            )
        }
    }

    private fun buildStatusBanner(): View {
        statusBannerView = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))

            statusDotView = View(context)
            addView(statusDotView, LinearLayout.LayoutParams(dp(10), dp(10)))

            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), 0, 0, 0)

                statusTitleView = TextView(context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    setTypeface(typeface, Typeface.BOLD)
                }
                uptimeTextView = TextView(context).apply {
                    text = "Uptime 00:00"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                }
                addView(statusTitleView)
                addView(uptimeTextView)
            }
            addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        return statusBannerView
    }

    private fun buildControlRow(): View {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            startResumeButton = TextView(context).apply {
                text = "Start"
                setTextColor(Color.parseColor("#FFFFFF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                minHeight = dp(48)
                background = rippleRoundedRect("#0F8A4D", "#33FFFFFF", 14)
                isClickable = true
                isFocusable = true
                setOnClickListener { onStartResume() }
            }
            addView(startResumeButton, LinearLayout.LayoutParams(0, dp(48), 1f))

            pauseButton = TextView(context).apply {
                text = context.getString(R.string.overlay_pause_button)
                setTextColor(Color.parseColor("#6B3F00"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                minHeight = dp(48)
                background = rippleRoundedRect("#FFF2D6", "#26A66300", 14, "#EED49B", 1)
                isClickable = true
                isFocusable = true
                setOnClickListener { onPause() }
            }
            addView(
                pauseButton,
                LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) }
            )

            val stopBtn = TextView(context).apply {
                text = context.getString(R.string.overlay_stop_button)
                setTextColor(Color.parseColor("#9C2721"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                minHeight = dp(48)
                background = rippleRoundedRect("#FDECEB", "#26C43B34", 14, "#F4C2BF", 1)
                isClickable = true
                isFocusable = true
                setOnClickListener { onStopAssistant() }
            }
            addView(
                stopBtn,
                LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) }
            )
        }
    }

    private fun buildReadyActionItem(
        iconRes: Int,
        title: String,
        onClick: () -> Unit
    ): View {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            background = rippleRoundedRect("#EDF8F1", "#1F0F8A4D", 16, "#BCE6CE", 1)
            isClickable = true
            isFocusable = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }

            val iconBg = FrameLayout(context).apply {
                background = roundedRect("#0F8A4D", radiusDp = 10)
                val icon = ImageView(context).apply {
                    setImageResource(iconRes)
                    setColorFilter(Color.parseColor("#FFFFFF"))
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                addView(icon, LayoutParams(dp(18), dp(18), Gravity.CENTER))
            }
            addView(iconBg, LinearLayout.LayoutParams(dp(32), dp(32)))

            val titleView = TextView(context).apply {
                text = title
                setTextColor(Color.parseColor("#05331C"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(10), 0, dp(8), 0)
            }
            addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val badge = TextView(context).apply {
                text = context.getString(R.string.badge_ready)
                setTextColor(Color.parseColor("#FFFFFF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTypeface(typeface, Typeface.BOLD)
                background = roundedRect("#0F8A4D", radiusDp = 10)
                setPadding(dp(8), dp(3), dp(8), dp(3))
            }
            addView(badge)
        }
    }

    private fun buildPlaceholderItem(
        iconRes: Int,
        title: String,
        detail: String,
        badgeText: String
    ): View {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rippleRoundedRect("#F6FAF7", "#180F8A4D", 16, "#DCE8E1", 1)
            isClickable = true
            isFocusable = true
            minimumHeight = dp(50)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val detailView = TextView(context).apply {
            text = detail
            setTextColor(Color.parseColor("#45594E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(42), dp(6), dp(4), dp(2))
            visibility = GONE
        }
        expandableDetails.add(detailView)

        val chevron = TextView(context).apply {
            text = "▾"
            setTextColor(Color.parseColor("#52665B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL

            val iconBg = FrameLayout(context).apply {
                background = roundedRect("#E3F5EB", radiusDp = 10)
                val icon = ImageView(context).apply {
                    setImageResource(iconRes)
                    setColorFilter(Color.parseColor("#0F8A4D"))
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                addView(icon, LayoutParams(dp(18), dp(18), Gravity.CENTER))
            }
            addView(iconBg, LinearLayout.LayoutParams(dp(32), dp(32)))

            val titleView = TextView(context).apply {
                text = title
                setTextColor(Color.parseColor("#102018"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(10), 0, dp(8), 0)
            }
            addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val badge = TextView(context).apply {
                text = badgeText
                setTextColor(Color.parseColor("#0F6C3E"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTypeface(typeface, Typeface.BOLD)
                background = roundedRect("#DDF5E7", radiusDp = 10)
                setPadding(dp(8), dp(3), dp(8), dp(3))
            }
            addView(badge)

            addView(chevron, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginStart = dp(4) })
        }

        wrapper.addView(headerRow)
        wrapper.addView(detailView)

        wrapper.setOnClickListener {
            val willExpand = detailView.visibility != VISIBLE
            expandableDetails.forEach { it.visibility = GONE }
            if (willExpand) {
                detailView.visibility = VISIBLE
                chevron.text = "▴"
            } else {
                chevron.text = "▾"
            }
        }

        return wrapper
    }

    private fun spacer(heightDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp))
    }

    private fun roundedRect(
        fillHex: String,
        radiusDp: Int,
        strokeHex: String? = null,
        strokeDp: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * density
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null && strokeDp > 0) {
                setStroke(dp(strokeDp), Color.parseColor(strokeHex))
            }
        }
    }

    private fun rippleRoundedRect(
        fillHex: String,
        rippleHex: String,
        radiusDp: Int,
        strokeHex: String? = null,
        strokeDp: Int = 0
    ): RippleDrawable {
        val content = roundedRect(fillHex, radiusDp, strokeHex, strokeDp)
        val mask = roundedRect("#FFFFFF", radiusDp)
        return RippleDrawable(ColorStateList.valueOf(Color.parseColor(rippleHex)), content, mask)
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
