package com.example.tv

import android.content.Context
import android.os.Build
import android.view.KeyEvent
import android.view.MotionEvent
import com.example.gamepad.GamepadProtocol
import com.example.gamepad.GamepadState
import com.example.gamepad.TvDeliveryCapability
import com.example.gamepad.TvEventLogEntry
import com.example.network.TvLanAdvertiser
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TvReceiverStatus(
  val isRunning: Boolean = false,
  val isForegroundServiceActive: Boolean = false,
  val isBackgrounded: Boolean = false,
  val listenPort: Int = GamepadProtocol.GAMEPAD_UDP_PORT,
  val tvName: String = "Shiina TV",
  val connectedPhoneName: String? = null,
  val connectedPhoneIp: String? = null,
  val packetsReceived: Long = 0L,
  val deliveredEvents: Long = 0L,
  val blockedCrossAppEvents: Long = 0L,
  val capability: TvDeliveryCapability = TvDeliveryCapability.IN_APP_GAMEPAD_ONLY,
  val lastError: String? = null,
)

/**
 * Callback interface supplied by the foreground TV Receiver Activity/Window so incoming UDP frames
 * are dispatched as genuine Android KeyEvent and MotionEvent objects (not simulated).
 */
interface TvWindowEventDispatcher {
  fun isWindowActiveForInput(): Boolean
  fun dispatchGamepadKeyEvent(event: KeyEvent): Boolean
  fun dispatchGamepadMotionEvent(event: MotionEvent): Boolean
}

/**
 * Android TV Receiver UDP Server + NSD/LAN Advertiser + Event Dispatcher.
 * Owned by [ShiinaTvReceiverService] so it persists when launching other TV apps or games.
 */
class WifiTvReceiverServer(
  private val context: Context,
  private val scope: CoroutineScope,
  private val windowDispatcher: TvWindowEventDispatcher,
) {
  private val advertiser = TvLanAdvertiser(context, scope)
  private val translator = GamepadEventTranslator()
  private val logIdCounter = AtomicLong(0L)
  private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

  private val tvDeviceName: String = run {
    val globalName =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
        try {
          android.provider.Settings.Global.getString(
            context.contentResolver,
            android.provider.Settings.Global.DEVICE_NAME,
          )?.trim()
        } catch (_: Exception) {
          null
        }
      } else {
        null
      }
    if (!globalName.isNullOrBlank()) {
      globalName
    } else {
      "${Build.MANUFACTURER.orEmpty().trim()} ${Build.MODEL.orEmpty().trim()}".trim().ifEmpty {
        "Shiina Android TV"
      }
    }
  }

  private val _receiverStatus = MutableStateFlow(TvReceiverStatus(tvName = tvDeviceName))
  val receiverStatus: StateFlow<TvReceiverStatus> = _receiverStatus.asStateFlow()

  private val _receivedGamepadState = MutableStateFlow(GamepadState())
  val receivedGamepadState: StateFlow<GamepadState> = _receivedGamepadState.asStateFlow()

  private val _eventLogs = MutableStateFlow<List<TvEventLogEntry>>(emptyList())
  val eventLogs: StateFlow<List<TvEventLogEntry>> = _eventLogs.asStateFlow()

  private var serverJob: Job? = null
  @Volatile private var serverSocket: DatagramSocket? = null
  @Volatile private var lastSeq: Int = -1
  @Volatile private var lastClientAddress: InetAddress? = null
  @Volatile private var lastClientPort: Int = 0
  @Volatile private var lastClientSeenMs: Long = 0L
  @Volatile private var lastAnalogBlockedLogMs: Long = 0L

  fun currentCapability(): TvDeliveryCapability {
    val foregroundWindow = windowDispatcher.isWindowActiveForInput()
    val accessibilityOn = ShiinaGamepadAccessibilityService.isServiceConnected.value
    return when {
      foregroundWindow && accessibilityOn -> TvDeliveryCapability.ACCESSIBILITY_AND_ARENA
      foregroundWindow -> TvDeliveryCapability.IN_APP_GAMEPAD_ONLY
      accessibilityOn -> TvDeliveryCapability.BACKGROUND_ACCESSIBILITY_NAV
      else -> TvDeliveryCapability.BACKGROUND_OS_RESTRICTED
    }
  }

  fun start(port: Int = GamepadProtocol.GAMEPAD_UDP_PORT) {
    if (_receiverStatus.value.isRunning) {
      // Refresh foreground/background status without tearing down an active socket
      _receiverStatus.value =
        _receiverStatus.value.copy(
          isForegroundServiceActive = true,
          isBackgrounded = !windowDispatcher.isWindowActiveForInput(),
          capability = currentCapability(),
        )
      return
    }

    translator.reset()
    lastSeq = -1
    _receivedGamepadState.value = GamepadState()
    _receiverStatus.value =
      TvReceiverStatus(
        isRunning = true,
        isForegroundServiceActive = true,
        isBackgrounded = !windowDispatcher.isWindowActiveForInput(),
        listenPort = port,
        tvName = tvDeviceName,
        capability = currentCapability(),
      )

    advertiser.startAdvertising(
      tvName = tvDeviceName,
      gamepadPort = port,
      capabilityProvider = ::currentCapability,
    )

    serverJob =
      scope.launch(Dispatchers.IO) {
        var socket: DatagramSocket? = null
        try {
          socket =
            DatagramSocket(null).apply {
              reuseAddress = true
              soTimeout = 400
              bind(InetSocketAddress(port))
            }
          serverSocket = socket
          val buf = ByteArray(256)

          while (isActive) {
            val isBg = !windowDispatcher.isWindowActiveForInput()
            val prevStatus = _receiverStatus.value
            if (prevStatus.isBackgrounded != isBg) {
              _receiverStatus.value =
                prevStatus.copy(
                  isBackgrounded = isBg,
                  capability = currentCapability(),
                )
            }

            // Clear stale phone session if no heartbeat for 5 seconds
            val prevPhone = _receiverStatus.value.connectedPhoneIp
            if (prevPhone != null && System.currentTimeMillis() - lastClientSeenMs > 5000L) {
              lastClientAddress = null
              _receivedGamepadState.value = GamepadState()
              translator.reset()
              lastSeq = -1
              _receiverStatus.value =
                _receiverStatus.value.copy(
                  connectedPhoneName = null,
                  connectedPhoneIp = null,
                  capability = currentCapability(),
                )
              appendLog("SESSION", "Timeout", true, "Phone $prevPhone disconnected (timeout)")
            }

            try {
              val pkt = DatagramPacket(buf, buf.size)
              socket.receive(pkt)
              val senderAddr = pkt.address ?: continue
              val senderPort = pkt.port

              when (val decoded = GamepadProtocol.decode(pkt.data, pkt.length)) {
                is GamepadProtocol.Packet.Hello -> {
                  lastClientAddress = senderAddr
                  lastClientPort = senderPort
                  lastClientSeenMs = System.currentTimeMillis()
                  lastSeq = -1
                  translator.reset()
                  val cap = currentCapability()
                  _receiverStatus.value =
                    _receiverStatus.value.copy(
                      isForegroundServiceActive = true,
                      isBackgrounded = !windowDispatcher.isWindowActiveForInput(),
                      connectedPhoneName = decoded.deviceName.ifBlank { senderAddr.hostAddress },
                      connectedPhoneIp = senderAddr.hostAddress,
                      capability = cap,
                      lastError = null,
                    )
                  val welcome = GamepadProtocol.encodeWelcomeAck(tvDeviceName, cap, decoded.timestampMs)
                  socket.send(DatagramPacket(welcome, welcome.size, senderAddr, senderPort))
                  appendLog(
                    "HELLO",
                    "Wi-Fi Service",
                    true,
                    "Paired with ${decoded.deviceName} (${senderAddr.hostAddress})",
                  )
                }
                is GamepadProtocol.Packet.InputFrame -> {
                  lastClientAddress = senderAddr
                  lastClientPort = senderPort
                  lastClientSeenMs = System.currentTimeMillis()

                  // Drop out-of-order stale UDP packets
                  if (decoded.sequence <= lastSeq && (lastSeq - decoded.sequence) < 5000) {
                    continue
                  }
                  lastSeq = decoded.sequence

                  val previousState = _receivedGamepadState.value
                  _receivedGamepadState.value = decoded.state

                  processTranslatedEvents(previousState, decoded.state)

                  val st = _receiverStatus.value
                  val cap = currentCapability()
                  val updated =
                    st.copy(
                      isForegroundServiceActive = true,
                      isBackgrounded = !windowDispatcher.isWindowActiveForInput(),
                      connectedPhoneIp = senderAddr.hostAddress,
                      packetsReceived = st.packetsReceived + 1L,
                      capability = cap,
                    )
                  _receiverStatus.value = updated

                  // Send telemetry ACK with echoed timestamp for RTT calculation and honest delivery capability
                  val ack =
                    GamepadProtocol.encodeTelemetryAck(
                      lastSequence = decoded.sequence,
                      echoTimestampMs = decoded.timestampMs,
                      capability = cap,
                      deliveredCount = updated.deliveredEvents.toInt(),
                      blockedCrossAppCount = updated.blockedCrossAppEvents.toInt(),
                    )
                  socket.send(DatagramPacket(ack, ack.size, senderAddr, senderPort))
                }
                is GamepadProtocol.Packet.Bye -> {
                  lastClientAddress = null
                  _receivedGamepadState.value = GamepadState()
                  translator.reset()
                  lastSeq = -1
                  _receiverStatus.value =
                    _receiverStatus.value.copy(
                      connectedPhoneName = null,
                      connectedPhoneIp = null,
                      capability = currentCapability(),
                    )
                  appendLog("BYE", "Wi-Fi Service", true, "Controller disconnected cleanly")
                }
                else -> Unit
              }
            } catch (_: SocketTimeoutException) {
              // Keep polling
            }
          }
        } catch (e: Exception) {
          _receiverStatus.value =
            _receiverStatus.value.copy(
              isRunning = false,
              isForegroundServiceActive = false,
              lastError = e.message ?: "Unable to bind UDP port $port",
            )
        } finally {
          try {
            socket?.close()
          } catch (_: Exception) {}
          serverSocket = null
        }
      }
  }

  fun stop() {
    advertiser.stopAdvertising()
    val clientAddr = lastClientAddress
    val clientPort = lastClientPort
    val sock = serverSocket
    if (clientAddr != null && sock != null) {
      scope.launch(Dispatchers.IO) {
        try {
          val bye = GamepadProtocol.encodeBye()
          sock.send(DatagramPacket(bye, bye.size, clientAddr, clientPort))
        } catch (_: Exception) {}
      }
    }
    serverJob?.cancel()
    serverJob = null
    try {
      serverSocket?.close()
    } catch (_: Exception) {}
    serverSocket = null
    _receivedGamepadState.value = GamepadState()
    translator.reset()
    _receiverStatus.value =
      TvReceiverStatus(
        isRunning = false,
        isForegroundServiceActive = false,
        tvName = tvDeviceName,
      )
  }

  fun clearLogs() {
    _eventLogs.value = emptyList()
  }

  private fun processTranslatedEvents(previous: GamepadState, current: GamepadState) {
    val translated = translator.translate(previous, current)
    val windowReady = windowDispatcher.isWindowActiveForInput()
    val accessibility = ShiinaGamepadAccessibilityService.activeInstance

    if (windowReady) {
      // Foreground TV Receiver Arena: dispatch genuine KeyEvent & MotionEvent on Main thread
      val hasKeys = translated.keyEvents.isNotEmpty()
      val motion = translated.motionEvent
      if (hasKeys || motion != null) {
        scope.launch(Dispatchers.Main) {
          var deliveredNow = 0L
          var blockedNow = 0L

          for (ke in translated.keyEvents) {
            val handled = windowDispatcher.dispatchGamepadKeyEvent(ke)
            if (handled) deliveredNow++ else blockedNow++
            val actionTag = if (ke.action == KeyEvent.ACTION_DOWN) "DOWN" else "UP"
            val name = KeyEvent.keyCodeToString(ke.keyCode).removePrefix("KEYCODE_")
            appendLog(
              eventName = "$name $actionTag",
              backend = "TV Receiver KeyEvent",
              delivered = handled,
              note = if (handled) "Dispatched via Window.dispatchKeyEvent" else "Window rejected KeyEvent",
            )
          }

          if (motion != null) {
            val handled = windowDispatcher.dispatchGamepadMotionEvent(motion)
            motion.recycle()
            if (handled) deliveredNow++ else blockedNow++
          }

          if (deliveredNow > 0 || blockedNow > 0) {
            val st = _receiverStatus.value
            _receiverStatus.value =
              st.copy(
                deliveredEvents = st.deliveredEvents + deliveredNow,
                blockedCrossAppEvents = st.blockedCrossAppEvents + blockedNow,
              )
          }
        }
      }
    } else {
      // Background mode (e.g. Turbo Racing 3D or Android TV launcher is in foreground).
      // Wi-Fi link stays active, and we honestly report OS cross-app restrictions.
      val hadAnalogChange = translated.motionEvent != null
      translated.motionEvent?.recycle()

      var deliveredNow = 0L
      var blockedNow = 0L

      if (hadAnalogChange) {
        blockedNow++
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastAnalogBlockedLogMs > 2000L) {
          lastAnalogBlockedLogMs = nowMs
          appendLog(
            eventName = "ANALOG AXIS",
            backend = "OS Injection Blocked",
            delivered = false,
            note = "Wi-Fi active in background, but Android blocks injecting joystick/trigger axes into third-party games",
          )
        }
      }

      for ((button, isDown) in translated.buttonTransitions) {
        if (!isDown) continue
        if (accessibility != null) {
          val res = accessibility.handleCrossAppButton(button)
          if (res.delivered) deliveredNow++ else blockedNow++
          appendLog(
            eventName = "${button.label} DOWN",
            backend = res.backend,
            delivered = res.delivered,
            note = res.note,
          )
        } else {
          blockedNow++
          appendLog(
            eventName = "${button.label} DOWN",
            backend = "OS Injection Blocked",
            delivered = false,
            note = "Wi-Fi connected in background; Android blocks cross-app gamepad injection without root/INJECT_EVENTS",
          )
        }
      }

      if (deliveredNow > 0 || blockedNow > 0) {
        val st = _receiverStatus.value
        _receiverStatus.value =
          st.copy(
            deliveredEvents = st.deliveredEvents + deliveredNow,
            blockedCrossAppEvents = st.blockedCrossAppEvents + blockedNow,
          )
      }
    }
  }

  private fun appendLog(
    eventName: String,
    backend: String,
    delivered: Boolean,
    note: String,
  ) {
    val entry =
      TvEventLogEntry(
        id = logIdCounter.incrementAndGet(),
        timestampLabel = timeFormat.format(Date()),
        eventName = eventName,
        backend = backend,
        delivered = delivered,
        note = note,
      )
    _eventLogs.value = (listOf(entry) + _eventLogs.value).take(32)
  }
}
