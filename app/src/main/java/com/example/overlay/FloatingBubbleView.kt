package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.example.R
import kotlin.math.abs

/**
 * Lightweight, draggable floating assistant bubble rendered inside OverlayService.
 * Distinguishes clean taps (opening the menu) from drags (repositioning the bubble),
 * and reflects Active vs Paused state visually.
 */
@SuppressLint("ViewConstructor")
class FloatingBubbleView(
    context: Context,
    private val onTap: () -> Unit,
    private val onDragMove: (dx: Int, dy: Int) -> Unit,
    private val onDragEnd: () -> Unit
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val logoView: ImageView
    private val bubbleContainer: FrameLayout
    private val statusDot: FrameLayout

    private var initialRawX = 0f
    private var initialRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var isDragging = false
    private var hapticsEnabled = true
    private var isPausedState = false

    init {
        contentDescription = context.getString(R.string.overlay_bubble_desc)
        clipChildren = false
        clipToPadding = false
        isClickable = true
        isFocusable = true

        bubbleContainer = FrameLayout(context).apply {
            background = buildBubbleBackground(paused = false)
            elevation = 8f * density
            clipChildren = false
        }

        logoView = ImageView(context).apply {
            setImageDrawable(ContextCompat.getDrawable(context, R.drawable.ic_bubble_logo))
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val logoParams = LayoutParams(dp(28), dp(28), Gravity.CENTER)
        bubbleContainer.addView(logoView, logoParams)

        statusDot = FrameLayout(context).apply {
            background = buildStatusDotBackground(paused = false)
            elevation = 10f * density
        }

        addView(bubbleContainer, LayoutParams(dp(60), dp(60), Gravity.CENTER))
        addView(
            statusDot,
            LayoutParams(dp(14), dp(14), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(2)
                marginEnd = dp(2)
            }
        )

        applyAppearance(sizeDp = 60, opacity = 0.96f, haptics = true)
    }

    fun applyAppearance(sizeDp: Int, opacity: Float, haptics: Boolean) {
        hapticsEnabled = haptics
        alpha = opacity.coerceIn(0.6f, 1.0f)

        val sizePx = dp(sizeDp)
        val logoPx = (sizePx * 0.48f).toInt()
        val dotPx = (sizePx * 0.23f).toInt().coerceAtLeast(dp(12))

        bubbleContainer.layoutParams = (bubbleContainer.layoutParams as LayoutParams).apply {
            width = sizePx
            height = sizePx
        }
        logoView.layoutParams = (logoView.layoutParams as LayoutParams).apply {
            width = logoPx
            height = logoPx
        }
        statusDot.layoutParams = (statusDot.layoutParams as LayoutParams).apply {
            width = dotPx
            height = dotPx
            topMargin = dp(1)
            marginEnd = dp(1)
        }
        requestLayout()
    }

    fun setAssistantPaused(paused: Boolean) {
        if (isPausedState == paused) return
        isPausedState = paused
        bubbleContainer.background = buildBubbleBackground(paused)
        statusDot.background = buildStatusDotBackground(paused)
        logoView.alpha = if (paused) 0.78f else 1.0f
    }

    fun isAssistantPaused(): Boolean = isPausedState

    fun pulseHaptic() {
        if (hapticsEnabled) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    override fun onDetachedFromWindow() {
        animate().cancel()
        super.onDetachedFromWindow()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                initialRawX = event.rawX
                initialRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                isDragging = false
                animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val totalDx = event.rawX - initialRawX
                val totalDy = event.rawY - initialRawY
                if (!isDragging && (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop)) {
                    isDragging = true
                }
                if (isDragging) {
                    val stepDx = (event.rawX - lastRawX).toInt()
                    val stepDy = (event.rawY - lastRawY).toInt()
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    onDragMove(stepDx, stepDy)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                animate().scaleX(1f).scaleY(1f).setDuration(130).start()
                if (isDragging) {
                    isDragging = false
                    onDragEnd()
                } else {
                    pulseHaptic()
                    performClick()
                    onTap()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                if (isDragging) {
                    isDragging = false
                    onDragEnd()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun buildBubbleBackground(paused: Boolean): GradientDrawable {
        val colors = if (paused) {
            intArrayOf(
                Color.parseColor("#61786C"),
                Color.parseColor("#475B51")
            )
        } else {
            intArrayOf(
                Color.parseColor("#1AA660"),
                Color.parseColor("#0C7A43")
            )
        }
        val strokeHex = if (paused) "#DDE6E1" else "#E3F5EB"
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(2), Color.parseColor(strokeHex))
        }
    }

    private fun buildStatusDotBackground(paused: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(if (paused) "#F6C453" else "#8CF0B6"))
            setStroke(dp(2), Color.parseColor(if (paused) "#475B51" else "#0F8A4D"))
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
