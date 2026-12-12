package com.example.gamepad

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Compact, zero-allocation-friendly binary UDP protocol for low-latency Wi-Fi gamepad streaming.
 *
 * Ports:
 * - UDP 47777: Real-time controller input frames & TV telemetry ACKs
 * - UDP 47778: Local subnet broadcast discovery fallback alongside NsdManager (_shiinapad._udp.)
 */
object GamepadProtocol {
  const val GAMEPAD_UDP_PORT = 47777
  const val DISCOVERY_UDP_PORT = 47778
  const val NSD_SERVICE_TYPE = "_shiinapad._udp."
  const val NSD_SERVICE_NAME_PREFIX = "ShiinaTV-"

  const val DISCOVERY_QUERY = "SHIINA_DISCOVER_V1"
  const val DISCOVERY_OFFER_PREFIX = "SHIINA_TV_OFFER_V1|"

  private const val MAGIC_0: Byte = 0x53 // 'S'
  private const val MAGIC_1: Byte = 0x48 // 'H'
  private const val MAGIC_2: Byte = 0x49 // 'I'
  private const val MAGIC_3: Byte = 0x4E // 'N'
  private const val PROTOCOL_VERSION: Byte = 0x01

  const val TYPE_INPUT_STATE: Byte = 0x01
  const val TYPE_HELLO: Byte = 0x02
  const val TYPE_WELCOME_ACK: Byte = 0x03
  const val TYPE_TELEMETRY_ACK: Byte = 0x04
  const val TYPE_BYE: Byte = 0x05

  const val INPUT_PACKET_SIZE = 32
  const val TELEMETRY_ACK_SIZE = 26

  sealed interface Packet {
    data class InputFrame(
      val sequence: Int,
      val timestampMs: Int,
      val state: GamepadState,
    ) : Packet

    data class Hello(
      val deviceName: String,
      val timestampMs: Int,
    ) : Packet

    data class WelcomeAck(
      val tvName: String,
      val capability: TvDeliveryCapability,
      val timestampMs: Int,
    ) : Packet

    data class TelemetryAck(
      val lastSequence: Int,
      val echoTimestampMs: Int,
      val capability: TvDeliveryCapability,
      val deliveredCount: Int,
      val blockedCrossAppCount: Int,
    ) : Packet

    data object Bye : Packet
  }

  fun encodeInputFrame(
    sequence: Int,
    timestampMs: Int,
    state: GamepadState,
  ): ByteArray {
    val buffer = ByteBuffer.allocate(INPUT_PACKET_SIZE).order(ByteOrder.BIG_ENDIAN)
    buffer.put(MAGIC_0)
    buffer.put(MAGIC_1)
    buffer.put(MAGIC_2)
    buffer.put(MAGIC_3)
    buffer.put(PROTOCOL_VERSION)
    buffer.put(TYPE_INPUT_STATE)
    buffer.putInt(sequence)
    buffer.putInt(timestampMs)
    buffer.putShort(state.buttonsMask.toShort())
    buffer.putShort(encodeSignedAxis(state.leftX))
    buffer.putShort(encodeSignedAxis(state.leftY))
    buffer.putShort(encodeSignedAxis(state.rightX))
    buffer.putShort(encodeSignedAxis(state.rightY))
    buffer.putShort(encodeTriggerAxis(state.leftTrigger))
    buffer.putShort(encodeTriggerAxis(state.rightTrigger))
    buffer.putInt(computeChecksum(buffer.array(), 0, 28))
    return buffer.array()
  }

  fun encodeHello(deviceName: String, timestampMs: Int): ByteArray {
    val nameBytes = deviceName.take(36).toByteArray(Charsets.UTF_8)
    val buffer = ByteBuffer.allocate(12 + nameBytes.size).order(ByteOrder.BIG_ENDIAN)
    writeHeader(buffer, TYPE_HELLO)
    buffer.putInt(timestampMs)
    buffer.putShort(nameBytes.size.toShort())
    buffer.put(nameBytes)
    return buffer.array()
  }

  fun encodeWelcomeAck(
    tvName: String,
    capability: TvDeliveryCapability,
    timestampMs: Int,
  ): ByteArray {
    val nameBytes = tvName.take(36).toByteArray(Charsets.UTF_8)
    val buffer = ByteBuffer.allocate(13 + nameBytes.size).order(ByteOrder.BIG_ENDIAN)
    writeHeader(buffer, TYPE_WELCOME_ACK)
    buffer.put(capability.code)
    buffer.putInt(timestampMs)
    buffer.putShort(nameBytes.size.toShort())
    buffer.put(nameBytes)
    return buffer.array()
  }

  fun encodeTelemetryAck(
    lastSequence: Int,
    echoTimestampMs: Int,
    capability: TvDeliveryCapability,
    deliveredCount: Int,
    blockedCrossAppCount: Int,
  ): ByteArray {
    val buffer = ByteBuffer.allocate(TELEMETRY_ACK_SIZE).order(ByteOrder.BIG_ENDIAN)
    writeHeader(buffer, TYPE_TELEMETRY_ACK)
    buffer.putInt(lastSequence)
    buffer.putInt(echoTimestampMs)
    buffer.put(capability.code)
    buffer.putInt(deliveredCount)
    buffer.putInt(blockedCrossAppCount)
    buffer.put(0) // reserved
    return buffer.array()
  }

  fun encodeBye(): ByteArray {
    val buffer = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
    writeHeader(buffer, TYPE_BYE)
    return buffer.array()
  }

  fun decode(bytes: ByteArray, length: Int = bytes.size): Packet? {
    if (length < 6) return null
    if (
      bytes[0] != MAGIC_0 ||
      bytes[1] != MAGIC_1 ||
      bytes[2] != MAGIC_2 ||
      bytes[3] != MAGIC_3 ||
      bytes[4] != PROTOCOL_VERSION
    ) {
      return null
    }

    val buffer = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.BIG_ENDIAN)
    buffer.position(5)
    return when (buffer.get()) {
      TYPE_INPUT_STATE -> {
        if (length < INPUT_PACKET_SIZE) return null
        val seq = buffer.getInt()
        val ts = buffer.getInt()
        val mask = buffer.getShort().toInt() and 0xFFFF
        val lx = decodeSignedAxis(buffer.getShort())
        val ly = decodeSignedAxis(buffer.getShort())
        val rx = decodeSignedAxis(buffer.getShort())
        val ry = decodeSignedAxis(buffer.getShort())
        val lt = decodeTriggerAxis(buffer.getShort())
        val rt = decodeTriggerAxis(buffer.getShort())
        val checksum = buffer.getInt()
        if (checksum != computeChecksum(bytes, 0, 28)) return null
        Packet.InputFrame(
          sequence = seq,
          timestampMs = ts,
          state = GamepadState(
            buttonsMask = mask,
            leftX = lx,
            leftY = ly,
            rightX = rx,
            rightY = ry,
            leftTrigger = lt,
            rightTrigger = rt,
          ),
        )
      }
      TYPE_HELLO -> {
        if (length < 12) return null
        val ts = buffer.getInt()
        val nameLen = (buffer.getShort().toInt() and 0xFFFF).coerceAtMost(length - 12)
        val nameBytes = ByteArray(nameLen)
        buffer.get(nameBytes)
        Packet.Hello(
          deviceName = nameBytes.toString(Charsets.UTF_8),
          timestampMs = ts,
        )
      }
      TYPE_WELCOME_ACK -> {
        if (length < 13) return null
        val cap = TvDeliveryCapability.fromCode(buffer.get())
        val ts = buffer.getInt()
        val nameLen = (buffer.getShort().toInt() and 0xFFFF).coerceAtMost(length - 13)
        val nameBytes = ByteArray(nameLen)
        buffer.get(nameBytes)
        Packet.WelcomeAck(
          tvName = nameBytes.toString(Charsets.UTF_8),
          capability = cap,
          timestampMs = ts,
        )
      }
      TYPE_TELEMETRY_ACK -> {
        if (length < TELEMETRY_ACK_SIZE) return null
        val lastSeq = buffer.getInt()
        val echoTs = buffer.getInt()
        val cap = TvDeliveryCapability.fromCode(buffer.get())
        val delivered = buffer.getInt()
        val blocked = buffer.getInt()
        Packet.TelemetryAck(
          lastSequence = lastSeq,
          echoTimestampMs = echoTs,
          capability = cap,
          deliveredCount = delivered,
          blockedCrossAppCount = blocked,
        )
      }
      TYPE_BYE -> Packet.Bye
      else -> null
    }
  }

  fun encodeDiscoveryOffer(
    tvName: String,
    udpPort: Int,
    capability: TvDeliveryCapability,
  ): String {
    val cleanName = tvName.replace("|", " ").trim().ifEmpty { "Android TV" }
    return "$DISCOVERY_OFFER_PREFIX$cleanName|$udpPort|${capability.code}"
  }

  fun decodeDiscoveryOffer(payload: String, senderIp: String): DiscoveredTvDevice? {
    if (!payload.startsWith(DISCOVERY_OFFER_PREFIX)) return null
    val parts = payload.removePrefix(DISCOVERY_OFFER_PREFIX).split("|")
    if (parts.size < 3) return null
    val name = parts[0].ifBlank { "Android TV" }
    val port = parts[1].toIntOrNull() ?: GAMEPAD_UDP_PORT
    val capCode = parts[2].toByteOrNull() ?: 0
    return DiscoveredTvDevice(
      name = name,
      hostAddress = senderIp,
      udpPort = port,
      discoverySource = "UDP LAN",
      capability = TvDeliveryCapability.fromCode(capCode),
    )
  }

  private fun writeHeader(buffer: ByteBuffer, packetType: Byte) {
    buffer.put(MAGIC_0)
    buffer.put(MAGIC_1)
    buffer.put(MAGIC_2)
    buffer.put(MAGIC_3)
    buffer.put(PROTOCOL_VERSION)
    buffer.put(packetType)
  }

  internal fun encodeSignedAxis(value: Float): Short {
    val clamped = value.coerceIn(-1f, 1f)
    return (clamped * 32767f).roundToInt().toShort()
  }

  internal fun decodeSignedAxis(raw: Short): Float {
    return (raw.toFloat() / 32767f).coerceIn(-1f, 1f)
  }

  internal fun encodeTriggerAxis(value: Float): Short {
    val clamped = value.coerceIn(0f, 1f)
    return (clamped * 32767f).roundToInt().toShort()
  }

  internal fun decodeTriggerAxis(raw: Short): Float {
    return (raw.toFloat() / 32767f).coerceIn(0f, 1f)
  }

  private fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
    var hash = 0x811C9DC5.toInt()
    for (i in offset until (offset + length)) {
      hash = hash xor (data[i].toInt() and 0xFF)
      hash *= 0x01000193
    }
    return hash
  }
}
