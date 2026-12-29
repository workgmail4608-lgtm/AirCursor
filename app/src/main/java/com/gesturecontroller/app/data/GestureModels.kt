package com.gesturecontroller.app.data

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ControllerMode { STANDBY, ACTIVE }

sealed class GestureCommand {
    data class MoveCursor(val normX: Float, val normY: Float, val isPinching: Boolean) : GestureCommand()
    data class Tap(val normX: Float, val normY: Float) : GestureCommand()
    data object SwipeUp : GestureCommand()
    data object SwipeDown : GestureCommand()
    data object SwipeLeft : GestureCommand()
    data object SwipeRight : GestureCommand()
    data object Back : GestureCommand()
    data object Home : GestureCommand()
    data object PlayPauseMedia : GestureCommand()
    data class ModeChanged(val mode: ControllerMode) : GestureCommand()
    data object HandLost : GestureCommand()
}

data class GestureSettings(
    val sensitivity: Float = 1.0f,
    val mirrorX: Boolean = true,
    val enableSwipes: Boolean = true
)

object GestureBus {
    private val _commands = MutableSharedFlow<GestureCommand>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val commands = _commands.asSharedFlow()

    private val _isCameraServiceRunning = MutableStateFlow(false)
    val isCameraServiceRunning = _isCameraServiceRunning.asStateFlow()

    private val _isAccessibilityRunning = MutableStateFlow(false)
    val isAccessibilityRunning = _isAccessibilityRunning.asStateFlow()

    private val _currentMode = MutableStateFlow(ControllerMode.STANDBY)
    val currentMode = _currentMode.asStateFlow()

    private val _lastActionLabel = MutableStateFlow("Waiting for hand...")
    val lastActionLabel = _lastActionLabel.asStateFlow()

    private val _settings = MutableStateFlow(GestureSettings())
    val settings = _settings.asStateFlow()

    fun emit(command: GestureCommand) {
        _commands.tryEmit(command)
        when (command) {
            is GestureCommand.ModeChanged -> {
                _currentMode.value = command.mode
                _lastActionLabel.value =
                    if (command.mode == ControllerMode.ACTIVE) "Active (Air Mouse)" else "Standby (Locked)"
            }
            is GestureCommand.Tap -> _lastActionLabel.value = "Tap"
            is GestureCommand.SwipeUp -> _lastActionLabel.value = "Swipe Up (Scroll)"
            is GestureCommand.SwipeDown -> _lastActionLabel.value = "Swipe Down (Scroll)"
            is GestureCommand.SwipeLeft -> _lastActionLabel.value = "Swipe Left"
            is GestureCommand.SwipeRight -> _lastActionLabel.value = "Swipe Right"
            is GestureCommand.Back -> _lastActionLabel.value = "System Back"
            is GestureCommand.Home -> _lastActionLabel.value = "System Home"
            is GestureCommand.PlayPauseMedia -> _lastActionLabel.value = "Play / Pause Media"
            is GestureCommand.HandLost -> _lastActionLabel.value = "Hand lost"
            else -> Unit
        }
    }

    fun setCameraServiceRunning(running: Boolean) = _isCameraServiceRunning.value.let { _isCameraServiceRunning.value = running }
    fun setAccessibilityRunning(running: Boolean) = _isAccessibilityRunning.value.let { _isAccessibilityRunning.value = running }
    fun updateSettings(transform: (GestureSettings) -> GestureSettings) {
        _settings.value = transform(_settings.value)
    }
}
