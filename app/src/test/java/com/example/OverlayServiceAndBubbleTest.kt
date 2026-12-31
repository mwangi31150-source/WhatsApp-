package com.example

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.example.data.AssistantStateHolder
import com.example.data.AssistantStatus
import com.example.overlay.FloatingBubbleView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OverlayServiceAndBubbleTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        AssistantStateHolder.setStopped()
    }

    @Test
    fun `short tap triggers onTap without drag callbacks`() {
        var tapped = false
        var dragged = false

        val bubble = FloatingBubbleView(
            context = context,
            onTap = { tapped = true },
            onDragMove = { _, _ -> dragged = true },
            onDragEnd = { dragged = true }
        )

        val downTime = SystemClock.uptimeMillis()
        bubble.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 100f, 100f, 0))
        bubble.onTouchEvent(MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_UP, 102f, 101f, 0))

        assertTrue(tapped)
        assertFalse(dragged)
    }

    @Test
    fun `dragging bubble triggers onDragMove and onDragEnd without opening menu`() {
        var tapped = false
        var totalDx = 0
        var totalDy = 0
        var dragEnded = false

        val bubble = FloatingBubbleView(
            context = context,
            onTap = { tapped = true },
            onDragMove = { dx, dy ->
                totalDx += dx
                totalDy += dy
            },
            onDragEnd = { dragEnded = true }
        )

        val downTime = SystemClock.uptimeMillis()
        bubble.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 100f, 100f, 0))
        bubble.onTouchEvent(MotionEvent.obtain(downTime, downTime + 20, MotionEvent.ACTION_MOVE, 200f, 180f, 0))
        bubble.onTouchEvent(MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_MOVE, 260f, 220f, 0))
        bubble.onTouchEvent(MotionEvent.obtain(downTime, downTime + 60, MotionEvent.ACTION_UP, 260f, 220f, 0))

        assertFalse(tapped)
        assertTrue(dragEnded)
        assertEquals(160, totalDx)
        assertEquals(120, totalDy)
    }

    @Test
    fun `bubble pause state toggles cleanly`() {
        val bubble = FloatingBubbleView(
            context = context,
            onTap = {},
            onDragMove = { _, _ -> },
            onDragEnd = {}
        )
        assertFalse(bubble.isAssistantPaused())
        bubble.setAssistantPaused(true)
        assertTrue(bubble.isAssistantPaused())
        bubble.setAssistantPaused(false)
        assertFalse(bubble.isAssistantPaused())
    }

    @Test
    fun `assistant state transitions support Start Pause Resume and Stop`() {
        AssistantStateHolder.setStarting()
        assertEquals(AssistantStatus.STARTING, AssistantStateHolder.state.value.status)

        AssistantStateHolder.setRunning(isBubbleVisible = true)
        assertEquals(AssistantStatus.RUNNING, AssistantStateHolder.state.value.status)
        assertTrue(AssistantStateHolder.state.value.isBubbleVisible)

        AssistantStateHolder.setPaused()
        assertEquals(AssistantStatus.PAUSED, AssistantStateHolder.state.value.status)

        AssistantStateHolder.setRunning(isBubbleVisible = true)
        assertEquals(AssistantStatus.RUNNING, AssistantStateHolder.state.value.status)

        AssistantStateHolder.setStopped()
        assertEquals(AssistantStatus.STOPPED, AssistantStateHolder.state.value.status)
        assertFalse(AssistantStateHolder.state.value.isBubbleVisible)
    }
}
