package com.example.recording

import com.example.model.CallDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveRecorderState(
  val activeRecording: Boolean = false,
  val monitorActive: Boolean = false,
  val elapsedSeconds: Long = 0L,
  val amplitude: Float = 0f,
  val phoneNumber: String = "",
  val contactName: String = "",
  val callDirection: CallDirection = CallDirection.MANUAL,
  val statusMessage: String? = null,
)

object RecorderStateHolder {
  private val _state = MutableStateFlow(LiveRecorderState())
  val state: StateFlow<LiveRecorderState> = _state.asStateFlow()

  fun setMonitorActive(active: Boolean) {
    _state.update { it.copy(monitorActive = active) }
  }

  fun onStarted(phoneNumber: String, contactName: String, direction: CallDirection) {
    _state.update {
      LiveRecorderState(
        activeRecording = true,
        monitorActive = it.monitorActive,
        elapsedSeconds = 0L,
        amplitude = 0.08f,
        phoneNumber = phoneNumber,
        contactName = contactName,
        callDirection = direction,
        statusMessage = null,
      )
    }
  }

  fun onTick(elapsedSeconds: Long, normalizedAmplitude: Float) {
    _state.update {
      it.copy(
        elapsedSeconds = elapsedSeconds,
        amplitude = normalizedAmplitude.coerceIn(0.05f, 1f),
      )
    }
  }

  fun onStopped(message: String? = null) {
    _state.update {
      LiveRecorderState(
        activeRecording = false,
        monitorActive = it.monitorActive,
        statusMessage = message,
      )
    }
  }

  fun clearMessage() {
    _state.update { it.copy(statusMessage = null) }
  }
}
