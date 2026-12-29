package com.gesturecontroller.app.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.media.AudioManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.gesturecontroller.app.data.ControllerMode
import com.gesturecontroller.app.data.GestureBus
import com.gesturecontroller.app.data.GestureCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SystemAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var overlayManager: CursorOverlayManager? = null
    private var currentMode = ControllerMode.STANDBY

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlayManager = CursorOverlayManager(this)
        GestureBus.setAccessibilityRunning(true)
        serviceScope.launch {
            GestureBus.commands.collect { handleCommand(it) }
        }
    }

    private fun handleCommand(cmd: GestureCommand) {
        val overlay = overlayManager ?: return
        val (w, h) = overlay.getScreenSize()
        when (cmd) {
            is GestureCommand.ModeChanged -> {
                currentMode = cmd.mode
                if (cmd.mode == ControllerMode.STANDBY) {
                    overlay.hide()
                } else {
                    overlay.showOrUpdate(0.5f, 0.5f, false, currentMode)
                }
            }
            is GestureCommand.MoveCursor ->
                overlay.showOrUpdate(cmd.normX, cmd.normY, cmd.isPinching, currentMode)
            is GestureCommand.Tap -> {
                val px = (cmd.normX * w).coerceIn(2f, (w - 2).toFloat())
                val py = (cmd.normY * h).coerceIn(2f, (h - 2).toFloat())
                injectTap(px, py)
            }
            is GestureCommand.SwipeUp ->
                injectSwipe(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.28f)
            is GestureCommand.SwipeDown ->
                injectSwipe(w * 0.5f, h * 0.28f, w * 0.5f, h * 0.72f)
            is GestureCommand.SwipeLeft ->
                injectSwipe(w * 0.80f, h * 0.5f, w * 0.20f, h * 0.5f)
            is GestureCommand.SwipeRight ->
                injectSwipe(w * 0.20f, h * 0.5f, w * 0.80f, h * 0.5f)
            is GestureCommand.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
            is GestureCommand.Home -> performGlobalAction(GLOBAL_ACTION_HOME)
            is GestureCommand.PlayPauseMedia -> toggleMediaPlayPause()
            is GestureCommand.HandLost -> overlay.hide()
        }
    }

    private fun injectTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 55L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun injectSwipe(startX: Float, startY: Float, endX: Float, endY: Float) {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun toggleMediaPlayPause() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.dispatchMediaKeyEvent(
            KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        )
        audioManager.dispatchMediaKeyEvent(
            KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() {
        overlayManager?.hide()
    }
    override fun onDestroy() {
        overlayManager?.hide()
        GestureBus.setAccessibilityRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }
}
