package com.example.ui.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.gamepad.GamepadButton
import com.example.gamepad.TvEventLogEntry
import com.example.network.LocalWifiInfo
import com.example.tv.TvReceiverStatus
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElevatedBezel
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.GraphiteCard
import com.example.ui.theme.GunmetalBorder
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

/**
 * Snapshot populated ONLY by genuine Activity KeyEvent & MotionEvent callbacks dispatched onto the
 * TV Receiver window (never directly from network state), proving real OS event translation.
 */
data class DispatchedArenaState(
  val activeKeyCodes: Set<Int> = emptySet(),
  val axisX: Float = 0f,
  val axisY: Float = 0f,
  val axisZ: Float = 0f,
  val axisRz: Float = 0f,
  val leftTrigger: Float = 0f,
  val rightTrigger: Float = 0f,
  val totalWindowKeyEvents: Long = 0L,
  val totalWindowMotionEvents: Long = 0L,
)

@Composable
fun TvReceiverScreen(
  wifiInfo: LocalWifiInfo,
  receiverStatus: TvReceiverStatus,
  arenaState: DispatchedArenaState,
  eventLogs: List<TvEventLogEntry>,
  isAccessibilityEnabled: Boolean,
  isBatteryOptimizationIgnored: Boolean,
  onToggleServer: () -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
  onOpenBatteryOptimizationSettings: () -> Unit,
  onClearLogs: () -> Unit,
  onSwitchToController: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(ObsidianBlack)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Top Header Bar
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.size(44.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(GraphiteCard)
              .border(1.dp, CyberCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
        ) {
          Icon(imageVector = Icons.Rounded.Tv, contentDescription = null, tint = CyberCyan)
        }
        Column {
          Text(
            text = stringResource(R.string.tv_receiver_title),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
          )
          Text(
            text =
              if (receiverStatus.isRunning) {
                "Foreground Service Active • ${wifiInfo.localIpAddress ?: "No Wi-Fi"}:${receiverStatus.listenPort}"
              } else {
                "Receiver Stopped"
              },
            style = MaterialTheme.typography.labelMedium,
            color = if (receiverStatus.isRunning) EmeraldGlow else AmberSignal,
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
          onClick = onToggleServer,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = if (receiverStatus.isRunning) CrimsonAlert else EmeraldCore,
              contentColor = if (receiverStatus.isRunning) TextPrimary else ObsidianBlack,
            ),
          modifier = Modifier.height(48.dp).testTag("tv_toggle_server_btn"),
        ) {
          Icon(
            imageVector = if (receiverStatus.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (receiverStatus.isRunning) "Stop Server" else "Start Server")
        }

        OutlinedButton(
          onClick = onSwitchToController,
          modifier = Modifier.height(48.dp).testTag("switch_to_controller_btn"),
        ) {
          Icon(imageVector = Icons.Rounded.Gamepad, contentDescription = null, tint = EmeraldGlow)
          Spacer(modifier = Modifier.width(6.dp))
          Text("Phone Controller", color = TextPrimary)
        }
      }
    }

    // Adaptive 2-column TV/Tablet layout or stacked Phone layout
    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (maxWidth >= 720.dp) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
          ) {
            TvLinkAndAddressCard(wifiInfo, receiverStatus)
            TvPermissionsAndLimitationsCard(
              isAccessibilityEnabled = isAccessibilityEnabled,
              isBatteryOptimizationIgnored = isBatteryOptimizationIgnored,
              onOpenAccessibilitySettings = onOpenAccessibilitySettings,
              onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
            )
          }

          Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1.25f).fillMaxHeight(),
          ) {
            DispatchedGamepadArenaCard(arenaState = arenaState)
            EventLogCard(
              logs = eventLogs,
              onClear = onClearLogs,
              modifier = Modifier.weight(1f).fillMaxWidth(),
            )
          }
        }
      } else {
        Column(
          verticalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        ) {
          TvLinkAndAddressCard(wifiInfo, receiverStatus)
          DispatchedGamepadArenaCard(arenaState = arenaState)
          TvPermissionsAndLimitationsCard(
            isAccessibilityEnabled = isAccessibilityEnabled,
            isBatteryOptimizationIgnored = isBatteryOptimizationIgnored,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
          )
          EventLogCard(
            logs = eventLogs,
            onClear = onClearLogs,
            modifier = Modifier.fillMaxWidth().height(260.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun TvLinkAndAddressCard(
  wifiInfo: LocalWifiInfo,
  status: TvReceiverStatus,
) {
  Surface(
    color = CarbonSurface,
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, GunmetalBorder, RoundedCornerShape(18.dp)),
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.padding(16.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column {
          Text(
            text = "Persistent Wi-Fi Receiver",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
          )
          Text(
            text =
              if (status.isForegroundServiceActive) "Foreground Service Running (Survives App Switch)"
              else "Foreground Service Stopped",
            style = MaterialTheme.typography.labelSmall,
            color = if (status.isForegroundServiceActive) EmeraldGlow else TextMuted,
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier =
              Modifier.size(9.dp)
                .clip(CircleShape)
                .background(if (status.connectedPhoneIp != null) EmeraldGlow else AmberSignal),
          )
          Text(
            text = status.connectedPhoneName ?: "Waiting for Phone",
            style = MaterialTheme.typography.labelMedium,
            color = if (status.connectedPhoneIp != null) EmeraldGlow else AmberSignal,
          )
        }
      }

      // Large IP:Port Display for Manual Entry
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GraphiteCard)
            .padding(12.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "ENTER THIS IP ON YOUR PHONE (OR AUTO-DISCOVER)",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
          )
          Text(
            text = "${wifiInfo.localIpAddress ?: "Wi-Fi Disconnected"} : ${status.listenPort}",
            style = MaterialTheme.typography.headlineMedium,
            color = CyberCyan,
          )
          Text(
            text = "mDNS: _shiinapad._udp.  |  UDP LAN Discovery: 47778",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
          )
        }
      }

      Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
      ) {
        MetricBadge("Packets", status.packetsReceived.toString(), CyberCyan)
        MetricBadge("Delivered", status.deliveredEvents.toString(), EmeraldGlow)
        MetricBadge("OS Blocked", status.blockedCrossAppEvents.toString(), CrimsonAlert)
      }

      status.lastError?.let { err ->
        Text(text = err, style = MaterialTheme.typography.bodyMedium, color = CrimsonAlert)
      }
    }
  }
}

@Composable
private fun MetricBadge(label: String, value: String, color: Color) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier =
      Modifier.clip(RoundedCornerShape(10.dp))
        .background(GraphiteCard)
        .padding(horizontal = 14.dp, vertical = 8.dp),
  ) {
    Text(text = value, style = MaterialTheme.typography.titleMedium, color = color)
    Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
  }
}

@Composable
private fun TvPermissionsAndLimitationsCard(
  isAccessibilityEnabled: Boolean,
  isBatteryOptimizationIgnored: Boolean,
  onOpenAccessibilitySettings: () -> Unit,
  onOpenBatteryOptimizationSettings: () -> Unit,
) {
  Surface(
    color = CarbonSurface,
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, GunmetalBorder, RoundedCornerShape(18.dp)),
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.padding(16.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.AccessibilityNew,
          contentDescription = null,
          tint = if (isAccessibilityEnabled) EmeraldGlow else AmberSignal,
        )
        Text(
          text =
            if (isAccessibilityEnabled) stringResource(R.string.tv_accessibility_enabled)
            else stringResource(R.string.tv_accessibility_disabled),
          style = MaterialTheme.typography.titleMedium,
          color = if (isAccessibilityEnabled) EmeraldGlow else AmberSignal,
        )
      }

      Button(
        onClick = onOpenAccessibilitySettings,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = ElevatedBezel,
            contentColor = TextPrimary,
          ),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_accessibility_btn"),
      ) {
        Text(stringResource(R.string.tv_enable_accessibility))
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.BatteryChargingFull,
          contentDescription = null,
          tint = if (isBatteryOptimizationIgnored) EmeraldGlow else AmberSignal,
        )
        Text(
          text =
            if (isBatteryOptimizationIgnored) stringResource(R.string.tv_battery_unrestricted)
            else stringResource(R.string.tv_battery_optimized),
          style = MaterialTheme.typography.labelLarge,
          color = if (isBatteryOptimizationIgnored) EmeraldGlow else AmberSignal,
        )
      }

      OutlinedButton(
        onClick = onOpenBatteryOptimizationSettings,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_battery_settings_btn"),
      ) {
        Text(stringResource(R.string.tv_open_battery_settings), color = TextPrimary)
      }

      Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GraphiteCard)
            .padding(12.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Info,
          contentDescription = null,
          tint = CyberCyan,
          modifier = Modifier.size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = stringResource(R.string.tv_limitations_title),
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
          )
          Text(
            text = stringResource(R.string.tv_limitations_body),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DispatchedGamepadArenaCard(arenaState: DispatchedArenaState) {
  Surface(
    color = CarbonSurface,
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier.fillMaxWidth().border(1.dp, GunmetalBorder, RoundedCornerShape(18.dp)),
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.padding(16.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Dispatched Android Gamepad Arena",
          style = MaterialTheme.typography.titleMedium,
          color = TextPrimary,
        )
        Text(
          text = "KeyEv: ${arenaState.totalWindowKeyEvents} • MotionEv: ${arenaState.totalWindowMotionEvents}",
          style = MaterialTheme.typography.labelSmall,
          color = CyberCyan,
        )
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        // Dual stick crosshair driven exclusively by Window.dispatchGenericMotionEvent
        Canvas(
          modifier =
            Modifier.size(124.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(GraphiteCard)
              .border(1.dp, GunmetalBorder, RoundedCornerShape(14.dp)),
        ) {
          val cx = size.width / 2f
          val cy = size.height / 2f
          val radius = size.minDimension * 0.38f

          drawCircle(
            color = GunmetalBorder,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 1.5.dp.toPx()),
          )
          drawLine(
            color = GunmetalBorder.copy(alpha = 0.45f),
            start = Offset(cx - radius, cy),
            end = Offset(cx + radius, cy),
          )
          drawLine(
            color = GunmetalBorder.copy(alpha = 0.45f),
            start = Offset(cx, cy - radius),
            end = Offset(cx, cy + radius),
          )

          // Left Stick Dot (Cyan)
          val leftDot = Offset(cx + arenaState.axisX * radius, cy + arenaState.axisY * radius)
          drawLine(
            color = CyberCyan.copy(alpha = 0.5f),
            start = Offset(cx, cy),
            end = leftDot,
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
          )
          drawCircle(color = CyberCyan, radius = 6.dp.toPx(), center = leftDot)

          // Right Stick Dot (Emerald)
          val rightDot = Offset(cx + arenaState.axisZ * radius, cy + arenaState.axisRz * radius)
          drawLine(
            color = EmeraldGlow.copy(alpha = 0.5f),
            start = Offset(cx, cy),
            end = rightDot,
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
          )
          drawCircle(color = EmeraldGlow, radius = 5.dp.toPx(), center = rightDot)
        }

        Column(
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Text(
            text =
              String.format(
                Locale.US,
                "AXIS_X/Y: (%.2f, %.2f)  |  AXIS_Z/RZ: (%.2f, %.2f)",
                arenaState.axisX,
                arenaState.axisY,
                arenaState.axisZ,
                arenaState.axisRz,
              ),
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
          )
          TriggerGaugeRow("LT (AXIS_LTRIGGER)", arenaState.leftTrigger, CyberCyan)
          TriggerGaugeRow("RT (AXIS_RTRIGGER)", arenaState.rightTrigger, EmeraldGlow)
        }
      }

      // Button LEDs driven by real Window KeyEvent callbacks
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        GamepadButton.entries.forEach { btn ->
          val active = arenaState.activeKeyCodes.contains(btn.androidKeyCode)
          Box(
            modifier =
              Modifier.clip(RoundedCornerShape(8.dp))
                .background(if (active) EmeraldCore.copy(alpha = 0.25f) else GraphiteCard)
                .border(
                  1.dp,
                  if (active) EmeraldGlow else GunmetalBorder,
                  RoundedCornerShape(8.dp),
                )
                .padding(horizontal = 8.dp, vertical = 4.dp),
          ) {
            Text(
              text = btn.label,
              style = MaterialTheme.typography.labelMedium,
              color = if (active) EmeraldGlow else TextMuted,
              fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TriggerGaugeRow(label: String, value: Float, color: Color) {
  Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Row(
      horizontalArrangement = Arrangement.SpaceBetween,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
      Text(
        text = String.format(Locale.US, "%.2f", value),
        style = MaterialTheme.typography.labelSmall,
        color = color,
      )
    }
    LinearProgressIndicator(
      progress = { value.coerceIn(0f, 1f) },
      color = color,
      trackColor = GraphiteCard,
      modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
    )
  }
}

@Composable
private fun EventLogCard(
  logs: List<TvEventLogEntry>,
  onClear: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = CarbonSurface,
    shape = RoundedCornerShape(18.dp),
    modifier = modifier.border(1.dp, GunmetalBorder, RoundedCornerShape(18.dp)),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Live Event Translation Log",
          style = MaterialTheme.typography.titleMedium,
          color = TextPrimary,
        )
        OutlinedButton(onClick = onClear) {
          Text("Clear", style = MaterialTheme.typography.labelMedium)
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      if (logs.isEmpty()) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.fillMaxSize(),
        ) {
          Text(
            text = "Press buttons on the connected phone controller to inspect real translated events.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
          )
        }
      } else {
        LazyColumn(
          verticalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          items(logs, key = { it.id }) { item ->
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(8.dp))
                  .background(GraphiteCard)
                  .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                  text = "${item.eventName} • ${item.backend}",
                  style = MaterialTheme.typography.labelMedium,
                  color = TextPrimary,
                )
                Text(
                  text = "${item.timestampLabel} — ${item.note}",
                  style = MaterialTheme.typography.labelSmall,
                  color = TextSecondary,
                )
              }
              Text(
                text = if (item.delivered) "DELIVERED" else "BLOCKED",
                style = MaterialTheme.typography.labelSmall,
                color = if (item.delivered) EmeraldGlow else CrimsonAlert,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
    }
  }
}
