package com.example.network

import android.os.Build
import android.os.SystemClock
import com.example.gamepad.ConnectionStatus
import com.example.gamepad.GamepadProtocol
import com.example.gamepad.GamepadState
import com.example.gamepad.LinkTelemetry
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Real low-latency UDP controller client running on Dispatchers.IO.
 * Sends immediate state frames on touch changes + 30Hz keepalives, measures Wi-Fi RTT from TV ACKs,
 * and handles disconnects & automatic reconnection cleanly.
 */
class WifiGamepadClient(
  private val scope: CoroutineScope,
) {
  private val _telemetry = MutableStateFlow(LinkTelemetry())
  val telemetry: StateFlow<LinkTelemetry> = _telemetry.asStateFlow()

  private val latestState = AtomicReference(GamepadState())
  private val sequenceCounter = AtomicInteger(0)
  private val connectionGeneration = java.util.concurrent.atomic.AtomicLong(0L)

  @Volatile private var socket: DatagramSocket? = null
  @Volatile private var targetAddress: InetAddress? = null
  @Volatile private var targetPort: Int = GamepadProtocol.GAMEPAD_UDP_PORT
  @Volatile private var lastAckElapsedMs: Long = 0L
  @Volatile private var autoReconnectEnabled: Boolean = true
  @Volatile private var manualDisconnectRequested: Boolean = false

  private var receiverJob: Job? = null
  private var keepaliveJob: Job? = null

  private val deviceLabel: String =
    "${Build.MANUFACTURER.orEmpty().trim()} ${Build.MODEL.orEmpty().trim()}".trim().ifEmpty {
      "Shiina Phone"
    }

  fun setAutoReconnect(enabled: Boolean) {
    autoReconnectEnabled = enabled
  }

  fun connect(
    hostIp: String,
    port: Int = GamepadProtocol.GAMEPAD_UDP_PORT,
    displayName: String? = null,
  ) {
    val gen = connectionGeneration.incrementAndGet()
    disconnectInternal(sendBye = true, clearError = true)
    val parsed = WifiNetworkHelper.parseHostAndPort(hostIp, port)
    val cleanIp = parsed.host
    val resolvedPort = parsed.port
    if (cleanIp.isEmpty()) {
      _telemetry.value =
        LinkTelemetry(
          status = ConnectionStatus.DISCONNECTED,
          lastError = "Enter a valid TV Wi-Fi IP address (for example 192.168.1.50).",
        )
      return
    }

    manualDisconnectRequested = false
    sequenceCounter.set(0)

    _telemetry.value =
      LinkTelemetry(
        status = ConnectionStatus.CONNECTING,
        targetName = displayName ?: cleanIp,
        targetIp = cleanIp,
        targetPort = resolvedPort,
      )

    scope.launch(Dispatchers.IO) {
      try {
        val resolved = InetAddress.getByName(cleanIp)
        if (connectionGeneration.get() != gen) return@launch
        val udpSocket =
          DatagramSocket(null).apply {
            reuseAddress = true
            soTimeout = 250
            bind(InetSocketAddress(0))
          }
        if (connectionGeneration.get() != gen) {
          try {
            udpSocket.close()
          } catch (_: Exception) {}
          return@launch
        }
        targetAddress = resolved
        targetPort = resolvedPort
        socket = udpSocket
        lastAckElapsedMs = SystemClock.elapsedRealtime()

        startReceiveLoop(udpSocket)
        startKeepaliveLoop()

        // Send initial HELLO handshake burst
        sendHelloPacket()
      } catch (e: Exception) {
        if (connectionGeneration.get() != gen) return@launch
        _telemetry.value =
          LinkTelemetry(
            status = ConnectionStatus.DISCONNECTED,
            targetName = displayName ?: cleanIp,
            targetIp = cleanIp,
            targetPort = resolvedPort,
            lastError = e.message ?: "Failed to open Wi-Fi UDP socket to $cleanIp:$resolvedPort",
          )
        disconnectInternal(sendBye = false, clearError = false)
      }
    }
  }

  fun disconnect() {
    connectionGeneration.incrementAndGet()
    manualDisconnectRequested = true
    disconnectInternal(sendBye = true, clearError = true)
    _telemetry.value = LinkTelemetry(status = ConnectionStatus.DISCONNECTED)
  }

  fun publishState(state: GamepadState) {
    latestState.set(state)
    val udp = socket ?: return
    val addr = targetAddress ?: return
    val currentStatus = _telemetry.value.status
    if (currentStatus != ConnectionStatus.CONNECTED && currentStatus != ConnectionStatus.CONNECTING) {
      return
    }
    scope.launch(Dispatchers.IO) {
      sendInputFrame(udp, addr, targetPort, state)
    }
  }

  private fun sendHelloPacket() {
    val udp = socket ?: return
    val addr = targetAddress ?: return
    try {
      val now = (SystemClock.elapsedRealtime() and 0x7FFFFFFFL).toInt()
      val bytes = GamepadProtocol.encodeHello(deviceLabel, now)
      udp.send(DatagramPacket(bytes, bytes.size, addr, targetPort))
    } catch (_: Exception) {
      // Handled by keepalive / timeout monitor
    }
  }

  private fun sendInputFrame(
    udp: DatagramSocket,
    addr: InetAddress,
    port: Int,
    state: GamepadState,
  ) {
    try {
      val seq = sequenceCounter.incrementAndGet()
      val ts = (SystemClock.elapsedRealtime() and 0x7FFFFFFFL).toInt()
      val bytes = GamepadProtocol.encodeInputFrame(seq, ts, state)
      udp.send(DatagramPacket(bytes, bytes.size, addr, port))
      val prev = _telemetry.value
      _telemetry.value = prev.copy(packetsSent = prev.packetsSent + 1L)
    } catch (e: Exception) {
      if (!manualDisconnectRequested) {
        _telemetry.value =
          _telemetry.value.copy(
            status = if (autoReconnectEnabled) ConnectionStatus.RECONNECTING else ConnectionStatus.DISCONNECTED,
            lastError = e.message ?: "Wi-Fi send error",
          )
      }
    }
  }

  private fun startReceiveLoop(udp: DatagramSocket) {
    receiverJob?.cancel()
    receiverJob =
      scope.launch(Dispatchers.IO) {
        val buf = ByteArray(256)
        while (isActive && socket === udp) {
          try {
            val pkt = DatagramPacket(buf, buf.size)
            udp.receive(pkt)
            when (val decoded = GamepadProtocol.decode(pkt.data, pkt.length)) {
              is GamepadProtocol.Packet.WelcomeAck -> {
                val now = SystemClock.elapsedRealtime()
                lastAckElapsedMs = now
                val rtt = ((now and 0x7FFFFFFFL).toInt() - decoded.timestampMs).coerceIn(0, 999)
                _telemetry.value =
                  _telemetry.value.copy(
                    status = ConnectionStatus.CONNECTED,
                    targetName = decoded.tvName.ifBlank { _telemetry.value.targetName },
                    rttMs = rtt,
                    tvDeliveryCapability = decoded.capability,
                    lastError = null,
                  )
              }
              is GamepadProtocol.Packet.TelemetryAck -> {
                val now = SystemClock.elapsedRealtime()
                lastAckElapsedMs = now
                val rtt = ((now and 0x7FFFFFFFL).toInt() - decoded.echoTimestampMs).coerceIn(0, 999)
                val prev = _telemetry.value
                _telemetry.value =
                  prev.copy(
                    status = ConnectionStatus.CONNECTED,
                    rttMs = rtt,
                    packetsAcked = prev.packetsAcked + 1L,
                    tvDeliveryCapability = decoded.capability,
                    tvDeliveredCount = decoded.deliveredCount.toLong(),
                    tvBlockedCrossAppCount = decoded.blockedCrossAppCount.toLong(),
                    lastError = null,
                  )
              }
              is GamepadProtocol.Packet.Bye -> {
                if (!manualDisconnectRequested) {
                  _telemetry.value =
                    _telemetry.value.copy(
                      status = if (autoReconnectEnabled) ConnectionStatus.RECONNECTING else ConnectionStatus.DISCONNECTED,
                      lastError = "TV Receiver closed session.",
                    )
                }
              }
              else -> Unit
            }
          } catch (_: SocketTimeoutException) {
            // Normal receive timeout
          } catch (_: Exception) {
            break
          }
        }
      }
  }

  private fun startKeepaliveLoop() {
    keepaliveJob?.cancel()
    keepaliveJob =
      scope.launch(Dispatchers.IO) {
        var tick = 0
        while (isActive && socket != null) {
          val status = _telemetry.value.status
          val now = SystemClock.elapsedRealtime()
          val elapsedSinceAck = now - lastAckElapsedMs

          when (status) {
            ConnectionStatus.CONNECTING -> {
              if (tick % 10 == 0) sendHelloPacket()
              if (elapsedSinceAck > 4500L) {
                _telemetry.value =
                  _telemetry.value.copy(
                    status =
                      if (autoReconnectEnabled) ConnectionStatus.RECONNECTING
                      else ConnectionStatus.DISCONNECTED,
                    lastError = "No response from TV at ${_telemetry.value.targetIp}:${_telemetry.value.targetPort}",
                  )
              }
            }
            ConnectionStatus.CONNECTED -> {
              val udp = socket
              val addr = targetAddress
              if (udp != null && addr != null) {
                sendInputFrame(udp, addr, targetPort, latestState.get())
              }
              if (elapsedSinceAck > 3500L) {
                _telemetry.value =
                  _telemetry.value.copy(
                    status =
                      if (autoReconnectEnabled) ConnectionStatus.RECONNECTING
                      else ConnectionStatus.DISCONNECTED,
                    rttMs = null,
                    lastError = "Wi-Fi heartbeat timed out",
                  )
              }
            }
            ConnectionStatus.RECONNECTING -> {
              if (tick % 20 == 0) sendHelloPacket()
            }
            ConnectionStatus.DISCONNECTED,
            ConnectionStatus.DISCOVERING -> Unit
          }

          tick++
          delay(33L) // ~30Hz keepalive / heartbeat cadence
        }
      }
  }

  private fun disconnectInternal(sendBye: Boolean, clearError: Boolean) {
    if (sendBye) {
      val udp = socket
      val addr = targetAddress
      if (udp != null && addr != null) {
        scope.launch(Dispatchers.IO) {
          try {
            val bye = GamepadProtocol.encodeBye()
            udp.send(DatagramPacket(bye, bye.size, addr, targetPort))
          } catch (_: Exception) {}
          try {
            udp.close()
          } catch (_: Exception) {}
        }
      }
    } else {
      try {
        socket?.close()
      } catch (_: Exception) {}
    }
    keepaliveJob?.cancel()
    keepaliveJob = null
    receiverJob?.cancel()
    receiverJob = null
    socket = null
    targetAddress = null
    if (clearError) {
      _telemetry.value = _telemetry.value.copy(lastError = null)
    }
  }
}
