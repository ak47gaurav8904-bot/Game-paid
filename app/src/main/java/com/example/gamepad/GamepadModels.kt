package com.example.gamepad

import android.view.KeyEvent

/** All physical buttons on the Xbox-style Shiina Gamepad, mapped to bit positions and Android KeyCodes. */
enum class GamepadButton(
  val bitIndex: Int,
  val label: String,
  val androidKeyCode: Int,
) {
  A(0, "A", KeyEvent.KEYCODE_BUTTON_A),
  B(1, "B", KeyEvent.KEYCODE_BUTTON_B),
  X(2, "X", KeyEvent.KEYCODE_BUTTON_X),
  Y(3, "Y", KeyEvent.KEYCODE_BUTTON_Y),
  L1(4, "LB", KeyEvent.KEYCODE_BUTTON_L1),
  R1(5, "RB", KeyEvent.KEYCODE_BUTTON_R1),
  SELECT(6, "VIEW", KeyEvent.KEYCODE_BUTTON_SELECT),
  START(7, "MENU", KeyEvent.KEYCODE_BUTTON_START),
  GUIDE(8, "GUIDE", KeyEvent.KEYCODE_BUTTON_MODE),
  L3(9, "L3", KeyEvent.KEYCODE_BUTTON_THUMBL),
  R3(10, "R3", KeyEvent.KEYCODE_BUTTON_THUMBR),
  DPAD_UP(11, "UP", KeyEvent.KEYCODE_DPAD_UP),
  DPAD_DOWN(12, "DOWN", KeyEvent.KEYCODE_DPAD_DOWN),
  DPAD_LEFT(13, "LEFT", KeyEvent.KEYCODE_DPAD_LEFT),
  DPAD_RIGHT(14, "RIGHT", KeyEvent.KEYCODE_DPAD_RIGHT);

  val bitMask: Int get() = 1 shl bitIndex
}

/** Complete instantaneous snapshot of all digital buttons and analog axes on the controller. */
data class GamepadState(
  val buttonsMask: Int = 0,
  val leftX: Float = 0f,
  val leftY: Float = 0f,
  val rightX: Float = 0f,
  val rightY: Float = 0f,
  val leftTrigger: Float = 0f,
  val rightTrigger: Float = 0f,
) {
  fun isPressed(button: GamepadButton): Boolean = (buttonsMask and button.bitMask) != 0

  fun withButton(button: GamepadButton, pressed: Boolean): GamepadState {
    val updated = if (pressed) buttonsMask or button.bitMask else buttonsMask and button.bitMask.inv()
    return copy(buttonsMask = updated)
  }

  fun pressedButtons(): List<GamepadButton> = GamepadButton.entries.filter { isPressed(it) }
}

data class ControllerSettings(
  val hapticsEnabled: Boolean = true,
  val stickDeadzone: Float = 0.08f,
  val showTelemetryStrip: Boolean = true,
  val autoReconnect: Boolean = true,
)

enum class AppMode {
  CONTROLLER,
  TV_RECEIVER,
}

enum class ConnectionStatus {
  DISCONNECTED,
  DISCOVERING,
  CONNECTING,
  CONNECTED,
  RECONNECTING,
}

/**
 * Honest reporting of what the TV Receiver can actually deliver on the target Android TV device.
 */
enum class TvDeliveryCapability(val code: Byte, val title: String, val detail: String) {
  IN_APP_GAMEPAD_ONLY(
    code = 0,
    title = "TV Receiver Arena Active (OS blocks cross-app raw gamepad)",
    detail = "Dispatches real KeyEvent & MotionEvent inside Shiina TV Receiver. Background service keeps Wi-Fi alive when switching apps.",
  ),
  ACCESSIBILITY_AND_ARENA(
    code = 1,
    title = "TV Accessibility Bridge + Arena Active",
    detail = "Dispatches real KeyEvent & MotionEvent inside TV Arena; Accessibility Bridge handles TV menu navigation when another app opens.",
  ),
  DELIVERY_REJECTED(
    code = 2,
    title = "Input Dispatch Rejected",
    detail = "TV window was unavailable or rejected event dispatch.",
  ),
  BACKGROUND_OS_RESTRICTED(
    code = 3,
    title = "Connected in Background (External Game Injection Blocked by Android OS)",
    detail = "Wi-Fi link stays active via Foreground Service while another app/game is open, but unrooted Android TV blocks injecting raw gamepad/analog events into third-party games.",
  ),
  BACKGROUND_ACCESSIBILITY_NAV(
    code = 4,
    title = "Connected in Background (TV Menu Navigation Only)",
    detail = "Wi-Fi link stays active via Foreground Service. Accessibility handles Back/Home/Recents/Click in TV menus, but cannot inject analog sticks or gamepad buttons into third-party games like Turbo Racing 3D.",
  );

  companion object {
    fun fromCode(code: Byte): TvDeliveryCapability =
      entries.firstOrNull { it.code == code } ?: IN_APP_GAMEPAD_ONLY
  }
}

data class DiscoveredTvDevice(
  val name: String,
  val hostAddress: String,
  val udpPort: Int,
  val discoverySource: String,
  val capability: TvDeliveryCapability = TvDeliveryCapability.IN_APP_GAMEPAD_ONLY,
  val lastSeenMs: Long = System.currentTimeMillis(),
)

data class LinkTelemetry(
  val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
  val targetName: String? = null,
  val targetIp: String? = null,
  val targetPort: Int = GamepadProtocol.GAMEPAD_UDP_PORT,
  val rttMs: Int? = null,
  val packetsSent: Long = 0L,
  val packetsAcked: Long = 0L,
  val tvDeliveryCapability: TvDeliveryCapability? = null,
  val tvDeliveredCount: Long = 0L,
  val tvBlockedCrossAppCount: Long = 0L,
  val lastError: String? = null,
)

data class TvEventLogEntry(
  val id: Long,
  val timestampLabel: String,
  val eventName: String,
  val backend: String,
  val delivered: Boolean,
  val note: String,
)
