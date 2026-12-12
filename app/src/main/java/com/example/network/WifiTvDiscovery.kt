package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.example.gamepad.DiscoveredTvDevice
import com.example.gamepad.GamepadProtocol
import com.example.gamepad.TvDeliveryCapability
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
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
 * Dual-mode LAN TV discovery using both Android NsdManager (_shiinapad._udp.)
 * and UDP subnet broadcast probes (port 47778) so discovery works reliably across routers.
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

  private var discoveryListener: NsdManager.DiscoveryListener? = null
  private var udpScanJob: Job? = null
  private var multicastLock: WifiManager.MulticastLock? = null

  fun startDiscovery() {
    if (_isScanning.value) return
    _isScanning.value = true
    multicastLock = WifiNetworkHelper.acquireMulticastLock(context, "ShiinaDiscoveryLock")

    startNsdDiscovery()
    startUdpBroadcastScan()
  }

  fun stopDiscovery() {
    _isScanning.value = false
    udpScanJob?.cancel()
    udpScanJob = null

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
    val current = _discoveredDevices.value.toMutableList()
    val index = current.indexOfFirst { it.hostAddress == device.hostAddress && it.udpPort == device.udpPort }
    if (index >= 0) {
      current[index] = device.copy(lastSeenMs = System.currentTimeMillis())
    } else {
      current.add(device)
    }
    _discoveredDevices.value = current.sortedByDescending { it.lastSeenMs }
  }

  private fun startNsdDiscovery() {
    val manager = nsdManager ?: return
    val listener =
      object : NsdManager.DiscoveryListener {
        override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
          // UDP scan continues as fallback
        }

        override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}

        override fun onDiscoveryStarted(serviceType: String?) {}

        override fun onDiscoveryStopped(serviceType: String?) {}

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
          if (!serviceInfo.serviceType.contains("shiinapad")) return
          try {
            @Suppress("DEPRECATION")
            manager.resolveService(
              serviceInfo,
              object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                  @Suppress("DEPRECATION")
                  val host = resolved.host ?: return
                  val ip = host.hostAddress ?: return
                  if (host !is Inet4Address) return
                  val cleanName =
                    resolved.serviceName.removePrefix(GamepadProtocol.NSD_SERVICE_NAME_PREFIX).ifBlank {
                      "Android TV"
                    }
                  upsertDevice(
                    DiscoveredTvDevice(
                      name = cleanName,
                      hostAddress = ip,
                      udpPort = resolved.port.takeIf { it > 0 } ?: GamepadProtocol.GAMEPAD_UDP_PORT,
                      discoverySource = "mDNS (NSD)",
                    ),
                  )
                }
              },
            )
          } catch (_: Exception) {
            // Ignore concurrent resolve exceptions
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

          val probeBytes = GamepadProtocol.DISCOVERY_QUERY.toByteArray(Charsets.UTF_8)
          val recvBuffer = ByteArray(512)
          var lastProbeMs = 0L

          while (isActive && _isScanning.value) {
            val now = System.currentTimeMillis()
            if (now - lastProbeMs >= 1100L) {
              lastProbeMs = now
              val wifiInfo = WifiNetworkHelper.inspectLocalWifi(context)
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
        } catch (_: Exception) {
          // Socket closed or network unavailable
        } finally {
          try {
            socket?.close()
          } catch (_: Exception) {}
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
        }
      }
  }

  fun stopAdvertising() {
    responderJob?.cancel()
    responderJob = null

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
