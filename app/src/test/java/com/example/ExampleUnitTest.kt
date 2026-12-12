package com.example

import com.example.gamepad.GamepadButton
import com.example.gamepad.GamepadProtocol
import com.example.gamepad.GamepadState
import com.example.gamepad.TvDeliveryCapability
import com.example.ui.controller.ControllerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun protocol_inputFrame_roundTrip_preservesAllButtonsAndAxes() {
    val original =
      GamepadState(
        buttonsMask =
          GamepadButton.A.bitMask or
            GamepadButton.X.bitMask or
            GamepadButton.L1.bitMask or
            GamepadButton.L3.bitMask or
            GamepadButton.GUIDE.bitMask or
            GamepadButton.DPAD_UP.bitMask,
        leftX = -0.75f,
        leftY = 0.42f,
        rightX = 0.99f,
        rightY = -0.15f,
        leftTrigger = 0.65f,
        rightTrigger = 1.0f,
      )

    val bytes = GamepadProtocol.encodeInputFrame(sequence = 42, timestampMs = 123456, state = original)
    assertEquals(GamepadProtocol.INPUT_PACKET_SIZE, bytes.size)

    val decoded = GamepadProtocol.decode(bytes) as? GamepadProtocol.Packet.InputFrame
    assertNotNull(decoded)
    decoded!!
    assertEquals(42, decoded.sequence)
    assertEquals(123456, decoded.timestampMs)
    assertEquals(original.buttonsMask, decoded.state.buttonsMask)
    assertEquals(original.leftX, decoded.state.leftX, 0.001f)
    assertEquals(original.leftY, decoded.state.leftY, 0.001f)
    assertEquals(original.rightX, decoded.state.rightX, 0.001f)
    assertEquals(original.rightY, decoded.state.rightY, 0.001f)
    assertEquals(original.leftTrigger, decoded.state.leftTrigger, 0.001f)
    assertEquals(original.rightTrigger, decoded.state.rightTrigger, 0.001f)
  }

  @Test
  fun protocol_corruptedChecksum_returnsNull() {
    val bytes = GamepadProtocol.encodeInputFrame(1, 100, GamepadState(buttonsMask = GamepadButton.B.bitMask))
    bytes[15] = (bytes[15].toInt() xor 0xFF).toByte()
    assertNull(GamepadProtocol.decode(bytes))
  }

  @Test
  fun protocol_handshakeAndDiscoveryOffer_roundTrip() {
    val hello = GamepadProtocol.encodeHello("Pixel 9 Pro", 9876)
    val decodedHello = GamepadProtocol.decode(hello) as? GamepadProtocol.Packet.Hello
    assertEquals("Pixel 9 Pro", decodedHello?.deviceName)
    assertEquals(9876, decodedHello?.timestampMs)

    val offer =
      GamepadProtocol.encodeDiscoveryOffer(
        tvName = "Living Room TV",
        udpPort = 47777,
        capability = TvDeliveryCapability.ACCESSIBILITY_AND_ARENA,
      )
    val parsedOffer = GamepadProtocol.decodeDiscoveryOffer(offer, "192.168.1.44")
    assertNotNull(parsedOffer)
    assertEquals("Living Room TV", parsedOffer?.name)
    assertEquals("192.168.1.44", parsedOffer?.hostAddress)
    assertEquals(TvDeliveryCapability.ACCESSIBILITY_AND_ARENA, parsedOffer?.capability)
  }

  @Test
  fun controllerMath_deadzoneAndCircularClamp_workAccurately() {
    val insideDeadzone = ControllerMath.computeStickAxes(dx = 4f, dy = 3f, maxRadius = 100f, deadzone = 0.08f)
    assertEquals(0f, insideDeadzone.x, 0.0001f)
    assertEquals(0f, insideDeadzone.y, 0.0001f)

    val fullRight = ControllerMath.computeStickAxes(dx = 200f, dy = 0f, maxRadius = 100f, deadzone = 0.08f)
    assertEquals(1f, fullRight.x, 0.001f)
    assertEquals(0f, fullRight.y, 0.001f)

    val diagonal = ControllerMath.computeDpadButtons(dx = 50f, dy = -50f, radius = 100f)
    assertTrue(diagonal.contains(GamepadButton.DPAD_UP))
    assertTrue(diagonal.contains(GamepadButton.DPAD_RIGHT))
    assertEquals(2, diagonal.size)
  }

  @Test
  fun wifiHelper_parseHostAndPort_extractsEmbeddedPortSafely() {
    val withPort = com.example.network.WifiNetworkHelper.parseHostAndPort(" 192.168.1.50:48000 ", 47777)
    assertEquals("192.168.1.50", withPort.host)
    assertEquals(48000, withPort.port)

    val hostOnly = com.example.network.WifiNetworkHelper.parseHostAndPort("192.168.1.50", 47777)
    assertEquals("192.168.1.50", hostOnly.host)
    assertEquals(47777, hostOnly.port)
  }
}
