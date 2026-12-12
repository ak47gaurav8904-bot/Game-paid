package com.example

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.gamepad.AppMode
import com.example.gamepad.ControllerSettings
import com.example.gamepad.DiscoveredTvDevice
import com.example.gamepad.GamepadButton
import com.example.gamepad.GamepadProtocol
import com.example.gamepad.GamepadState
import com.example.gamepad.HapticFeedbackManager
import com.example.gamepad.LinkTelemetry
import com.example.gamepad.TvEventLogEntry
import com.example.network.LocalWifiInfo
import com.example.network.WifiGamepadClient
import com.example.network.WifiNetworkHelper
import com.example.network.WifiTvDiscovery
import com.example.tv.ShiinaGamepadAccessibilityService
import com.example.tv.TvReceiverStatus
import com.example.tv.TvWindowEventDispatcher
import com.example.tv.WifiTvReceiverServer
import com.example.ui.tv.DispatchedArenaState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ShiinaGamepadViewModel(application: Application) : AndroidViewModel(application) {

  private val prefs = application.getSharedPreferences("shiina_gamepad_prefs", Context.MODE_PRIVATE)
  private val haptics = HapticFeedbackManager(application)
  private val discovery = WifiTvDiscovery(application, viewModelScope)
  private val gamepadClient = WifiGamepadClient(viewModelScope)

  private var windowDispatcherBridge: TvWindowEventDispatcher? = null
  private val tvServer =
    WifiTvReceiverServer(
      context = application,
      scope = viewModelScope,
      windowDispatcher =
        object : TvWindowEventDispatcher {
          override fun isWindowActiveForInput(): Boolean =
            _appMode.value == AppMode.TV_RECEIVER &&
              (windowDispatcherBridge?.isWindowActiveForInput() == true)

          override fun dispatchGamepadKeyEvent(event: KeyEvent): Boolean =
            windowDispatcherBridge?.dispatchGamepadKeyEvent(event) ?: false

          override fun dispatchGamepadMotionEvent(event: MotionEvent): Boolean =
            windowDispatcherBridge?.dispatchGamepadMotionEvent(event) ?: false
        },
    )

  private val isAndroidTvDevice: Boolean = run {
    val uiModeManager = application.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
  }

  private val _appMode =
    MutableStateFlow(if (isAndroidTvDevice) AppMode.TV_RECEIVER else AppMode.CONTROLLER)
  val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

  private val _gamepadState = MutableStateFlow(GamepadState())
  val gamepadState: StateFlow<GamepadState> = _gamepadState.asStateFlow()

  private val _settings =
    MutableStateFlow(
      ControllerSettings(
        hapticsEnabled = prefs.getBoolean("haptics", true),
        stickDeadzone = prefs.getFloat("deadzone", 0.08f),
        showTelemetryStrip = prefs.getBoolean("telemetry", true),
        autoReconnect = prefs.getBoolean("auto_reconnect", true),
      ),
    )
  val settings: StateFlow<ControllerSettings> = _settings.asStateFlow()

  private val _wifiInfo = MutableStateFlow(WifiNetworkHelper.inspectLocalWifi(application))
  val wifiInfo: StateFlow<LocalWifiInfo> = _wifiInfo.asStateFlow()

  private val _savedIp = MutableStateFlow(prefs.getString("last_ip", "") ?: "")
  val savedIp: StateFlow<String> = _savedIp.asStateFlow()

  private val _savedPort =
    MutableStateFlow(prefs.getInt("last_port", GamepadProtocol.GAMEPAD_UDP_PORT))
  val savedPort: StateFlow<Int> = _savedPort.asStateFlow()

  private val _arenaState = MutableStateFlow(DispatchedArenaState())
  val arenaState: StateFlow<DispatchedArenaState> = _arenaState.asStateFlow()

  val telemetry: StateFlow<LinkTelemetry> = gamepadClient.telemetry
  val discoveredDevices: StateFlow<List<DiscoveredTvDevice>> = discovery.discoveredDevices
  val isScanning: StateFlow<Boolean> = discovery.isScanning
  val tvReceiverStatus: StateFlow<TvReceiverStatus> = tvServer.receiverStatus
  val tvEventLogs: StateFlow<List<TvEventLogEntry>> = tvServer.eventLogs
  val isAccessibilityEnabled: StateFlow<Boolean> = ShiinaGamepadAccessibilityService.isServiceConnected

  private var prevLeftTriggerHigh = false
  private var prevRightTriggerHigh = false

  init {
    gamepadClient.setAutoReconnect(_settings.value.autoReconnect)
    if (_appMode.value == AppMode.TV_RECEIVER) {
      tvServer.start()
    }
  }

  fun attachWindowDispatcher(dispatcher: TvWindowEventDispatcher?) {
    windowDispatcherBridge = dispatcher
  }

  fun refreshWifiInfo() {
    _wifiInfo.value = WifiNetworkHelper.inspectLocalWifi(getApplication())
  }

  fun switchMode(mode: AppMode) {
    if (_appMode.value == mode) return
    _appMode.value = mode
    refreshWifiInfo()
    if (mode == AppMode.TV_RECEIVER) {
      discovery.stopDiscovery()
      gamepadClient.disconnect()
      _arenaState.value = DispatchedArenaState()
      tvServer.start()
    } else {
      tvServer.stop()
      _arenaState.value = DispatchedArenaState()
    }
  }

  fun startWifiScan() {
    refreshWifiInfo()
    discovery.startDiscovery()
  }

  fun stopWifiScan() {
    discovery.stopDiscovery()
  }

  fun connectToTv(ip: String, port: Int, name: String?) {
    val cleanIp = ip.trim()
    if (cleanIp.isNotEmpty()) {
      prefs.edit().putString("last_ip", cleanIp).putInt("last_port", port).apply()
      _savedIp.value = cleanIp
      _savedPort.value = port
    }
    discovery.stopDiscovery()
    gamepadClient.connect(hostIp = cleanIp, port = port, displayName = name)
  }

  fun disconnectFromTv() {
    gamepadClient.disconnect()
  }

  fun updateSettings(updated: ControllerSettings) {
    _settings.value = updated
    gamepadClient.setAutoReconnect(updated.autoReconnect)
    prefs
      .edit()
      .putBoolean("haptics", updated.hapticsEnabled)
      .putFloat("deadzone", updated.stickDeadzone)
      .putBoolean("telemetry", updated.showTelemetryStrip)
      .putBoolean("auto_reconnect", updated.autoReconnect)
      .apply()
  }

  fun toggleHaptics() {
    val next = !_settings.value.hapticsEnabled
    updateSettings(_settings.value.copy(hapticsEnabled = next))
    if (next) haptics.pulseButtonDown(true)
  }

  fun onButtonChanged(button: GamepadButton, pressed: Boolean) {
    val current = _gamepadState.value
    if (current.isPressed(button) == pressed) return
    if (pressed) {
      val strong =
        button == GamepadButton.L3 ||
          button == GamepadButton.R3 ||
          button == GamepadButton.GUIDE
      haptics.pulseButtonDown(_settings.value.hapticsEnabled, strong = strong)
    }
    val next = current.withButton(button, pressed)
    _gamepadState.value = next
    gamepadClient.publishState(next)
  }

  fun onDpadSetChanged(activeDirections: Set<GamepadButton>) {
    val dpadButtons =
      listOf(
        GamepadButton.DPAD_UP,
        GamepadButton.DPAD_DOWN,
        GamepadButton.DPAD_LEFT,
        GamepadButton.DPAD_RIGHT,
      )
    var next = _gamepadState.value
    var newlyPressed = false
    for (btn in dpadButtons) {
      val want = activeDirections.contains(btn)
      if (!next.isPressed(btn) && want) newlyPressed = true
      next = next.withButton(btn, want)
    }
    if (next != _gamepadState.value) {
      if (newlyPressed) haptics.pulseTick(_settings.value.hapticsEnabled)
      _gamepadState.value = next
      gamepadClient.publishState(next)
    }
  }

  fun onAbxySetChanged(activeFaceButtons: Set<GamepadButton>) {
    val abxyButtons =
      listOf(GamepadButton.A, GamepadButton.B, GamepadButton.X, GamepadButton.Y)
    var next = _gamepadState.value
    var newlyPressed = false
    for (btn in abxyButtons) {
      val want = activeFaceButtons.contains(btn)
      if (!next.isPressed(btn) && want) newlyPressed = true
      next = next.withButton(btn, want)
    }
    if (next != _gamepadState.value) {
      if (newlyPressed) haptics.pulseButtonDown(_settings.value.hapticsEnabled)
      _gamepadState.value = next
      gamepadClient.publishState(next)
    }
  }

  fun onLeftStickMoved(x: Float, y: Float) {
    val next = _gamepadState.value.copy(leftX = x, leftY = y)
    if (next != _gamepadState.value) {
      _gamepadState.value = next
      gamepadClient.publishState(next)
    }
  }

  fun onRightStickMoved(x: Float, y: Float) {
    val next = _gamepadState.value.copy(rightX = x, rightY = y)
    if (next != _gamepadState.value) {
      _gamepadState.value = next
      gamepadClient.publishState(next)
    }
  }

  fun onLeftTriggerChanged(value: Float) {
    val clamped = value.coerceIn(0f, 1f)
    val high = clamped >= 0.5f
    if (high && !prevLeftTriggerHigh) {
      haptics.pulseButtonDown(_settings.value.hapticsEnabled)
    }
    prevLeftTriggerHigh = high
    val next = _gamepadState.value.copy(leftTrigger = clamped)
    if (next != _gamepadState.value) {
      _gamepadState.value = next
      gamepadClient.publishState(next)
    }
  }

  fun onRightTriggerChanged(value: Float) {
    val clamped = value.coerceIn(0f, 1f)
    val high = clamped >= 0.5f
    if (high && !prevRightTriggerHigh) {
      haptics.pulseButtonDown(_settings.value.hapticsEnabled)
    }
    prevRightTriggerHigh = high
    val next = _gamepadState.value.copy(rightTrigger = clamped)
    if (next != _gamepadState.value) {
      _gamepadState.value = next
      gamepadClient.publishState(next)
    }
  }

  fun toggleTvReceiverServer() {
    if (tvServer.receiverStatus.value.isRunning) {
      tvServer.stop()
    } else {
      refreshWifiInfo()
      tvServer.start()
    }
  }

  fun clearTvLogs() {
    tvServer.clearLogs()
  }

  fun openAccessibilitySettings() {
    ShiinaGamepadAccessibilityService.openAccessibilitySettings(getApplication())
  }

  /** Called ONLY when a real KeyEvent finishes traversing MainActivity's Window dispatch. */
  fun recordDispatchedWindowKeyEvent(event: KeyEvent) {
    val current = _arenaState.value
    val updatedCodes =
      if (event.action == KeyEvent.ACTION_DOWN) {
        current.activeKeyCodes + event.keyCode
      } else {
        current.activeKeyCodes - event.keyCode
      }
    _arenaState.value =
      current.copy(
        activeKeyCodes = updatedCodes,
        totalWindowKeyEvents = current.totalWindowKeyEvents + 1L,
      )
  }

  /** Called ONLY when a real MotionEvent traverses MainActivity's Window dispatch. */
  fun recordDispatchedWindowMotionEvent(event: MotionEvent) {
    if ((event.source and InputDevice.SOURCE_JOYSTICK) == 0) return
    val current = _arenaState.value
    _arenaState.value =
      current.copy(
        axisX = event.getAxisValue(MotionEvent.AXIS_X),
        axisY = event.getAxisValue(MotionEvent.AXIS_Y),
        axisZ = event.getAxisValue(MotionEvent.AXIS_Z),
        axisRz = event.getAxisValue(MotionEvent.AXIS_RZ),
        leftTrigger = event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
        rightTrigger = event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
        totalWindowMotionEvents = current.totalWindowMotionEvents + 1L,
      )
  }

  override fun onCleared() {
    super.onCleared()
    discovery.stopDiscovery()
    gamepadClient.disconnect()
    tvServer.stop()
  }
}
