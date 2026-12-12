package com.example.ui.controller

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.gamepad.ConnectionStatus
import com.example.gamepad.ControllerSettings
import com.example.gamepad.GamepadButton
import com.example.gamepad.GamepadState
import com.example.gamepad.LinkTelemetry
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

@Composable
fun GamepadControllerScreen(
  gamepadState: GamepadState,
  telemetry: LinkTelemetry,
  settings: ControllerSettings,
  isLandscapeLocked: Boolean,
  onButtonChanged: (GamepadButton, Boolean) -> Unit,
  onDpadSetChanged: (Set<GamepadButton>) -> Unit,
  onAbxySetChanged: (Set<GamepadButton>) -> Unit,
  onLeftStickMoved: (Float, Float) -> Unit,
  onRightStickMoved: (Float, Float) -> Unit,
  onLeftTriggerChanged: (Float) -> Unit,
  onRightTriggerChanged: (Float) -> Unit,
  onOpenConnectionSheet: () -> Unit,
  onOpenSettingsSheet: () -> Unit,
  onToggleHaptics: () -> Unit,
  onToggleLandscapeLock: () -> Unit,
  onSwitchToTvReceiver: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val configuration = LocalConfiguration.current
  val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(ObsidianBlack)
        .drawBehind {
          // Ambient matte carbon chassis backdrop with ergonomic handle contours
          drawRect(
            brush =
              Brush.radialGradient(
                colors = listOf(Color(0xFF171F2E), ObsidianBlack),
                center = Offset(size.width * 0.5f, size.height * 0.45f),
                radius = maxOf(size.width, size.height) * 0.8f,
              ),
          )

          val w = size.width
          val h = size.height

          // Sculpted controller faceplate contour
          val shellPath =
            Path().apply {
              moveTo(w * 0.14f, h * 0.14f)
              cubicTo(w * 0.30f, h * 0.08f, w * 0.70f, h * 0.08f, w * 0.86f, h * 0.14f)
              cubicTo(w * 0.96f, h * 0.22f, w * 0.98f, h * 0.72f, w * 0.88f, h * 0.94f)
              cubicTo(w * 0.80f, h * 0.99f, w * 0.72f, h * 0.86f, w * 0.66f, h * 0.76f)
              lineTo(w * 0.34f, h * 0.76f)
              cubicTo(w * 0.28f, h * 0.86f, w * 0.20f, h * 0.99f, w * 0.12f, h * 0.94f)
              cubicTo(w * 0.02f, h * 0.72f, w * 0.04f, h * 0.22f, w * 0.14f, h * 0.14f)
              close()
            }

          drawPath(
            path = shellPath,
            brush =
              Brush.verticalGradient(
                colors = listOf(Color(0xFF1A2231), Color(0xFF111620), Color(0xFF0C1017)),
              ),
          )
          drawPath(
            path = shellPath,
            color = GunmetalBorder.copy(alpha = 0.45f),
            style = Stroke(width = 1.5.dp.toPx()),
          )

          // Micro-dot textured lower grip zones
          val dotColor = Color(0xFF2B364A).copy(alpha = 0.42f)
          for (row in 0..4) {
            for (col in 0..3) {
              val lx = w * (0.08f + col * 0.022f)
              val rx = w * (0.92f - col * 0.022f)
              val gy = h * (0.72f + row * 0.036f)
              drawCircle(dotColor, radius = 1.4.dp.toPx(), center = Offset(lx, gy))
              drawCircle(dotColor, radius = 1.4.dp.toPx(), center = Offset(rx, gy))
            }
          }
        }
        .windowInsetsPadding(WindowInsets.safeDrawing),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
      ControllerTopHud(
        gamepadState = gamepadState,
        telemetry = telemetry,
        settings = settings,
        isLandscapeLocked = isLandscapeLocked,
        onOpenConnectionSheet = onOpenConnectionSheet,
        onOpenSettingsSheet = onOpenSettingsSheet,
        onToggleHaptics = onToggleHaptics,
        onToggleLandscapeLock = onToggleLandscapeLock,
        onSwitchToTvReceiver = onSwitchToTvReceiver,
      )

      Spacer(modifier = Modifier.height(4.dp))

      BoxWithConstraints(
        modifier = Modifier.weight(1f).fillMaxWidth(),
      ) {
        if (isLandscape || maxWidth > maxHeight) {
          LandscapeXboxBody(
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            gamepadState = gamepadState,
            telemetry = telemetry,
            settings = settings,
            onButtonChanged = onButtonChanged,
            onDpadSetChanged = onDpadSetChanged,
            onAbxySetChanged = onAbxySetChanged,
            onLeftStickMoved = onLeftStickMoved,
            onRightStickMoved = onRightStickMoved,
            onLeftTriggerChanged = onLeftTriggerChanged,
            onRightTriggerChanged = onRightTriggerChanged,
          )
        } else {
          PortraitXboxBody(
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            gamepadState = gamepadState,
            telemetry = telemetry,
            settings = settings,
            onButtonChanged = onButtonChanged,
            onDpadSetChanged = onDpadSetChanged,
            onAbxySetChanged = onAbxySetChanged,
            onLeftStickMoved = onLeftStickMoved,
            onRightStickMoved = onRightStickMoved,
            onLeftTriggerChanged = onLeftTriggerChanged,
            onRightTriggerChanged = onRightTriggerChanged,
          )
        }
      }
    }
  }
}

@Composable
private fun ControllerTopHud(
  gamepadState: GamepadState,
  telemetry: LinkTelemetry,
  settings: ControllerSettings,
  isLandscapeLocked: Boolean,
  onOpenConnectionSheet: () -> Unit,
  onOpenSettingsSheet: () -> Unit,
  onToggleHaptics: () -> Unit,
  onToggleLandscapeLock: () -> Unit,
  onSwitchToTvReceiver: () -> Unit,
) {
  val statusColor =
    when (telemetry.status) {
      ConnectionStatus.CONNECTED -> EmeraldGlow
      ConnectionStatus.DISCOVERING,
      ConnectionStatus.CONNECTING,
      ConnectionStatus.RECONNECTING -> AmberSignal
      ConnectionStatus.DISCONNECTED -> CrimsonAlert
    }

  val statusText =
    when (telemetry.status) {
      ConnectionStatus.CONNECTED ->
        buildString {
          append(telemetry.targetName ?: telemetry.targetIp ?: "TV")
          telemetry.rttMs?.let { append(" • ${it}ms") }
        }
      ConnectionStatus.DISCOVERING -> stringResource(R.string.status_discovering)
      ConnectionStatus.CONNECTING -> stringResource(R.string.status_connecting)
      ConnectionStatus.RECONNECTING -> stringResource(R.string.status_reconnecting)
      ConnectionStatus.DISCONNECTED -> "Connect Wi-Fi TV"
    }

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
    modifier = Modifier.fillMaxWidth().height(48.dp),
  ) {
    // Connection Status & TV Discovery Pill
    Surface(
      color = GraphiteCard.copy(alpha = 0.92f),
      shape = RoundedCornerShape(24.dp),
      modifier =
        Modifier.height(40.dp)
          .clip(RoundedCornerShape(24.dp))
          .border(1.dp, statusColor.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
          .clickable(onClick = onOpenConnectionSheet)
          .testTag("connection_pill"),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(8.dp).clip(CircleShape).background(statusColor),
        )
        Icon(
          imageVector =
            if (telemetry.status == ConnectionStatus.CONNECTED) Icons.Rounded.Wifi
            else Icons.Rounded.WifiOff,
          contentDescription = stringResource(R.string.cd_connection_settings),
          tint = statusColor,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = statusText,
          style = MaterialTheme.typography.labelMedium,
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    // Optional live telemetry strip on wider screens
    if (settings.showTelemetryStrip) {
      val activeLabels =
        gamepadState.pressedButtons().joinToString(" ") { it.label }.ifEmpty { "IDLE" }
      Surface(
        color = CarbonSurface.copy(alpha = 0.8f),
        shape = RoundedCornerShape(14.dp),
        modifier =
          Modifier.weight(1f, fill = false)
            .padding(horizontal = 8.dp)
            .border(1.dp, GunmetalBorder.copy(alpha = 0.6f), RoundedCornerShape(14.dp)),
      ) {
        Text(
          text =
            String.format(
              Locale.US,
              "L(%.2f,%.2f) R(%.2f,%.2f) [%s]",
              gamepadState.leftX,
              gamepadState.leftY,
              gamepadState.rightX,
              gamepadState.rightY,
              activeLabels,
            ),
          style = MaterialTheme.typography.labelSmall,
          color = CyberCyan,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    }

    // Utility icon buttons (48dp touch targets)
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(
        onClick = onToggleHaptics,
        modifier = Modifier.size(48.dp).testTag("toggle_haptics_btn"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Vibration,
          contentDescription = stringResource(R.string.cd_haptics_toggle),
          tint = if (settings.hapticsEnabled) EmeraldGlow else TextMuted,
        )
      }
      IconButton(
        onClick = onToggleLandscapeLock,
        modifier = Modifier.size(48.dp).testTag("toggle_landscape_btn"),
      ) {
        Icon(
          imageVector = Icons.Rounded.ScreenRotation,
          contentDescription = stringResource(R.string.cd_lock_landscape),
          tint = if (isLandscapeLocked) CyberCyan else TextSecondary,
        )
      }
      IconButton(
        onClick = onOpenSettingsSheet,
        modifier = Modifier.size(48.dp).testTag("controller_settings_btn"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = stringResource(R.string.cd_controller_settings),
          tint = TextSecondary,
        )
      }
      Surface(
        color = ElevatedBezel,
        shape = RoundedCornerShape(12.dp),
        modifier =
          Modifier.height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, GunmetalBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onSwitchToTvReceiver)
            .testTag("switch_to_tv_btn"),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          modifier = Modifier.padding(horizontal = 10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Tv,
            contentDescription = stringResource(R.string.cd_switch_mode),
            tint = CyberCyan,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "TV",
            style = MaterialTheme.typography.labelMedium,
            color = TextPrimary,
          )
        }
      }
    }
  }
}

@Composable
private fun LandscapeXboxBody(
  maxWidth: androidx.compose.ui.unit.Dp,
  maxHeight: androidx.compose.ui.unit.Dp,
  gamepadState: GamepadState,
  telemetry: LinkTelemetry,
  settings: ControllerSettings,
  onButtonChanged: (GamepadButton, Boolean) -> Unit,
  onDpadSetChanged: (Set<GamepadButton>) -> Unit,
  onAbxySetChanged: (Set<GamepadButton>) -> Unit,
  onLeftStickMoved: (Float, Float) -> Unit,
  onRightStickMoved: (Float, Float) -> Unit,
  onLeftTriggerChanged: (Float) -> Unit,
  onRightTriggerChanged: (Float) -> Unit,
) {
  val stickSize = (minOf(maxHeight * 0.36f, maxWidth * 0.18f)).coerceIn(96.dp, 148.dp)
  val dpadSize = (minOf(maxHeight * 0.34f, maxWidth * 0.17f)).coerceIn(96.dp, 144.dp)
  val abxySize = (minOf(maxHeight * 0.42f, maxWidth * 0.21f)).coerceIn(114.dp, 168.dp)
  val shoulderWidth = (maxWidth * 0.22f).coerceIn(128.dp, 210.dp)

  Row(
    modifier = Modifier.fillMaxSize(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // LEFT ERGONOMIC ZONE: L2/L1 Top, Left Stick (upper-left), D-Pad (lower-inner-left)
    Column(
      modifier = Modifier.weight(1.15f).fillMaxHeight(),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      ShoulderClusterControl(
        triggerLabel = stringResource(R.string.btn_l2),
        bumperButton = GamepadButton.L1,
        triggerValue = gamepadState.leftTrigger,
        isBumperPressed = gamepadState.isPressed(GamepadButton.L1),
        isLeftSide = true,
        width = shoulderWidth,
        onTriggerChanged = onLeftTriggerChanged,
        onBumperChanged = { onButtonChanged(GamepadButton.L1, it) },
      )

      Row(
        modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Upper-left Xbox Left Stick + L3
        Box(
          contentAlignment = Alignment.TopCenter,
          modifier = Modifier.fillMaxHeight().padding(top = 4.dp),
        ) {
          AnalogStickWithClick(
            stickTag = "left_stick",
            clickButton = GamepadButton.L3,
            axisX = gamepadState.leftX,
            axisY = gamepadState.leftY,
            isClickPressed = gamepadState.isPressed(GamepadButton.L3),
            deadzone = settings.stickDeadzone,
            accentColor = CyberCyan,
            stickDiameter = stickSize,
            onStickMove = onLeftStickMoved,
            onClickChanged = { onButtonChanged(GamepadButton.L3, it) },
          )
        }

        // Lower-inner D-Pad
        Box(
          contentAlignment = Alignment.BottomCenter,
          modifier = Modifier.fillMaxHeight().padding(bottom = 8.dp),
        ) {
          XboxDpadControl(
            upPressed = gamepadState.isPressed(GamepadButton.DPAD_UP),
            downPressed = gamepadState.isPressed(GamepadButton.DPAD_DOWN),
            leftPressed = gamepadState.isPressed(GamepadButton.DPAD_LEFT),
            rightPressed = gamepadState.isPressed(GamepadButton.DPAD_RIGHT),
            diameter = dpadSize,
            onDpadChanged = onDpadSetChanged,
          )
        }
      }
    }

    // CENTER CONSOLE: Guide Orb, Select (View), Start (Menu)
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.width(142.dp).fillMaxHeight(),
    ) {
      CenterConsoleControl(
        selectPressed = gamepadState.isPressed(GamepadButton.SELECT),
        guidePressed = gamepadState.isPressed(GamepadButton.GUIDE),
        startPressed = gamepadState.isPressed(GamepadButton.START),
        connectionStatus = telemetry.status,
        onSelectChanged = { onButtonChanged(GamepadButton.SELECT, it) },
        onGuideChanged = { onButtonChanged(GamepadButton.GUIDE, it) },
        onStartChanged = { onButtonChanged(GamepadButton.START, it) },
      )
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = "SHIINA",
        style = MaterialTheme.typography.labelSmall,
        color = TextMuted,
      )
    }

    // RIGHT ERGONOMIC ZONE: R2/R1 Top, Right Stick (lower-inner-right), ABXY Diamond (upper-right)
    Column(
      modifier = Modifier.weight(1.15f).fillMaxHeight(),
      horizontalAlignment = Alignment.End,
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      ShoulderClusterControl(
        triggerLabel = stringResource(R.string.btn_r2),
        bumperButton = GamepadButton.R1,
        triggerValue = gamepadState.rightTrigger,
        isBumperPressed = gamepadState.isPressed(GamepadButton.R1),
        isLeftSide = false,
        width = shoulderWidth,
        onTriggerChanged = onRightTriggerChanged,
        onBumperChanged = { onButtonChanged(GamepadButton.R1, it) },
      )

      Row(
        modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Lower-inner Right Stick + R3
        Box(
          contentAlignment = Alignment.BottomCenter,
          modifier = Modifier.fillMaxHeight().padding(bottom = 2.dp),
        ) {
          AnalogStickWithClick(
            stickTag = "right_stick",
            clickButton = GamepadButton.R3,
            axisX = gamepadState.rightX,
            axisY = gamepadState.rightY,
            isClickPressed = gamepadState.isPressed(GamepadButton.R3),
            deadzone = settings.stickDeadzone,
            accentColor = EmeraldGlow,
            stickDiameter = stickSize,
            onStickMove = onRightStickMoved,
            onClickChanged = { onButtonChanged(GamepadButton.R3, it) },
          )
        }

        // Upper-right A/B/X/Y Diamond
        Box(
          contentAlignment = Alignment.TopCenter,
          modifier = Modifier.fillMaxHeight().padding(top = 2.dp),
        ) {
          AbxyDiamondCluster(
            aPressed = gamepadState.isPressed(GamepadButton.A),
            bPressed = gamepadState.isPressed(GamepadButton.B),
            xPressed = gamepadState.isPressed(GamepadButton.X),
            yPressed = gamepadState.isPressed(GamepadButton.Y),
            clusterSize = abxySize,
            onButtonsChanged = onAbxySetChanged,
          )
        }
      }
    }
  }
}

@Composable
private fun PortraitXboxBody(
  maxWidth: androidx.compose.ui.unit.Dp,
  maxHeight: androidx.compose.ui.unit.Dp,
  gamepadState: GamepadState,
  telemetry: LinkTelemetry,
  settings: ControllerSettings,
  onButtonChanged: (GamepadButton, Boolean) -> Unit,
  onDpadSetChanged: (Set<GamepadButton>) -> Unit,
  onAbxySetChanged: (Set<GamepadButton>) -> Unit,
  onLeftStickMoved: (Float, Float) -> Unit,
  onRightStickMoved: (Float, Float) -> Unit,
  onLeftTriggerChanged: (Float) -> Unit,
  onRightTriggerChanged: (Float) -> Unit,
) {
  val stickSize = (minOf(maxWidth * 0.30f, maxHeight * 0.22f)).coerceIn(92.dp, 128.dp)
  val dpadSize = (minOf(maxWidth * 0.30f, maxHeight * 0.22f)).coerceIn(92.dp, 128.dp)
  val abxySize = (minOf(maxWidth * 0.34f, maxHeight * 0.25f)).coerceIn(108.dp, 148.dp)
  val shoulderWidth = (maxWidth * 0.42f).coerceIn(120.dp, 180.dp)

  Column(
    verticalArrangement = Arrangement.SpaceBetween,
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
  ) {
    // Shoulders
    Row(
      horizontalArrangement = Arrangement.SpaceBetween,
      modifier = Modifier.fillMaxWidth(),
    ) {
      ShoulderClusterControl(
        triggerLabel = stringResource(R.string.btn_l2),
        bumperButton = GamepadButton.L1,
        triggerValue = gamepadState.leftTrigger,
        isBumperPressed = gamepadState.isPressed(GamepadButton.L1),
        isLeftSide = true,
        width = shoulderWidth,
        onTriggerChanged = onLeftTriggerChanged,
        onBumperChanged = { onButtonChanged(GamepadButton.L1, it) },
      )
      ShoulderClusterControl(
        triggerLabel = stringResource(R.string.btn_r2),
        bumperButton = GamepadButton.R1,
        triggerValue = gamepadState.rightTrigger,
        isBumperPressed = gamepadState.isPressed(GamepadButton.R1),
        isLeftSide = false,
        width = shoulderWidth,
        onTriggerChanged = onRightTriggerChanged,
        onBumperChanged = { onButtonChanged(GamepadButton.R1, it) },
      )
    }

    // Center Console
    CenterConsoleControl(
      selectPressed = gamepadState.isPressed(GamepadButton.SELECT),
      guidePressed = gamepadState.isPressed(GamepadButton.GUIDE),
      startPressed = gamepadState.isPressed(GamepadButton.START),
      connectionStatus = telemetry.status,
      onSelectChanged = { onButtonChanged(GamepadButton.SELECT, it) },
      onGuideChanged = { onButtonChanged(GamepadButton.GUIDE, it) },
      onStartChanged = { onButtonChanged(GamepadButton.START, it) },
    )

    // Upper Deck: Left Stick + ABXY
    Row(
      horizontalArrangement = Arrangement.SpaceAround,
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxWidth(),
    ) {
      AnalogStickWithClick(
        stickTag = "left_stick",
        clickButton = GamepadButton.L3,
        axisX = gamepadState.leftX,
        axisY = gamepadState.leftY,
        isClickPressed = gamepadState.isPressed(GamepadButton.L3),
        deadzone = settings.stickDeadzone,
        accentColor = CyberCyan,
        stickDiameter = stickSize,
        onStickMove = onLeftStickMoved,
        onClickChanged = { onButtonChanged(GamepadButton.L3, it) },
      )
      AbxyDiamondCluster(
        aPressed = gamepadState.isPressed(GamepadButton.A),
        bPressed = gamepadState.isPressed(GamepadButton.B),
        xPressed = gamepadState.isPressed(GamepadButton.X),
        yPressed = gamepadState.isPressed(GamepadButton.Y),
        clusterSize = abxySize,
        onButtonsChanged = onAbxySetChanged,
      )
    }

    // Lower Deck: D-Pad + Right Stick
    Row(
      horizontalArrangement = Arrangement.SpaceAround,
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxWidth(),
    ) {
      XboxDpadControl(
        upPressed = gamepadState.isPressed(GamepadButton.DPAD_UP),
        downPressed = gamepadState.isPressed(GamepadButton.DPAD_DOWN),
        leftPressed = gamepadState.isPressed(GamepadButton.DPAD_LEFT),
        rightPressed = gamepadState.isPressed(GamepadButton.DPAD_RIGHT),
        diameter = dpadSize,
        onDpadChanged = onDpadSetChanged,
      )
      AnalogStickWithClick(
        stickTag = "right_stick",
        clickButton = GamepadButton.R3,
        axisX = gamepadState.rightX,
        axisY = gamepadState.rightY,
        isClickPressed = gamepadState.isPressed(GamepadButton.R3),
        deadzone = settings.stickDeadzone,
        accentColor = EmeraldGlow,
        stickDiameter = stickSize,
        onStickMove = onRightStickMoved,
        onClickChanged = { onButtonChanged(GamepadButton.R3, it) },
      )
    }
  }
}
