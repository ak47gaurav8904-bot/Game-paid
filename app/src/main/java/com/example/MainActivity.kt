package com.example

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gamepad.AppMode
import com.example.tv.TvReceiverBridge
import com.example.tv.TvWindowEventDispatcher
import com.example.ui.controller.ControllerSettingsDialog
import com.example.ui.controller.GamepadControllerScreen
import com.example.ui.controller.WifiConnectionDialog
import com.example.ui.theme.ShiinaGamepadTheme
import com.example.ui.tv.TvReceiverScreen

class MainActivity : ComponentActivity(), TvWindowEventDispatcher {

  private val viewModel: ShiinaGamepadViewModel by viewModels()
  @Volatile private var isWindowResumed: Boolean = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    WindowCompat.getInsetsController(window, window.decorView).apply {
      isAppearanceLightStatusBars = false
      isAppearanceLightNavigationBars = false
    }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    TvReceiverBridge.attachWindowDispatcher(this)

    setContent {
      ShiinaGamepadTheme {
        val appMode by viewModel.appMode.collectAsStateWithLifecycle()
        val gamepadState by viewModel.gamepadState.collectAsStateWithLifecycle()
        val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val wifiInfo by viewModel.wifiInfo.collectAsStateWithLifecycle()
        val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
        val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
        val discoveryError by viewModel.discoveryError.collectAsStateWithLifecycle()
        val savedIp by viewModel.savedIp.collectAsStateWithLifecycle()
        val savedPort by viewModel.savedPort.collectAsStateWithLifecycle()
        val receiverStatus by viewModel.tvReceiverStatus.collectAsStateWithLifecycle()
        val arenaState by viewModel.arenaState.collectAsStateWithLifecycle()
        val eventLogs by viewModel.tvEventLogs.collectAsStateWithLifecycle()
        val isAccessibilityEnabled by viewModel.isAccessibilityEnabled.collectAsStateWithLifecycle()
        val isBatteryOptimizationIgnored by
          viewModel.isBatteryOptimizationIgnored.collectAsStateWithLifecycle()

        var showConnectionDialog by rememberSaveable { mutableStateOf(false) }
        var showSettingsDialog by rememberSaveable { mutableStateOf(false) }
        var isLandscapeLocked by rememberSaveable { mutableStateOf(false) }

        val notificationPermissionLauncher =
          rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
          ) { _ -> }

        LaunchedEffect(appMode) {
          if (
            appMode == AppMode.TV_RECEIVER &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
          ) {
            val granted =
              ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.POST_NOTIFICATIONS,
              ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
              notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
          }
        }

        if (appMode == AppMode.TV_RECEIVER) {
          BackHandler {
            if (viewModel.isAndroidTvDevice) {
              // Keep the Foreground Service running on Android TV when backing out to launcher/games
              moveTaskToBack(true)
            } else {
              viewModel.switchMode(AppMode.CONTROLLER)
            }
          }
          TvReceiverScreen(
            wifiInfo = wifiInfo,
            receiverStatus = receiverStatus,
            arenaState = arenaState,
            eventLogs = eventLogs,
            isAccessibilityEnabled = isAccessibilityEnabled,
            isBatteryOptimizationIgnored = isBatteryOptimizationIgnored,
            onToggleServer = { viewModel.toggleTvReceiverServer() },
            onOpenAccessibilitySettings = { viewModel.openAccessibilitySettings() },
            onOpenBatteryOptimizationSettings = { viewModel.openBatteryOptimizationSettings() },
            onClearLogs = { viewModel.clearTvLogs() },
            onSwitchToController = { viewModel.switchMode(AppMode.CONTROLLER) },
          )
        } else {
          GamepadControllerScreen(
            gamepadState = gamepadState,
            telemetry = telemetry,
            settings = settings,
            isLandscapeLocked = isLandscapeLocked,
            onButtonChanged = viewModel::onButtonChanged,
            onDpadSetChanged = viewModel::onDpadSetChanged,
            onAbxySetChanged = viewModel::onAbxySetChanged,
            onLeftStickMoved = viewModel::onLeftStickMoved,
            onRightStickMoved = viewModel::onRightStickMoved,
            onLeftTriggerChanged = viewModel::onLeftTriggerChanged,
            onRightTriggerChanged = viewModel::onRightTriggerChanged,
            onOpenConnectionSheet = {
              viewModel.refreshEnvironmentStatus()
              viewModel.startWifiScan()
              showConnectionDialog = true
            },
            onOpenSettingsSheet = { showSettingsDialog = true },
            onToggleHaptics = viewModel::toggleHaptics,
            onToggleLandscapeLock = {
              val nextLock = !isLandscapeLocked
              isLandscapeLocked = nextLock
              requestedOrientation =
                if (nextLock) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            },
            onSwitchToTvReceiver = {
              if (isLandscapeLocked) {
                isLandscapeLocked = false
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
              }
              viewModel.switchMode(AppMode.TV_RECEIVER)
            },
          )

          if (showConnectionDialog) {
            BackHandler {
              viewModel.stopWifiScan()
              showConnectionDialog = false
            }
            WifiConnectionDialog(
              wifiInfo = wifiInfo,
              telemetry = telemetry,
              discoveredDevices = discoveredDevices,
              isScanning = isScanning,
              discoveryError = discoveryError,
              savedIp = savedIp,
              savedPort = savedPort,
              onStartScan = viewModel::startWifiScan,
              onConnectManual = { ip, port, name ->
                viewModel.connectToTv(ip, port, name)
              },
              onDisconnect = viewModel::disconnectFromTv,
              onDismiss = {
                viewModel.stopWifiScan()
                showConnectionDialog = false
              },
            )
          }

          if (showSettingsDialog) {
            BackHandler {
              showSettingsDialog = false
            }
            ControllerSettingsDialog(
              settings = settings,
              onSettingsChanged = viewModel::updateSettings,
              onSwitchToTvMode = {
                if (isLandscapeLocked) {
                  isLandscapeLocked = false
                  requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                viewModel.switchMode(AppMode.TV_RECEIVER)
              },
              onDismiss = { showSettingsDialog = false },
            )
          }
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    isWindowResumed = true
    TvReceiverBridge.attachWindowDispatcher(this)
    TvReceiverBridge.isTvReceiverUiVisible = (viewModel.appMode.value == AppMode.TV_RECEIVER)
    viewModel.refreshEnvironmentStatus()
  }

  override fun onPause() {
    isWindowResumed = false
    TvReceiverBridge.isTvReceiverUiVisible = false
    super.onPause()
  }

  override fun onDestroy() {
    TvReceiverBridge.detachWindowDispatcher(this)
    super.onDestroy()
  }

  override fun isWindowActiveForInput(): Boolean = isWindowResumed && !isFinishing

  override fun dispatchGamepadKeyEvent(event: KeyEvent): Boolean {
    return dispatchKeyEvent(event)
  }

  override fun dispatchGamepadMotionEvent(event: MotionEvent): Boolean {
    return dispatchGenericMotionEvent(event)
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val isVirtualGamepad =
      event.deviceId == -1 &&
        ((event.source and InputDevice.SOURCE_GAMEPAD) != 0 ||
          (event.source and InputDevice.SOURCE_DPAD) != 0)

    if (isVirtualGamepad && viewModel.appMode.value == AppMode.TV_RECEIVER) {
      viewModel.recordDispatchedWindowKeyEvent(event)
      super.dispatchKeyEvent(event)
      return true
    }
    return super.dispatchKeyEvent(event)
  }

  override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
    if (
      ev.deviceId == -1 &&
      (ev.source and InputDevice.SOURCE_JOYSTICK) != 0 &&
      viewModel.appMode.value == AppMode.TV_RECEIVER
    ) {
      viewModel.recordDispatchedWindowMotionEvent(ev)
      super.dispatchGenericMotionEvent(ev)
      return true
    }
    return super.dispatchGenericMotionEvent(ev)
  }
}
