package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

data class LocalWifiInfo(
  val isWifiConnected: Boolean,
  val localIpAddress: String?,
  val broadcastAddresses: List<InetAddress>,
)

data class ParsedHostPort(
  val host: String,
  val port: Int,
)

object WifiNetworkHelper {

  private val excludedInterfacePrefixes = listOf("rmnet", "ccmni", "pdp", "wwan", "tun", "ppp", "tap")
  private val preferredLanPrefixes = listOf("wlan", "eth", "ap", "swlan", "wifi")

  fun inspectLocalWifi(context: Context): LocalWifiInfo {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val activeNetwork = cm?.activeNetwork
    val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
    val hasWifiTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val hasEthernetTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true

    val preferredAddresses = mutableListOf<String>()
    val secondaryLanAddresses = mutableListOf<String>()
    val broadcasts = linkedSetOf<InetAddress>()

    try {
      val interfaces = NetworkInterface.getNetworkInterfaces()
      while (interfaces != null && interfaces.hasMoreElements()) {
        val nif = interfaces.nextElement()
        if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
        val ifaceName = nif.name.lowercase()
        if (excludedInterfacePrefixes.any { ifaceName.startsWith(it) }) continue

        val isPreferred = preferredLanPrefixes.any { ifaceName.startsWith(it) }
        for (ifaceAddr in nif.interfaceAddresses) {
          val addr = ifaceAddr.address
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            val host = addr.hostAddress ?: continue
            if (isPreferred) {
              preferredAddresses.add(host)
            } else {
              secondaryLanAddresses.add(host)
            }

            val bcast = ifaceAddr.broadcast
            if (bcast != null) {
              broadcasts.add(bcast)
            } else {
              deriveSlash24Broadcast(host)?.let { broadcasts.add(it) }
            }
          }
        }
      }
    } catch (_: Exception) {
      // Ignore interface enumeration failures
    }

    // Fallback to LinkProperties via ConnectivityManager if NetworkInterface enumeration is restricted
    if (preferredAddresses.isEmpty() && (hasWifiTransport || hasEthernetTransport) && activeNetwork != null) {
      try {
        val linkProps = cm.getLinkProperties(activeNetwork)
        linkProps?.linkAddresses?.forEach { linkAddr ->
          val addr = linkAddr.address
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            val host = addr.hostAddress
            if (!host.isNullOrBlank()) {
              preferredAddresses.add(host)
              deriveSlash24Broadcast(host)?.let { broadcasts.add(it) }
            }
          }
        }
      } catch (_: Exception) {
        // Ignore LinkProperties lookup failure
      }
    }

    try {
      broadcasts.add(InetAddress.getByName("255.255.255.255"))
    } catch (_: Exception) {
      // Ignore
    }

    val detectedIp =
      preferredAddresses.firstOrNull()
        ?: if (hasWifiTransport || hasEthernetTransport) secondaryLanAddresses.firstOrNull() else null
    val wifiReady = hasWifiTransport || hasEthernetTransport || preferredAddresses.isNotEmpty()

    return LocalWifiInfo(
      isWifiConnected = wifiReady,
      localIpAddress = detectedIp,
      broadcastAddresses = if (wifiReady) broadcasts.toList() else emptyList(),
    )
  }

  fun parseHostAndPort(rawInput: String, defaultPort: Int): ParsedHostPort {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return ParsedHostPort("", defaultPort)
    val colonIdx = trimmed.lastIndexOf(':')
    if (colonIdx > 0 && trimmed.indexOf(':') == colonIdx) {
      val hostPart = trimmed.substring(0, colonIdx).trim()
      val portPart = trimmed.substring(colonIdx + 1).trim().toIntOrNull()
      if (portPart != null && portPart in 1024..65535) {
        return ParsedHostPort(hostPart, portPart)
      }
    }
    return ParsedHostPort(trimmed, defaultPort)
  }

  private fun deriveSlash24Broadcast(ipv4: String): InetAddress? {
    val parts = ipv4.split('.')
    if (parts.size != 4) return null
    return try {
      InetAddress.getByName("${parts[0]}.${parts[1]}.${parts[2]}.255")
    } catch (_: Exception) {
      null
    }
  }

  fun acquireMulticastLock(context: Context, tag: String): WifiManager.MulticastLock? {
    return try {
      val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
      wifiManager?.createMulticastLock(tag)?.apply {
        setReferenceCounted(false)
        acquire()
      }
    } catch (_: Exception) {
      null
    }
  }
}
