package com.example.tv

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.example.gamepad.GamepadButton
import com.example.gamepad.GamepadState
import kotlin.math.abs

data class TranslatedGamepadEvents(
  val buttonTransitions: List<Pair<GamepadButton, Boolean>>,
  val keyEvents: List<KeyEvent>,
  val motionEvent: MotionEvent?,
)

/**
 * Translates consecutive GamepadState frames into genuine Android KeyEvent and MotionEvent objects
 * tagged with InputDevice.SOURCE_GAMEPAD / SOURCE_DPAD / SOURCE_JOYSTICK.
 */
class GamepadEventTranslator {

  private val downTimes = HashMap<Int, Long>()
  private var motionDownTime: Long = 0L

  fun translate(
    previous: GamepadState,
    current: GamepadState,
    nowElapsedMs: Long = SystemClock.uptimeMillis(),
  ): TranslatedGamepadEvents {
    val transitions = mutableListOf<Pair<GamepadButton, Boolean>>()
    val keyEvents = mutableListOf<KeyEvent>()

    for (button in GamepadButton.entries) {
      val wasPressed = previous.isPressed(button)
      val isPressed = current.isPressed(button)
      if (wasPressed != isPressed) {
        transitions += button to isPressed
        val keyCode = button.androidKeyCode
        val source =
          if (button.name.startsWith("DPAD")) {
            InputDevice.SOURCE_DPAD or InputDevice.SOURCE_GAMEPAD
          } else {
            InputDevice.SOURCE_GAMEPAD
          }

        if (isPressed) {
          downTimes[keyCode] = nowElapsedMs
          val ke = KeyEvent(nowElapsedMs, nowElapsedMs, KeyEvent.ACTION_DOWN, keyCode, 0, 0, -1, 0, 0, source)
          keyEvents += ke
        } else {
          val downAt = downTimes.remove(keyCode) ?: nowElapsedMs
          val ke = KeyEvent(downAt, nowElapsedMs, KeyEvent.ACTION_UP, keyCode, 0, 0, -1, 0, 0, source)
          keyEvents += ke
        }
      }
    }

    // Threshold analog triggers into digital KEYCODE_BUTTON_L2 / R2 as standard Android controllers do
    val prevL2 = previous.leftTrigger >= 0.5f
    val currL2 = current.leftTrigger >= 0.5f
    if (prevL2 != currL2) {
      val code = KeyEvent.KEYCODE_BUTTON_L2
      if (currL2) {
        downTimes[code] = nowElapsedMs
        keyEvents += KeyEvent(nowElapsedMs, nowElapsedMs, KeyEvent.ACTION_DOWN, code, 0, 0, -1, 0, 0, InputDevice.SOURCE_GAMEPAD)
      } else {
        val downAt = downTimes.remove(code) ?: nowElapsedMs
        keyEvents += KeyEvent(downAt, nowElapsedMs, KeyEvent.ACTION_UP, code, 0, 0, -1, 0, 0, InputDevice.SOURCE_GAMEPAD)
      }
    }

    val prevR2 = previous.rightTrigger >= 0.5f
    val currR2 = current.rightTrigger >= 0.5f
    if (prevR2 != currR2) {
      val code = KeyEvent.KEYCODE_BUTTON_R2
      if (currR2) {
        downTimes[code] = nowElapsedMs
        keyEvents += KeyEvent(nowElapsedMs, nowElapsedMs, KeyEvent.ACTION_DOWN, code, 0, 0, -1, 0, 0, InputDevice.SOURCE_GAMEPAD)
      } else {
        val downAt = downTimes.remove(code) ?: nowElapsedMs
        keyEvents += KeyEvent(downAt, nowElapsedMs, KeyEvent.ACTION_UP, code, 0, 0, -1, 0, 0, InputDevice.SOURCE_GAMEPAD)
      }
    }

    val prevHatX = hatAxis(previous.isPressed(GamepadButton.DPAD_LEFT), previous.isPressed(GamepadButton.DPAD_RIGHT))
    val prevHatY = hatAxis(previous.isPressed(GamepadButton.DPAD_UP), previous.isPressed(GamepadButton.DPAD_DOWN))
    val currHatX = hatAxis(current.isPressed(GamepadButton.DPAD_LEFT), current.isPressed(GamepadButton.DPAD_RIGHT))
    val currHatY = hatAxis(current.isPressed(GamepadButton.DPAD_UP), current.isPressed(GamepadButton.DPAD_DOWN))

    val axesChanged =
      abs(previous.leftX - current.leftX) > 0.004f ||
        abs(previous.leftY - current.leftY) > 0.004f ||
        abs(previous.rightX - current.rightX) > 0.004f ||
        abs(previous.rightY - current.rightY) > 0.004f ||
        abs(previous.leftTrigger - current.leftTrigger) > 0.004f ||
        abs(previous.rightTrigger - current.rightTrigger) > 0.004f ||
        prevHatX != currHatX ||
        prevHatY != currHatY

    val motionEvent =
      if (axesChanged) {
        if (motionDownTime == 0L) motionDownTime = nowElapsedMs
        val props =
          arrayOf(
            MotionEvent.PointerProperties().apply {
              id = 0
              toolType = MotionEvent.TOOL_TYPE_UNKNOWN
            },
          )
        val coords =
          arrayOf(
            MotionEvent.PointerCoords().apply {
              x = current.leftX
              y = current.leftY
              setAxisValue(MotionEvent.AXIS_X, current.leftX)
              setAxisValue(MotionEvent.AXIS_Y, current.leftY)
              setAxisValue(MotionEvent.AXIS_Z, current.rightX)
              setAxisValue(MotionEvent.AXIS_RZ, current.rightY)
              setAxisValue(MotionEvent.AXIS_LTRIGGER, current.leftTrigger)
              setAxisValue(MotionEvent.AXIS_RTRIGGER, current.rightTrigger)
              setAxisValue(MotionEvent.AXIS_HAT_X, currHatX)
              setAxisValue(MotionEvent.AXIS_HAT_Y, currHatY)
            },
          )
        MotionEvent.obtain(
          motionDownTime,
          nowElapsedMs,
          MotionEvent.ACTION_MOVE,
          1,
          props,
          coords,
          0,
          0,
          1f,
          1f,
          0,
          0,
          InputDevice.SOURCE_JOYSTICK,
          0,
        )
      } else {
        null
      }

    return TranslatedGamepadEvents(
      buttonTransitions = transitions,
      keyEvents = keyEvents,
      motionEvent = motionEvent,
    )
  }

  fun reset() {
    downTimes.clear()
    motionDownTime = 0L
  }

  private fun hatAxis(negative: Boolean, positive: Boolean): Float =
    when {
      negative && !positive -> -1f
      positive && !negative -> 1f
      else -> 0f
    }
}
