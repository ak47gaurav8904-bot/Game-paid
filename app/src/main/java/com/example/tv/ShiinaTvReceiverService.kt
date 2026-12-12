package com.example.tv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.gamepad.GamepadProtocol
import com.example.network.WifiNetworkHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Persistent Foreground Service that owns [WifiTvReceiverServer] so the local Wi-Fi UDP gamepad
 * connection stays alive when the user switches away from Shiina Gamepad to launch another app
 * or game (such as Turbo Racing 3D) on Android TV.
 */
class ShiinaTvReceiverService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private lateinit var tvServer: WifiTvReceiverServer

  private var wakeLock: PowerManager.WakeLock? = null
  private var wifiLock: WifiManager.WifiLock? = null
  private var statusObserverJob: Job? = null
  private var lastNotifiedPhone: String? = null
  private var lastNotifiedRunning: Boolean? = null
  private var lastNotifiedPort: Int? = null

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()

    tvServer =
      WifiTvReceiverServer(
        context = applicationContext,
        scope = serviceScope,
        windowDispatcher = TvReceiverBridge.windowDispatcher,
      )

    TvReceiverBridge.registerClearLogsHandler { tvServer.clearLogs() }

    statusObserverJob =
      serviceScope.launch {
        launch {
          tvServer.receiverStatus.collectLatest { status ->
            TvReceiverBridge.publishStatus(status)
            if (
              status.isRunning != lastNotifiedRunning ||
              status.connectedPhoneName != lastNotifiedPhone ||
              status.listenPort != lastNotifiedPort
            ) {
              lastNotifiedRunning = status.isRunning
              lastNotifiedPhone = status.connectedPhoneName
              lastNotifiedPort = status.listenPort
              updateNotification(status)
            }
          }
        }
        launch {
          tvServer.receivedGamepadState.collectLatest { state ->
            TvReceiverBridge.publishGamepadState(state)
          }
        }
        launch {
          tvServer.eventLogs.collectLatest { logs ->
            TvReceiverBridge.publishEventLogs(logs)
          }
        }
      }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        setReceiverDesired(applicationContext, desired = false)
        stopReceiverAndSelf()
        return START_NOT_STICKY
      }
      ACTION_START, null -> {
        if (intent == null && !isReceiverDesired(applicationContext)) {
          stopSelf()
          return START_NOT_STICKY
        }
        val port =
          intent?.getIntExtra(EXTRA_PORT, GamepadProtocol.GAMEPAD_UDP_PORT)
            ?: GamepadProtocol.GAMEPAD_UDP_PORT

        setReceiverDesired(applicationContext, desired = true)
        promoteToForeground(buildNotification(tvServer.receiverStatus.value))
        acquireLocks()
        tvServer.start(port)
      }
    }
    return START_STICKY
  }

  override fun onDestroy() {
    statusObserverJob?.cancel()
    TvReceiverBridge.registerClearLogsHandler(null)
    tvServer.stop()
    TvReceiverBridge.publishStatus(tvServer.receiverStatus.value)
    releaseLocks()
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun stopReceiverAndSelf() {
    tvServer.stop()
    releaseLocks()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
    stopSelf()
  }

  private fun promoteToForeground(notification: Notification) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun acquireLocks() {
    try {
      if (wakeLock == null) {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock =
          pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ShiinaGamepad:TvReceiverWakeLock")?.apply {
            setReferenceCounted(false)
            acquire()
          }
      }
    } catch (_: Exception) {}

    try {
      if (wifiLock == null) {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val mode =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
          } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
          }
        wifiLock =
          wm?.createWifiLock(mode, "ShiinaGamepad:TvReceiverWifiLock")?.apply {
            setReferenceCounted(false)
            acquire()
          }
      }
    } catch (_: Exception) {}
  }

  private fun releaseLocks() {
    try {
      if (wakeLock?.isHeld == true) wakeLock?.release()
    } catch (_: Exception) {}
    wakeLock = null

    try {
      if (wifiLock?.isHeld == true) wifiLock?.release()
    } catch (_: Exception) {}
    wifiLock = null
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java) ?: return
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.tv_service_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.tv_service_channel_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun updateNotification(status: TvReceiverStatus) {
    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    manager.notify(NOTIFICATION_ID, buildNotification(status))
  }

  private fun buildNotification(status: TvReceiverStatus): Notification {
    val wifiIp = WifiNetworkHelper.inspectLocalWifi(applicationContext).localIpAddress ?: "Local Wi-Fi"
    val port = status.listenPort

    val contentText =
      if (status.connectedPhoneName != null) {
        "Connected: ${status.connectedPhoneName} • $wifiIp:$port"
      } else {
        "Listening on $wifiIp:$port • Waiting for phone"
      }

    val detailText =
      if (status.connectedPhoneName != null) {
        "$contentText\nWi-Fi UDP stays connected while switching TV apps. Note: Android OS blocks injecting gamepad axes into external games without root."
      } else {
        contentText
      }

    val openAppIntent =
      PendingIntent.getActivity(
        this,
        101,
        Intent(this, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        102,
        Intent(this, ShiinaTvReceiverService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(getString(R.string.tv_notification_title))
      .setContentText(contentText)
      .setStyle(NotificationCompat.BigTextStyle().bigText(detailText))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setContentIntent(openAppIntent)
      .addAction(0, getString(R.string.tv_notification_stop), stopIntent)
      .build()
  }

  companion object {
    private const val CHANNEL_ID = "shiina_tv_receiver_channel"
    private const val NOTIFICATION_ID = 47777
    private const val PREFS_NAME = "shiina_gamepad_prefs"
    private const val KEY_RECEIVER_DESIRED = "tv_receiver_service_desired"

    const val ACTION_START = "com.example.tv.action.START_RECEIVER"
    const val ACTION_STOP = "com.example.tv.action.STOP_RECEIVER"
    const val EXTRA_PORT = "extra_port"

    fun start(context: Context, port: Int = GamepadProtocol.GAMEPAD_UDP_PORT) {
      setReceiverDesired(context, desired = true)
      val intent =
        Intent(context, ShiinaTvReceiverService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_PORT, port)
        }
      ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
      setReceiverDesired(context, desired = false)
      val intent =
        Intent(context, ShiinaTvReceiverService::class.java).apply {
          action = ACTION_STOP
        }
      context.stopService(intent)
    }

    private fun setReceiverDesired(context: Context, desired: Boolean) {
      context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_RECEIVER_DESIRED, desired)
        .apply()
    }

    private fun isReceiverDesired(context: Context): Boolean =
      context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_RECEIVER_DESIRED, false)
  }
}
