package com.example.tv

import android.view.KeyEvent
import android.view.MotionEvent
import com.example.gamepad.GamepadState
import com.example.gamepad.TvEventLogEntry
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-scoped bridge between the persistent [ShiinaTvReceiverService] and the UI layer
 * ([MainActivity] / [ShiinaGamepadViewModel]).
 *
 * The UDP server lifecycle is owned strictly by [ShiinaTvReceiverService], NOT by the Activity or
 * ViewModel, so launching another app or game (such as Turbo Racing 3D) never stops the server.
 */
object TvReceiverBridge {

  private val windowDispatcherRef = AtomicReference<TvWindowEventDispatcher?>(null)
  @Volatile var isTvReceiverUiVisible: Boolean = false

  private val _receiverStatus = MutableStateFlow(TvReceiverStatus())
  val receiverStatus: StateFlow<TvReceiverStatus> = _receiverStatus.asStateFlow()

  private val _receivedGamepadState = MutableStateFlow(GamepadState())
  val receivedGamepadState: StateFlow<GamepadState> = _receivedGamepadState.asStateFlow()

  private val _eventLogs = MutableStateFlow<List<TvEventLogEntry>>(emptyList())
  val eventLogs: StateFlow<List<TvEventLogEntry>> = _eventLogs.asStateFlow()

  private val clearLogsCallback = AtomicReference<(() -> Unit)?>(null)

  val windowDispatcher: TvWindowEventDispatcher =
    object : TvWindowEventDispatcher {
      override fun isWindowActiveForInput(): Boolean =
        isTvReceiverUiVisible && (windowDispatcherRef.get()?.isWindowActiveForInput() == true)

      override fun dispatchGamepadKeyEvent(event: KeyEvent): Boolean =
        windowDispatcherRef.get()?.dispatchGamepadKeyEvent(event) ?: false

      override fun dispatchGamepadMotionEvent(event: MotionEvent): Boolean =
        windowDispatcherRef.get()?.dispatchGamepadMotionEvent(event) ?: false
    }

  fun attachWindowDispatcher(dispatcher: TvWindowEventDispatcher?) {
    windowDispatcherRef.set(dispatcher)
  }

  fun detachWindowDispatcher(dispatcher: TvWindowEventDispatcher) {
    windowDispatcherRef.compareAndSet(dispatcher, null)
  }

  internal fun publishStatus(status: TvReceiverStatus) {
    _receiverStatus.value = status
  }

  internal fun publishGamepadState(state: GamepadState) {
    _receivedGamepadState.value = state
  }

  internal fun publishEventLogs(logs: List<TvEventLogEntry>) {
    _eventLogs.value = logs
  }

  internal fun registerClearLogsHandler(handler: (() -> Unit)?) {
    clearLogsCallback.set(handler)
  }

  fun clearLogs() {
    clearLogsCallback.get()?.invoke() ?: run { _eventLogs.value = emptyList() }
  }
}
