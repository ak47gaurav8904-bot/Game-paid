package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.gamepad.DiscoveredTvDevice
import com.example.gamepad.GamepadProtocol
import com.example.gamepad.TvDeliveryCapability
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pure local Wi-Fi LAN TV discovery using Android NsdManager (_shiinapad._udp.)
 * and UDP subnet broadcast probes (port 47778). Bluetooth is never used.
 */
class WifiTvDiscovery(
  private val context: Context,
  private val scope: CoroutineScope,
) {
  private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

  private val _discoveredDevices = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
  val discoveredDevices: StateFlow<List<DiscoveredTvDevice>> = _discoveredDevices.asStateFlow()

  private val _isScanning = MutableStateFlow(false)
  val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

  private val _discoveryError = MutableStateFlow<String?>(null)
  val discoveryError: StateFlow<String?> = _discoveryError.asStateFlow()

  private var discoveryListener: NsdManager.DiscoveryListener? = null
  private var udpScanJob: Job? = null
  private var nsdResolveJob: Job? = null
  private var resolveQueue: Channel<NsdServiceInfo>? = null
  private val api34Callbacks = ConcurrentHashMap<String, NsdManager.ServiceInfoCallback>()
  private val callbackExecutor = Executors.newSingleThreadExecutor()
  private var multicastLock: WifiManager.MulticastLock? = null
  @Volatile private var scanSocket: DatagramSocket? = null

  fun startDiscovery() {
    val wifiInfo = WifiNetworkHelper.inspectLocalWifi(context)
    if (!wifiInfo.isWifiConnected) {
      stopDiscovery()
      _discoveryError.value = "Wi-Fi is not connected. Connect phone and TV to the same Wi-Fi network."
      return
    }

    _discoveryError.value = null
    if (_isScanning.value) {
      // Restart cleanly so tapping "Scan Wi-Fi" immediately sends fresh LAN probes and NSD queries
      stopDiscovery()
    }

    _isScanning.value = true
    multicastLock = WifiNetworkHelper.acquireMulticastLock(context, "ShiinaDiscoveryLock")

    startNsdDiscovery()
    startUdpBroadcastScan()
  }

  fun stopDiscovery() {
    _isScanning.value = false
    udpScanJob?.cancel()
    udpScanJob = null
    try {
      scanSocket?.close()
    } catch (_: Exception) {}
    scanSocket = null

    nsdResolveJob?.cancel()
    nsdResolveJob = null
    resolveQueue?.close()
    resolveQueue = null

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      api34Callbacks.values.forEach { cb ->
        try {
          nsdManager?.unregisterServiceInfoCallback(cb)
        } catch (_: Exception) {}
      }
      api34Callbacks.clear()
    }

    discoveryListener?.let { listener ->
      try {
        nsdManager?.stopServiceDiscovery(listener)
      } catch (_: Exception) {
        // Ignore if already stopped
      }
    }
    discoveryListener = null

    try {
      if (multicastLock?.isHeld == true) {
        multicastLock?.release()
      }
    } catch (_: Exception) {
      // Ignore
    }
    multicastLock = null
  }

  fun clearDevices() {
    _discoveredDevices.value = emptyList()
  }

  private fun upsertDevice(device: DiscoveredTvDevice) {
    val now = System.currentTimeMillis()
    val current = _discoveredDevices.value.filter { now - it.lastSeenMs <= 30_000L }.toMutableList()
    val index = current.indexOfFirst { it.hostAddress == device.hostAddress && it.udpPort == device.udpPort }
    if (index >= 0) {
      val existing = current[index]
      // Prefer richer capability/name from UDP LAN offer if available
      val preferredSource =
        if (device.discoverySource == "UDP LAN") device.discoverySource else existing.discoverySource
      current[index] =
        device.copy(
          name = device.name.ifBlank { existing.name },
          discoverySource = preferredSource,
          lastSeenMs = now,
        )
    } else {
      current.add(device.copy(lastSeenMs = now))
    }
    _discoveredDevices.value = current.sortedByDescending { it.lastSeenMs }
  }

  private fun startNsdDiscovery() {
    val manager = nsdManager ?: return
    val queue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
    resolveQueue = queue

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      nsdResolveJob =
        scope.launch(Dispatchers.IO) {
          for (serviceInfo in queue) {
            if (!isActive || !_isScanning.value) break
            resolveLegacySerialized(manager, serviceInfo)
          }
        }
    }

    val listener =
      object : NsdManager.DiscoveryListener {
        override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
          // UDP broadcast scan continues independently
        }

        override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}

        override fun onDiscoveryStarted(serviceType: String?) {}

        override fun onDiscoveryStopped(serviceType: String?) {}

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
          if (!serviceInfo.serviceType.contains("shiinapad")) return
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            registerApi34ServiceCallback(manager, serviceInfo)
          } else {
            resolveQueue?.trySend(serviceInfo)
          }
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
      }

    discoveryListener = listener
    try {
      manager.discoverServices(GamepadProtocol.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    } catch (_: Exception) {
      discoveryListener = null
    }
  }

  private fun registerApi34ServiceCallback(manager: NsdManager, serviceInfo: NsdServiceInfo) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    val key = serviceInfo.serviceName
    if (api34Callbacks.containsKey(key)) return

    val callback =
      object : NsdManager.ServiceInfoCallback {
        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
          api34Callbacks.remove(key)
        }

        override fun onServiceUpdated(resolved: NsdServiceInfo) {
          val ipv4 =
            resolved.hostAddresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
              ?: return
          val ip = ipv4.hostAddress ?: return
          val cleanName =
            resolved.serviceName.removePrefix(GamepadProtocol.NSD_SERVICE_NAME_PREFIX).ifBlank {
              "Android TV"
            }
          upsertDevice(
            DiscoveredTvDevice(
              name = cleanName,
              hostAddress = ip,
              udpPort = resolved.port.takeIf { it > 0 } ?: GamepadProtocol.GAMEPAD_UDP_PORT,
              discoverySource = "Wi-Fi mDNS",
            ),
          )
        }

        override fun onServiceLost() {}

        override fun onServiceInfoCallbackUnregistered() {
          api34Callbacks.remove(key)
        }
      }

    api34Callbacks[key] = callback
    try {
      manager.registerServiceInfoCallback(serviceInfo, callbackExecutor, callback)
    } catch (_: Exception) {
      api34Callbacks.remove(key)
    }
  }

  private suspend fun resolveLegacySerialized(manager: NsdManager, serviceInfo: NsdServiceInfo) {
    val done = kotlinx.coroutines.CompletableDeferred<Unit>()
    try {
      @Suppress("DEPRECATION")
      manager.resolveService(
        serviceInfo,
        object : NsdManager.ResolveListener {
          override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
            done.complete(Unit)
          }

          override fun onServiceResolved(resolved: NsdServiceInfo) {
            try {
              @Suppress("DEPRECATION")
              val host = resolved.host
              if (host is Inet4Address && !host.isLoopbackAddress) {
                val ip = host.hostAddress
                if (!ip.isNullOrBlank()) {
                  val cleanName =
                    resolved.serviceName.removePrefix(GamepadProtocol.NSD_SERVICE_NAME_PREFIX).ifBlank {
                      "Android TV"
                    }
                  upsertDevice(
                    DiscoveredTvDevice(
                      name = cleanName,
                      hostAddress = ip,
                      udpPort = resolved.port.takeIf { it > 0 } ?: GamepadProtocol.GAMEPAD_UDP_PORT,
                      discoverySource = "Wi-Fi mDNS",
                    ),
                  )
                }
              }
            } finally {
              done.complete(Unit)
            }
          }
        },
      )
    } catch (_: Exception) {
      done.complete(Unit)
    }
    done.await()
  }

  private fun startUdpBroadcastScan() {
    udpScanJob?.cancel()
    udpScanJob =
      scope.launch(Dispatchers.IO) {
        var socket: DatagramSocket? = null
        try {
          socket =
            DatagramSocket(null).apply {
              reuseAddress = true
              broadcast = true
              soTimeout = 350
              bind(InetSocketAddress(0))
            }
          scanSocket = socket

          val probeBytes = GamepadProtocol.DISCOVERY_QUERY.toByteArray(Charsets.UTF_8)
          val recvBuffer = ByteArray(512)
          var lastProbeMs = 0L

          while (isActive && _isScanning.value) {
            val now = System.currentTimeMillis()
            if (now - lastProbeMs >= 900L) {
              lastProbeMs = now
              val wifiInfo = WifiNetworkHelper.inspectLocalWifi(context)
              if (!wifiInfo.isWifiConnected) {
                _discoveryError.value = "Wi-Fi disconnected during scan."
              } else {
                _discoveryError.value = null
                for (bcast in wifiInfo.broadcastAddresses) {
                  try {
                    val packet =
                      DatagramPacket(
                        probeBytes,
                        probeBytes.size,
                        bcast,
                        GamepadProtocol.DISCOVERY_UDP_PORT,
                      )
                    socket.send(packet)
                  } catch (_: Exception) {
                    // Continue trying remaining broadcast addresses
                  }
                }
              }
            }

            try {
              val responsePacket = DatagramPacket(recvBuffer, recvBuffer.size)
              socket.receive(responsePacket)
              val text = String(responsePacket.data, 0, responsePacket.length, Charsets.UTF_8)
              val senderIp = responsePacket.address?.hostAddress
              if (senderIp != null) {
                GamepadProtocol.decodeDiscoveryOffer(text, senderIp)?.let { upsertDevice(it) }
              }
            } catch (_: SocketTimeoutException) {
              // Normal polling timeout
            }
          }
        } catch (e: Exception) {
          if (_isScanning.value) {
            _discoveryError.value = e.message ?: "Wi-Fi UDP discovery socket failed."
          }
        } finally {
          try {
            socket?.close()
          } catch (_: Exception) {}
          if (scanSocket === socket) {
            scanSocket = null
          }
        }
      }
  }
}

/**
 * Advertises the Android TV Receiver on local Wi-Fi via NsdManager and UDP broadcast responder.
 */
class TvLanAdvertiser(
  private val context: Context,
  private val scope: CoroutineScope,
) {
  private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
  private var registrationListener: NsdManager.RegistrationListener? = null
  private var responderJob: Job? = null
  @Volatile private var responderSocket: DatagramSocket? = null
  private var multicastLock: WifiManager.MulticastLock? = null

  fun startAdvertising(
    tvName: String,
    gamepadPort: Int,
    capabilityProvider: () -> TvDeliveryCapability,
  ) {
    stopAdvertising()
    multicastLock = WifiNetworkHelper.acquireMulticastLock(context, "ShiinaTvAdvertiseLock")

    registerNsd(tvName, gamepadPort)
    responderJob =
      scope.launch(Dispatchers.IO) {
        var socket: DatagramSocket? = null
        try {
          socket =
            DatagramSocket(null).apply {
              reuseAddress = true
              broadcast = true
              soTimeout = 500
              bind(InetSocketAddress(GamepadProtocol.DISCOVERY_UDP_PORT))
            }
          responderSocket = socket
          val buf = ByteArray(256)
          while (isActive) {
            try {
              val pkt = DatagramPacket(buf, buf.size)
              socket.receive(pkt)
              val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
              if (msg == GamepadProtocol.DISCOVERY_QUERY) {
                val offer =
                  GamepadProtocol.encodeDiscoveryOffer(
                    tvName = tvName,
                    udpPort = gamepadPort,
                    capability = capabilityProvider(),
                  ).toByteArray(Charsets.UTF_8)
                val reply = DatagramPacket(offer, offer.size, pkt.address, pkt.port)
                socket.send(reply)
              }
            } catch (_: SocketTimeoutException) {
              // Keep listening
            }
          }
        } catch (_: Exception) {
          // Port unavailable or stopped
        } finally {
          try {
            socket?.close()
          } catch (_: Exception) {}
          if (responderSocket === socket) {
            responderSocket = null
          }
        }
      }
  }

  fun stopAdvertising() {
    responderJob?.cancel()
    responderJob = null
    try {
      responderSocket?.close()
    } catch (_: Exception) {}
    responderSocket = null

    registrationListener?.let { listener ->
      try {
        nsdManager?.unregisterService(listener)
      } catch (_: Exception) {}
    }
    registrationListener = null

    try {
      if (multicastLock?.isHeld == true) {
        multicastLock?.release()
      }
    } catch (_: Exception) {}
    multicastLock = null
  }

  private fun registerNsd(tvName: String, port: Int) {
    val manager = nsdManager ?: return
    val info =
      NsdServiceInfo().apply {
        serviceName = "${GamepadProtocol.NSD_SERVICE_NAME_PREFIX}${tvName.take(24)}"
        serviceType = GamepadProtocol.NSD_SERVICE_TYPE
        setPort(port)
      }
    val listener =
      object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(serviceInfo: NsdServiceInfo?) {}

        override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}

        override fun onServiceUnregistered(serviceInfo: NsdServiceInfo?) {}

        override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
      }
    registrationListener = listener
    try {
      manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    } catch (_: Exception) {
      registrationListener = null
    }
  }
}
