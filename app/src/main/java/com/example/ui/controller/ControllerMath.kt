package com.example.ui.controller

import com.example.gamepad.GamepadButton
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

data class StickAxisOutput(
  val x: Float,
  val y: Float,
)

/**
 * Pure geometry helpers for multi-touch analog sticks, 8-way D-pad, ABXY diamond, and analog triggers.
 */
object ControllerMath {

  /**
   * Computes normalized (-1..1, -1..1) circular joystick output with radial deadzone rescaling.
   */
  fun computeStickAxes(
    dx: Float,
    dy: Float,
    maxRadius: Float,
    deadzone: Float,
  ): StickAxisOutput {
    if (maxRadius <= 0f) return StickAxisOutput(0f, 0f)
    val distance = hypot(dx, dy)
    if (distance <= 0.0001f) return StickAxisOutput(0f, 0f)

    val normMag = (distance / maxRadius).coerceIn(0f, 1f)
    val clampedDeadzone = deadzone.coerceIn(0f, 0.45f)
    if (normMag <= clampedDeadzone) {
      return StickAxisOutput(0f, 0f)
    }

    val rescaledMag = ((normMag - clampedDeadzone) / (1f - clampedDeadzone)).coerceIn(0f, 1f)
    val ux = dx / distance
    val uy = dy / distance
    return StickAxisOutput(
      x = (ux * rescaledMag).coerceIn(-1f, 1f),
      y = (uy * rescaledMag).coerceIn(-1f, 1f),
    )
  }

  /**
   * Maps a touch offset inside the D-pad dish to 0, 1, or 2 simultaneous cardinal directions (supports diagonals).
   */
  fun computeDpadButtons(
    dx: Float,
    dy: Float,
    radius: Float,
  ): Set<GamepadButton> {
    if (radius <= 0f) return emptySet()
    val distance = hypot(dx, dy)
    if (distance < radius * 0.16f) {
      return emptySet()
    }
    // Angle in degrees where 0° = Right, 90° = Down, -90° = Up, +/-180° = Left
    val deg = atan2(dy.toDouble(), dx.toDouble()) * (180.0 / PI)
    val result = mutableSetOf<GamepadButton>()

    // 8-sector angular thresholds (22.5° / 67.5° boundaries)
    if (deg in -157.5..-22.5) result += GamepadButton.DPAD_UP
    if (deg in 22.5..157.5) result += GamepadButton.DPAD_DOWN
    if (deg in -67.5..67.5) result += GamepadButton.DPAD_RIGHT
    if (deg <= -112.5 || deg >= 112.5) result += GamepadButton.DPAD_LEFT
    return result
  }

  /**
   * Computes analog trigger pull (0f..1f) from touch Y coordinate within trigger height.
   * Tapping the lower/main trigger body engages full pull; sliding vertically modulates smoothly.
   */
  fun computeAnalogTriggerValue(
    localY: Float,
    height: Float,
  ): Float {
    if (height <= 0f) return 1f
    val ratio = (localY / height).coerceIn(0f, 1f)
    // Top 15% starts at 0.25 pull, smoothly ramping to 1.00 by 82% of trigger travel
    return (0.2f + (ratio / 0.82f) * 0.8f).coerceIn(0.2f, 1f)
  }
}
