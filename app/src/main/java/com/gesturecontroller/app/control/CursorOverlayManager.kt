package com.gesturecontroller.app.control

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.gesturecontroller.app.data.ControllerMode

class CursorOverlayManager(private val context: Context) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var cursorView: CursorDotView? = null
    private var params: WindowManager.LayoutParams? = null
    private var isAdded = false

    fun getScreenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    fun showOrUpdate(normX: Float, normY: Float, isPinching: Boolean, mode: ControllerMode) {
        mainHandler.post {
            val (w, h) = getScreenSize()
            val px = (normX * w).toInt().coerceIn(0, w)
            val py = (normY * h).toInt().coerceIn(0, h)
            if (!isAdded) {
                val dotSize = 56
                val view = CursorDotView(context)
                val layoutParams = WindowManager.LayoutParams(
                    dotSize,
                    dotSize,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = px - dotSize / 2
                    y = py - dotSize / 2
                }
                cursorView = view
                params = layoutParams
                windowManager.addView(view, layoutParams)
                isAdded = true
            } else {
                val layoutParams = params ?: return@post
                val view = cursorView ?: return@post
                layoutParams.x = px - layoutParams.width / 2
                layoutParams.y = py - layoutParams.height / 2
                view.updateState(isPinching, mode)
                windowManager.updateViewLayout(view, layoutParams)
            }
        }
    }

    fun hide() {
        mainHandler.post {
            if (isAdded && cursorView != null) {
                try {
                    windowManager.removeView(cursorView)
                } catch (_: Exception) {
                }
                isAdded = false
                cursorView = null
                params = null
            }
        }
    }

    private class CursorDotView(context: Context) : View(context) {
        private var pinching = false
        private var mode = ControllerMode.ACTIVE
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(210, 0, 229, 255)
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = Color.WHITE
        }

        fun updateState(isPinching: Boolean, controllerMode: ControllerMode) {
            pinching = isPinching
            mode = controllerMode
            fillPaint.color = when {
                mode == ControllerMode.STANDBY -> Color.argb(140, 150, 150, 150)
                pinching -> Color.argb(230, 0, 230, 118)
                else -> Color.argb(210, 0, 229, 255)
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = if (pinching) width * 0.30f else width * 0.38f
            canvas.drawCircle(cx, cy, r, fillPaint)
            canvas.drawCircle(cx, cy, r, strokePaint)
        }
    }
}
