package com.example

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.example.gamepad.GamepadButton
import com.example.gamepad.GamepadState
import com.example.tv.GamepadEventTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun readAppNameString_matchesShiinaGamepad() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Shiina Gamepad", appName)
  }

  @Test
  fun translator_generatesRealKeyEventsAndMotionEvents() {
    val translator = GamepadEventTranslator()
    val prev = GamepadState()
    val next =
      GamepadState(
        buttonsMask = GamepadButton.A.bitMask or GamepadButton.START.bitMask,
        leftX = 0.6f,
        leftY = -0.4f,
        rightX = -0.25f,
        rightY = 0.8f,
        leftTrigger = 0.75f,
        rightTrigger = 0.2f,
      )

    val translated = translator.translate(prev, next, nowElapsedMs = 1000L)
    val keyCodes = translated.keyEvents.map { it.keyCode }

    assertTrue(keyCodes.contains(KeyEvent.KEYCODE_BUTTON_A))
    assertTrue(keyCodes.contains(KeyEvent.KEYCODE_BUTTON_START))
    assertTrue(keyCodes.contains(KeyEvent.KEYCODE_BUTTON_L2))
    assertTrue(translated.keyEvents.all { it.action == KeyEvent.ACTION_DOWN })
    assertTrue(translated.keyEvents.all { (it.source and InputDevice.SOURCE_GAMEPAD) != 0 })

    val motion = translated.motionEvent
    assertNotNull(motion)
    motion!!
    assertEquals(0.6f, motion.getAxisValue(MotionEvent.AXIS_X), 0.001f)
    assertEquals(-0.4f, motion.getAxisValue(MotionEvent.AXIS_Y), 0.001f)
    assertEquals(-0.25f, motion.getAxisValue(MotionEvent.AXIS_Z), 0.001f)
    assertEquals(0.8f, motion.getAxisValue(MotionEvent.AXIS_RZ), 0.001f)
    assertEquals(0.75f, motion.getAxisValue(MotionEvent.AXIS_LTRIGGER), 0.001f)
    assertEquals(0.2f, motion.getAxisValue(MotionEvent.AXIS_RTRIGGER), 0.001f)
    motion.recycle()
  }
}
