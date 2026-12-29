package com.gesturecontroller.app.engine

import com.gesturecontroller.app.data.ControllerMode
import com.gesturecontroller.app.data.GestureCommand
import com.gesturecontroller.app.data.GestureSettings
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.abs
import kotlin.math.hypot

class GestureClassifier {
    private val filterX = OneEuroFilter(minCutoff = 1.4f, beta = 0.12f)
    private val filterY = OneEuroFilter(minCutoff = 1.4f, beta = 0.12f)
    var mode: ControllerMode = ControllerMode.STANDBY
        private set
    private var openPalmStartMs = 0L
    private var modeToggleCooldownUntil = 0L
    private var isIndexPinched = false
    private var indexPinchStartMs = 0L
    private var isMiddlePinched = false
    private var prevPalmX = -1f
    private var prevPalmY = -1f
    private var prevPalmTimeMs = 0L
    private var macroCooldownUntil = 0L
    private var peaceStartMs = 0L
    private var fistStartMs = 0L

    fun onHandLost() {
        openPalmStartMs = 0L
        peaceStartMs = 0L
        fistStartMs = 0L
        isIndexPinched = false
        isMiddlePinched = false
        prevPalmX = -1f
        filterX.reset()
        filterY.reset()
    }

    fun process(
        landmarks: List<NormalizedLandmark>,
        timestampMs: Long,
        settings: GestureSettings
    ): List<GestureCommand> {
        if (landmarks.size < 21) return emptyList()
        val commands = mutableListOf<GestureCommand>()
        val wrist = landmarks[0]
        val thumbTip = landmarks[4]
        val indexTip = landmarks[8]
        val middleMcp = landmarks[9]
        val middleTip = landmarks[12]
        val palmSize = dist(wrist, middleMcp).coerceAtLeast(0.03f)

        val indexExtended = isFingerExtended(landmarks, 8, 6)
        val middleExtended = isFingerExtended(landmarks, 12, 10)
        val ringExtended = isFingerExtended(landmarks, 16, 14)
        val pinkyExtended = isFingerExtended(landmarks, 20, 18)
        val openPalm = indexExtended && middleExtended && ringExtended && pinkyExtended
        val peace = indexExtended && middleExtended && !ringExtended && !pinkyExtended
        val fist = !indexExtended && !middleExtended && !ringExtended && !pinkyExtended

        if (openPalm && timestampMs > modeToggleCooldownUntil) {
            if (openPalmStartMs == 0L) openPalmStartMs = timestampMs
            if (timestampMs - openPalmStartMs >= 1000L) {
                mode = if (mode == ControllerMode.STANDBY) ControllerMode.ACTIVE else ControllerMode.STANDBY
                modeToggleCooldownUntil = timestampMs + 1500L
                openPalmStartMs = 0L
                commands += GestureCommand.ModeChanged(mode)
                return commands
            }
        } else {
            openPalmStartMs = 0L
        }

        if (mode == ControllerMode.STANDBY) {
            prevPalmX = -1f
            return commands
        }

        val rawX = if (settings.mirrorX) 1f - indexTip.x() else indexTip.x()
        val rawY = indexTip.y()
        val mappedX = mapActiveBox(rawX, settings.sensitivity)
        val mappedY = mapActiveBox(rawY, settings.sensitivity)
        val smoothX = filterX.filter(mappedX, timestampMs).coerceIn(0f, 1f)
        val smoothY = filterY.filter(mappedY, timestampMs).coerceIn(0f, 1f)

        val indexPinchNow = dist(thumbTip, indexTip) / palmSize < 0.36f
        if (indexPinchNow && !isIndexPinched) {
            isIndexPinched = true
            indexPinchStartMs = timestampMs
        } else if (!indexPinchNow && isIndexPinched) {
            isIndexPinched = false
            if (timestampMs - indexPinchStartMs in 40L..650L && timestampMs > macroCooldownUntil) {
                commands += GestureCommand.Tap(smoothX, smoothY)
                macroCooldownUntil = timestampMs + 250L
            }
        }

        val middlePinchNow = dist(thumbTip, middleTip) / palmSize < 0.36f
        if (middlePinchNow && !isMiddlePinched && timestampMs > macroCooldownUntil) {
            isMiddlePinched = true
            commands += GestureCommand.Back
            macroCooldownUntil = timestampMs + 700L
        } else if (!middlePinchNow) {
            isMiddlePinched = false
        }

        commands += GestureCommand.MoveCursor(smoothX, smoothY, isIndexPinched)

        if (peace && !indexPinchNow && timestampMs > macroCooldownUntil) {
            if (peaceStartMs == 0L) peaceStartMs = timestampMs
            if (timestampMs - peaceStartMs >= 650L) {
                commands += GestureCommand.Home
                peaceStartMs = 0L
                macroCooldownUntil = timestampMs + 1200L
            }
        } else {
            peaceStartMs = 0L
        }

        if (fist && timestampMs > macroCooldownUntil) {
            if (fistStartMs == 0L) fistStartMs = timestampMs
            if (timestampMs - fistStartMs >= 650L) {
                commands += GestureCommand.PlayPauseMedia
                fistStartMs = 0L
                macroCooldownUntil = timestampMs + 1200L
            }
        } else {
            fistStartMs = 0L
        }

        val palmX = if (settings.mirrorX) 1f - middleMcp.x() else middleMcp.x()
        val palmY = middleMcp.y()
        if (settings.enableSwipes && prevPalmX >= 0f &&
            timestampMs > macroCooldownUntil && !isIndexPinched
        ) {
            val dtSec = ((timestampMs - prevPalmTimeMs) / 1000f).coerceAtLeast(0.016f)
            val vx = (palmX - prevPalmX) / dtSec
            val vy = (palmY - prevPalmY) / dtSec
            val threshold = 1.65f
            if (abs(vx) > threshold || abs(vy) > threshold) {
                if (abs(vx) > abs(vy)) {
                    commands += if (vx > 0) GestureCommand.SwipeRight else GestureCommand.SwipeLeft
                } else {
                    commands += if (vy > 0) GestureCommand.SwipeDown else GestureCommand.SwipeUp
                }
                macroCooldownUntil = timestampMs + 850L
            }
        }
        prevPalmX = palmX
        prevPalmY = palmY
        prevPalmTimeMs = timestampMs
        return commands
    }

    private fun isFingerExtended(lm: List<NormalizedLandmark>, tipIdx: Int, pipIdx: Int): Boolean {
        val wrist = lm[0]
        return dist(wrist, lm[tipIdx]) > dist(wrist, lm[pipIdx]) * 1.12f
    }

    private fun mapActiveBox(value: Float, sensitivity: Float): Float {
        val margin = (0.20f / sensitivity.coerceIn(0.6f, 1.8f)).coerceIn(0.05f, 0.30f)
        val span = 1f - 2f * margin
        return ((value - margin) / span).coerceIn(0f, 1f)
    }

    private fun dist(a: NormalizedLandmark, b: NormalizedLandmark): Float =
        hypot(a.x() - b.x(), a.y() - b.y())
}
