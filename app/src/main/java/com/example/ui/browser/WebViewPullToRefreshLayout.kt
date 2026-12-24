package com.example.ui.browser

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Lightweight zero-dependency pull-to-refresh wrapper for classic [android.webkit.WebView]
 * children. Intercepts downward drags only when the active WebView is already scrolled to the top,
 * emitting pull progress and refresh callbacks to Compose without interfering with normal page
 * scrolling, pinch-zoom, or horizontal panning on wide desktop websites.
 */
class WebViewPullToRefreshLayout(
    context: Context,
) : FrameLayout(context) {

    var isPullEnabled: Boolean = true
    var canRefreshNow: () -> Boolean = { false }
    var onPullProgressChanged: (progress: Float, isDragging: Boolean) -> Unit = { _, _ -> }
    var onRefreshTriggered: () -> Unit = {}

    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerDistancePx: Float = 88f * resources.displayMetrics.density
    private val maxPullDistancePx: Float = 140f * resources.displayMetrics.density

    private var initialDownX = 0f
    private var initialDownY = 0f
    private var isBeingDragged = false
    private var currentPullPx = 0f
    private var activePointerId = MotionEvent.INVALID_POINTER_ID

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isPullEnabled || !canRefreshNow()) {
            if (isBeingDragged) resetDrag()
            return false
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = ev.getPointerId(0)
                initialDownX = ev.x
                initialDownY = ev.y
                isBeingDragged = false
                currentPullPx = 0f
            }

            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount > 1) {
                    // Never hijack multi-touch pinch-zoom gestures
                    if (isBeingDragged) resetDrag()
                    return false
                }
                val pointerIndex = ev.findPointerIndex(activePointerId)
                if (pointerIndex < 0) return false
                val dy = ev.getY(pointerIndex) - initialDownY
                val dx = ev.getX(pointerIndex) - initialDownX
                if (dy > touchSlop && dy > abs(dx) * 1.4f && canRefreshNow()) {
                    isBeingDragged = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                resetDrag()
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isPullEnabled) {
            resetDrag()
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val pointerIndex = event.findPointerIndex(activePointerId)
                if (pointerIndex < 0) return false
                val dy = event.getY(pointerIndex) - initialDownY
                if (dy <= 0f) {
                    currentPullPx = 0f
                    onPullProgressChanged(0f, false)
                    return true
                }
                // Apply smooth resistance curve similar to Chrome/SwipeRefreshLayout
                val damped = (dy * 0.55f).coerceAtMost(maxPullDistancePx)
                currentPullPx = damped
                val progress = (damped / triggerDistancePx).coerceIn(0f, 1.4f)
                onPullProgressChanged(progress, true)
                return true
            }

            MotionEvent.ACTION_UP -> {
                val shouldTrigger = currentPullPx >= triggerDistancePx
                resetDrag()
                if (shouldTrigger) {
                    onRefreshTriggered()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                resetDrag()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun resetDrag() {
        isBeingDragged = false
        currentPullPx = 0f
        activePointerId = MotionEvent.INVALID_POINTER_ID
        onPullProgressChanged(0f, false)
    }
}
