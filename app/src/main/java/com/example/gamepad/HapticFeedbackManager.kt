package com.example.gamepad

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Provides crisp low-latency mechanical switch haptics for buttons, triggers, and joystick clicks.
 */
class HapticFeedbackManager(context: Context) {

  private val vibrator: Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      manager?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

  fun pulseButtonDown(enabled: Boolean, strong: Boolean = false) {
    if (!enabled) return
    val vib = vibrator ?: return
    if (!vib.hasVibrator()) return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val effect =
          if (strong) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
          } else {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
          }
        vib.vibrate(effect)
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vib.vibrate(VibrationEffect.createOneShot(if (strong) 18L else 10L, if (strong) 190 else 130))
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(if (strong) 16L else 9L)
      }
    } catch (_: SecurityException) {
      // Ignore if device restricts vibration
    }
  }

  fun pulseTick(enabled: Boolean) {
    if (!enabled) return
    val vib = vibrator ?: return
    if (!vib.hasVibrator()) return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vib.vibrate(VibrationEffect.createOneShot(6L, 80))
      } else {
        @Suppress("DEPRECATION")
        vib.vibrate(6L)
      }
    } catch (_: SecurityException) {
      // Ignore
    }
  }
}
