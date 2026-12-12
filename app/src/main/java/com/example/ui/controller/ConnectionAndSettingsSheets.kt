package com.example.ui.controller

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.gamepad.ConnectionStatus
import com.example.gamepad.ControllerSettings
import com.example.gamepad.DiscoveredTvDevice
import com.example.gamepad.GamepadProtocol
import com.example.gamepad.LinkTelemetry
import com.example.network.LocalWifiInfo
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
import kotlin.math.roundToInt

@Composable
fun WifiConnectionDialog(
  wifiInfo: LocalWifiInfo,
  telemetry: LinkTelemetry,
  discoveredDevices: List<DiscoveredTvDevice>,
  isScanning: Boolean,
  discoveryError: String?,
  savedIp: String,
  savedPort: Int,
  onStartScan: () -> Unit,
  onConnectManual: (String, Int, String?) -> Unit,
  onDisconnect: () -> Unit,
  onDismiss: () -> Unit,
) {
  var ipInput by remember(savedIp) { mutableStateOf(savedIp) }
  var portInput by remember(savedPort) { mutableStateOf(savedPort.toString()) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = CarbonSurface,
      shape = RoundedCornerShape(24.dp),
      modifier =
        Modifier.fillMaxWidth(0.92f)
          .heightIn(max = 560.dp)
          .border(1.dp, GunmetalBorder, RoundedCornerShape(24.dp)),
    ) {
      Column(
        modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Header
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.WifiFind,
              contentDescription = null,
              tint = CyberCyan,
            )
            Column {
              Text(
                text = "Wi-Fi TV Connection",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
              )
              Text(
                text =
                  if (wifiInfo.isWifiConnected) {
                    "Phone Wi-Fi IP: ${wifiInfo.localIpAddress ?: "Active"} • No Bluetooth"
                  } else {
                    stringResource(R.string.wifi_not_connected)
                  },
                style = MaterialTheme.typography.labelMedium,
                color = if (wifiInfo.isWifiConnected) EmeraldGlow else CrimsonAlert,
              )
            }
          }
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.cd_back),
              tint = TextSecondary,
            )
          }
        }

        // Active link status card
        if (telemetry.status != ConnectionStatus.DISCONNECTED || telemetry.lastError != null) {
          val badgeColor =
            when (telemetry.status) {
              ConnectionStatus.CONNECTED -> EmeraldGlow
              ConnectionStatus.DISCONNECTED -> CrimsonAlert
              else -> AmberSignal
            }
          Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(GraphiteCard)
                .border(1.dp, badgeColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(badgeColor))
                Text(
                  text = "${telemetry.status.name} • ${telemetry.targetName ?: telemetry.targetIp ?: ""}",
                  style = MaterialTheme.typography.titleMedium,
                  color = TextPrimary,
                )
              }
              if (telemetry.status != ConnectionStatus.DISCONNECTED) {
                OutlinedButton(
                  onClick = onDisconnect,
                  modifier = Modifier.testTag("disconnect_tv_btn"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.LinkOff,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Disconnect")
                }
              }
            }

            if (telemetry.status == ConnectionStatus.CONNECTED) {
              Text(
                text =
                  "RTT: ${telemetry.rttMs ?: "--"} ms  |  Sent: ${telemetry.packetsSent}  |  TV Delivered: ${telemetry.tvDeliveredCount}  |  Blocked: ${telemetry.tvBlockedCrossAppCount}",
                style = MaterialTheme.typography.labelMedium,
                color = CyberCyan,
              )
              telemetry.tvDeliveryCapability?.let { cap ->
                Text(
                  text = cap.title,
                  style = MaterialTheme.typography.labelLarge,
                  color = EmeraldGlow,
                )
                Text(
                  text = cap.detail,
                  style = MaterialTheme.typography.bodyMedium,
                  color = TextSecondary,
                )
              }
            }

            telemetry.lastError?.let { err ->
              Text(
                text = err,
                style = MaterialTheme.typography.bodyMedium,
                color = CrimsonAlert,
              )
            }
          }
        }

        // Discovered Android TVs on LAN
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Discovered TVs on Same Wi-Fi",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
          )
          OutlinedButton(
            onClick = onStartScan,
            modifier = Modifier.testTag("scan_tv_btn"),
          ) {
            if (isScanning) {
              CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = CyberCyan,
                modifier = Modifier.size(14.dp),
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (isScanning) "Scanning…" else "Scan Wi-Fi")
          }
        }

        discoveryError?.let { err ->
          Text(
            text = err,
            style = MaterialTheme.typography.bodyMedium,
            color = CrimsonAlert,
          )
        }

        if (discoveredDevices.isEmpty()) {
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(GraphiteCard.copy(alpha = 0.65f))
                .border(1.dp, GunmetalBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
          ) {
            Text(
              text =
                "Open Shiina Gamepad on your Android TV and switch it to TV Receiver mode on the same Wi-Fi network. Discovered TVs will appear here automatically, or enter the TV's IP below.",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
          }
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            discoveredDevices.forEach { device ->
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GraphiteCard)
                    .border(1.dp, GunmetalBorder, RoundedCornerShape(14.dp))
                    .clickable {
                      ipInput = device.hostAddress
                      portInput = device.udpPort.toString()
                      onConnectManual(device.hostAddress, device.udpPort, device.name)
                    }
                    .padding(12.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = EmeraldGlow,
                  )
                  Column {
                    Text(
                      text = device.name,
                      style = MaterialTheme.typography.titleMedium,
                      color = TextPrimary,
                    )
                    Text(
                      text = "${device.hostAddress}:${device.udpPort} • ${device.discoverySource}",
                      style = MaterialTheme.typography.labelMedium,
                      color = CyberCyan,
                    )
                  }
                }
                Text(
                  text = "CONNECT",
                  style = MaterialTheme.typography.labelLarge,
                  color = EmeraldGlow,
                )
              }
            }
          }
        }

        HorizontalDivider(color = GunmetalBorder)

        // Manual IP Connection
        Text(
          text = "Manual IP Connection",
          style = MaterialTheme.typography.titleMedium,
          color = TextPrimary,
        )

        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth(),
        ) {
          OutlinedTextField(
            value = ipInput,
            onValueChange = { ipInput = it },
            label = { Text("TV Wi-Fi IP Address") },
            placeholder = { Text("192.168.1.50") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CyberCyan,
                unfocusedBorderColor = GunmetalBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
            modifier = Modifier.weight(2.2f).testTag("manual_ip_input"),
          )

          OutlinedTextField(
            value = portInput,
            onValueChange = { portInput = it.filter(Char::isDigit).take(5) },
            label = { Text("UDP Port") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CyberCyan,
                unfocusedBorderColor = GunmetalBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
            modifier = Modifier.weight(1f).testTag("manual_port_input"),
          )
        }

        Button(
          onClick = {
            val rawPort =
              portInput.toIntOrNull()?.coerceIn(1024, 65535) ?: GamepadProtocol.GAMEPAD_UDP_PORT
            val parsed = com.example.network.WifiNetworkHelper.parseHostAndPort(ipInput, rawPort)
            ipInput = parsed.host
            portInput = parsed.port.toString()
            onConnectManual(parsed.host, parsed.port, null)
          },
          colors =
            ButtonDefaults.buttonColors(
              containerColor = EmeraldCore,
              contentColor = ObsidianBlack,
            ),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("manual_connect_btn"),
        ) {
          Icon(imageVector = Icons.Rounded.Wifi, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Connect Over Local Wi-Fi",
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }
    }
  }
}

@Composable
fun ControllerSettingsDialog(
  settings: ControllerSettings,
  onSettingsChanged: (ControllerSettings) -> Unit,
  onSwitchToTvMode: () -> Unit,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = CarbonSurface,
      shape = RoundedCornerShape(24.dp),
      modifier =
        Modifier.fillMaxWidth(0.88f)
          .border(1.dp, GunmetalBorder, RoundedCornerShape(24.dp)),
    ) {
      Column(
        modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Controller Tuning",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
          )
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.cd_back),
              tint = TextSecondary,
            )
          }
        }

        // Stick Deadzone Slider
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(14.dp))
              .background(GraphiteCard)
              .padding(14.dp),
        ) {
          Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Analog Stick Deadzone",
              style = MaterialTheme.typography.titleMedium,
              color = TextPrimary,
            )
            Text(
              text = "${(settings.stickDeadzone * 100).roundToInt()}%",
              style = MaterialTheme.typography.labelMedium,
              color = CyberCyan,
            )
          }
          Slider(
            value = settings.stickDeadzone,
            onValueChange = { onSettingsChanged(settings.copy(stickDeadzone = it)) },
            valueRange = 0f..0.25f,
            colors =
              SliderDefaults.colors(
                thumbColor = EmeraldGlow,
                activeTrackColor = EmeraldCore,
              ),
          )
        }

        SettingSwitchRow(
          title = "Mechanical Haptic Feedback",
          subtitle = "Pulse vibration on buttons, L3/R3, and triggers",
          checked = settings.hapticsEnabled,
          onCheckedChange = { onSettingsChanged(settings.copy(hapticsEnabled = it)) },
        )

        SettingSwitchRow(
          title = "Live Axis Telemetry Bar",
          subtitle = "Show real-time joystick & button readout in HUD",
          checked = settings.showTelemetryStrip,
          onCheckedChange = { onSettingsChanged(settings.copy(showTelemetryStrip = it)) },
        )

        SettingSwitchRow(
          title = "Auto-Reconnect on Drop",
          subtitle = "Automatically re-handshake if Wi-Fi link stalls",
          checked = settings.autoReconnect,
          onCheckedChange = { onSettingsChanged(settings.copy(autoReconnect = it)) },
        )

        OutlinedButton(
          onClick = {
            onDismiss()
            onSwitchToTvMode()
          },
          modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Icon(imageVector = Icons.Rounded.Tv, contentDescription = null, tint = CyberCyan)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Switch Device to TV Receiver Mode", color = TextPrimary)
        }
      }
    }
  }
}

@Composable
private fun SettingSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(GraphiteCard)
        .padding(horizontal = 14.dp, vertical = 10.dp),
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
      Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = ObsidianBlack,
          checkedTrackColor = EmeraldGlow,
          uncheckedTrackColor = ElevatedBezel,
        ),
    )
  }
}
