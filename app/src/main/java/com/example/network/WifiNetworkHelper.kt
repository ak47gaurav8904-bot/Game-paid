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

object WifiNetworkHelper {

  fun inspectLocalWifi(context: Context): LocalWifiInfo {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val activeNetwork = cm?.activeNetwork
    val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
    val hasWifiTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val hasEthernetTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true

    val addresses = mutableListOf<String>()
    val broadcasts = linkedSetOf<InetAddress>()

    try {
      val interfaces = NetworkInterface.getNetworkInterfaces()
      while (interfaces != null && interfaces.hasMoreElements()) {
        val nif = interfaces.nextElement()
        if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
        val ifaceName = nif.name.lowercase()
        val isPreferred = ifaceName.startsWith("wlan") || ifaceName.startsWith("eth") || ifaceName.startsWith("ap")

        for (ifaceAddr in nif.interfaceAddresses) {
          val addr = ifaceAddr.address
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            val host = addr.hostAddress ?: continue
            if (isPreferred) {
              addresses.add(0, host)
            } else {
              addresses.add(host)
            }
            ifaceAddr.broadcast?.let { broadcasts.add(it) }
          }
        }
      }
    } catch (_: Exception) {
      // Ignore interface enumeration failures
    }

    try {
      broadcasts.add(InetAddress.getByName("255.255.255.255"))
    } catch (_: Exception) {
      // Ignore
    }

    val detectedIp = addresses.firstOrNull()
    val wifiReady = (hasWifiTransport || hasEthernetTransport) || detectedIp != null
    return LocalWifiInfo(
      isWifiConnected = wifiReady,
      localIpAddress = detectedIp,
      broadcastAddresses = broadcasts.toList(),
    )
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
