package com.example.ui.controller

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gamepad.ConnectionStatus
import com.example.gamepad.GamepadButton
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
import com.example.ui.theme.XboxAmberY
import com.example.ui.theme.XboxBlueX
import com.example.ui.theme.XboxGreenA
import com.example.ui.theme.XboxRedB
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 360-degree analog thumbstick with independent PointerId multi-touch tracking,
 * concave cap shading, directional glow ring, and an adjacent tactile L3/R3 press switch.
 */
@Composable
fun AnalogStickWithClick(
  stickTag: String,
  clickButton: GamepadButton,
  axisX: Float,
  axisY: Float,
  isClickPressed: Boolean,
  deadzone: Float,
  accentColor: Color,
  stickDiameter: Dp,
  onStickMove: (Float, Float) -> Unit,
  onClickChanged: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestDeadzone by rememberUpdatedState(deadzone)
  val latestOnMove by rememberUpdatedState(onStickMove)

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier,
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier.size(stickDiameter)
          .testTag(stickTag)
          .semantics { contentDescription = "${stickTag.uppercase()} analog joystick" }
          .pointerInput(stickTag) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              down.consume()
              val activeId = down.id
              val center = Offset(size.width / 2f, size.height / 2f)
              val maxTravel = (size.width * 0.34f).coerceAtLeast(1f)

              fun publish(pos: Offset) {
                val out =
                  ControllerMath.computeStickAxes(
                    dx = pos.x - center.x,
                    dy = pos.y - center.y,
                    maxRadius = maxTravel,
                    deadzone = latestDeadzone,
                  )
                latestOnMove(out.x, out.y)
              }

              publish(down.position)

              while (true) {
                val event = awaitPointerEvent()
                val pointer = event.changes.firstOrNull { it.id == activeId } ?: break
                if (!pointer.pressed) {
                  pointer.consume()
                  break
                }
                pointer.consume()
                publish(pointer.position)
              }
              latestOnMove(0f, 0f)
            }
          },
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val travel = radius * 0.42f
        val magnitude = hypot(axisX, axisY).coerceIn(0f, 1f)

        // Recessed stick well
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(ObsidianBlack, Color(0xFF141B27), ElevatedBezel),
              center = center,
              radius = radius,
            ),
          radius = radius,
          center = center,
        )

        // Bezel ring & active telemetry arc
        drawCircle(
          color = if (magnitude > 0.02f || isClickPressed) accentColor.copy(alpha = 0.65f) else GunmetalBorder,
          radius = radius - 2.dp.toPx(),
          center = center,
          style = Stroke(width = 2.dp.toPx()),
        )

        // Subtle crosshairs inside socket
        drawLine(
          color = GunmetalBorder.copy(alpha = 0.35f),
          start = Offset(center.x - radius * 0.65f, center.y),
          end = Offset(center.x + radius * 0.65f, center.y),
          strokeWidth = 1.dp.toPx(),
        )
        drawLine(
          color = GunmetalBorder.copy(alpha = 0.35f),
          start = Offset(center.x, center.y - radius * 0.65f),
          end = Offset(center.x, center.y + radius * 0.65f),
          strokeWidth = 1.dp.toPx(),
        )

        // Stick shaft shadow
        val knobCenter =
          Offset(
            x = center.x + axisX * travel,
            y = center.y + axisY * travel,
          )
        drawLine(
          color = Color(0xFF06080C),
          start = center,
          end = knobCenter,
          strokeWidth = radius * 0.34f,
          cap = StrokeCap.Round,
        )

        // Thumbstick cap outer bevel
        val knobRadius = radius * 0.56f
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0xFF333E52), Color(0xFF1A212E), Color(0xFF0E131B)),
              center = Offset(knobCenter.x - knobRadius * 0.2f, knobCenter.y - knobRadius * 0.25f),
              radius = knobRadius * 1.25f,
            ),
          radius = knobRadius,
          center = knobCenter,
        )

        // Glowing rim when tilted or L3/R3 pressed
        if (magnitude > 0.02f || isClickPressed) {
          drawCircle(
            color = accentColor.copy(alpha = if (isClickPressed) 0.95f else 0.45f + 0.45f * magnitude),
            radius = knobRadius - 1.5.dp.toPx(),
            center = knobCenter,
            style = Stroke(width = if (isClickPressed) 3.dp.toPx() else 2.dp.toPx()),
          )
        }

        // Concave rubberized thumb dish
        val dishRadius = knobRadius * 0.72f
        drawCircle(
          brush =
            Brush.radialGradient(
              colors = listOf(Color(0xFF10151E), Color(0xFF1D2534)),
              center = Offset(knobCenter.x + dishRadius * 0.15f, knobCenter.y + dishRadius * 0.15f),
              radius = dishRadius,
            ),
          radius = dishRadius,
          center = knobCenter,
        )

        // Grip ring inside dish
        drawCircle(
          color = Color(0xFF3C4961).copy(alpha = 0.55f),
          radius = dishRadius * 0.78f,
          center = knobCenter,
          style = Stroke(width = 1.2.dp.toPx()),
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    TactileMicroButton(
      button = clickButton,
      isPressed = isClickPressed,
      accentColor = accentColor,
      onPressedChanged = onClickChanged,
      modifier = Modifier.testTag("button_${clickButton.name.lowercase()}"),
    )
  }
}

/**
 * Tactile multi-touch pill button used for L3, R3, VIEW (Select), and MENU (Start).
 */
@Composable
fun TactileMicroButton(
  button: GamepadButton,
  isPressed: Boolean,
  accentColor: Color,
  onPressedChanged: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  iconContent: (@Composable () -> Unit)? = null,
) {
  val latestCallback by rememberUpdatedState(onPressedChanged)
  val scale by animateFloatAsState(
    targetValue = if (isPressed) 0.92f else 1f,
    animationSpec = spring(stiffness = 750f),
    label = "micro_scale",
  )

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .scale(scale)
        .size(width = 56.dp, height = 34.dp)
        .clip(RoundedCornerShape(17.dp))
        .background(
          brush =
            Brush.verticalGradient(
              colors =
                if (isPressed) {
                  listOf(accentColor.copy(alpha = 0.35f), accentColor.copy(alpha = 0.18f))
                } else {
                  listOf(ElevatedBezel, GraphiteCard)
                },
            ),
        )
        .border(
          width = if (isPressed) 1.5.dp else 1.dp,
          color = if (isPressed) accentColor else GunmetalBorder,
          shape = RoundedCornerShape(17.dp),
        )
        .semantics { contentDescription = "${button.label} button" }
        .pointerInput(button) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val activeId = down.id
            latestCallback(true)
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == activeId } ?: break
              if (!change.pressed) {
                change.consume()
                break
              }
              change.consume()
            }
            latestCallback(false)
          }
        },
  ) {
    if (iconContent != null) {
      iconContent()
    } else {
      Text(
        text = button.label,
        style = MaterialTheme.typography.labelMedium,
        color = if (isPressed) accentColor else TextSecondary,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

/**
 * Realistic Xbox-style faceted 8-way D-Pad supporting both single taps and smooth directional slides.
 */
@Composable
fun XboxDpadControl(
  upPressed: Boolean,
  downPressed: Boolean,
  leftPressed: Boolean,
  rightPressed: Boolean,
  diameter: Dp,
  onDpadChanged: (Set<GamepadButton>) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestCallback by rememberUpdatedState(onDpadChanged)

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .size(diameter)
        .testTag("dpad_control")
        .semantics { contentDescription = "8-way directional pad" }
        .pointerInput("dpad") {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val activeId = down.id
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = minOf(size.width, size.height) / 2f

            fun updateFrom(pos: Offset) {
              val pressed =
                ControllerMath.computeDpadButtons(
                  dx = pos.x - center.x,
                  dy = pos.y - center.y,
                  radius = radius,
                )
              latestCallback(pressed)
            }

            updateFrom(down.position)

            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == activeId } ?: break
              if (!change.pressed) {
                change.consume()
                break
              }
              change.consume()
              updateFrom(change.position)
            }
            latestCallback(emptySet())
          }
        },
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val radius = size.minDimension / 2f
      val center = Offset(size.width / 2f, size.height / 2f)

      // Outer sunken dish
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(ObsidianBlack, Color(0xFF151C28), ElevatedBezel),
            center = center,
            radius = radius,
          ),
        radius = radius,
        center = center,
      )
      drawCircle(
        color = GunmetalBorder,
        radius = radius - 1.5.dp.toPx(),
        center = center,
        style = Stroke(width = 1.5.dp.toPx()),
      )

      // Faceted cross dimensions
      val armLength = radius * 0.78f
      val armThickness = radius * 0.56f
      val halfThick = armThickness / 2f
      val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())

      // Cross base shadow
      drawRoundRect(
        color = Color(0xFF0B0E14),
        topLeft = Offset(center.x - halfThick - 2.dp.toPx(), center.y - armLength - 1.dp.toPx()),
        size = Size(armThickness + 4.dp.toPx(), armLength * 2f + 4.dp.toPx()),
        cornerRadius = corner,
      )
      drawRoundRect(
        color = Color(0xFF0B0E14),
        topLeft = Offset(center.x - armLength - 2.dp.toPx(), center.y - halfThick - 1.dp.toPx()),
        size = Size(armLength * 2f + 4.dp.toPx(), armThickness + 4.dp.toPx()),
        cornerRadius = corner,
      )

      // Cross metallic body
      drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color(0xFF2B3548), Color(0xFF19202D))),
        topLeft = Offset(center.x - halfThick, center.y - armLength),
        size = Size(armThickness, armLength * 2f),
        cornerRadius = corner,
      )
      drawRoundRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF2B3548), Color(0xFF19202D))),
        topLeft = Offset(center.x - armLength, center.y - halfThick),
        size = Size(armLength * 2f, armThickness),
        cornerRadius = corner,
      )

      // Active directional arm highlights
      val armHighlightSize = armLength * 0.55f
      if (upPressed) {
        drawRoundRect(
          color = EmeraldCore.copy(alpha = 0.85f),
          topLeft = Offset(center.x - halfThick * 0.75f, center.y - armLength + 3.dp.toPx()),
          size = Size(armThickness * 0.75f, armHighlightSize),
          cornerRadius = corner,
        )
      }
      if (downPressed) {
        drawRoundRect(
          color = EmeraldCore.copy(alpha = 0.85f),
          topLeft = Offset(center.x - halfThick * 0.75f, center.y + armLength - armHighlightSize - 3.dp.toPx()),
          size = Size(armThickness * 0.75f, armHighlightSize),
          cornerRadius = corner,
        )
      }
      if (leftPressed) {
        drawRoundRect(
          color = EmeraldCore.copy(alpha = 0.85f),
          topLeft = Offset(center.x - armLength + 3.dp.toPx(), center.y - halfThick * 0.75f),
          size = Size(armHighlightSize, armThickness * 0.75f),
          cornerRadius = corner,
        )
      }
      if (rightPressed) {
        drawRoundRect(
          color = EmeraldCore.copy(alpha = 0.85f),
          topLeft = Offset(center.x + armLength - armHighlightSize - 3.dp.toPx(), center.y - halfThick * 0.75f),
          size = Size(armHighlightSize, armThickness * 0.75f),
          cornerRadius = corner,
        )
      }

      // Direction notches
      val tickLen = 6.dp.toPx()
      val tickOffset = armLength * 0.62f
      drawLine(
        color = if (upPressed) ObsidianBlack else TextMuted,
        start = Offset(center.x, center.y - tickOffset),
        end = Offset(center.x, center.y - tickOffset - tickLen),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
      )
      drawLine(
        color = if (downPressed) ObsidianBlack else TextMuted,
        start = Offset(center.x, center.y + tickOffset),
        end = Offset(center.x, center.y + tickOffset + tickLen),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
      )
      drawLine(
        color = if (leftPressed) ObsidianBlack else TextMuted,
        start = Offset(center.x - tickOffset, center.y),
        end = Offset(center.x - tickOffset - tickLen, center.y),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
      )
      drawLine(
        color = if (rightPressed) ObsidianBlack else TextMuted,
        start = Offset(center.x + tickOffset, center.y),
        end = Offset(center.x + tickOffset + tickLen, center.y),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
      )

      // Center pivot dimple
      drawCircle(
        color = Color(0xFF10151F),
        radius = radius * 0.16f,
        center = center,
      )
    }
  }
}

/**
 * Multi-touch Xbox A / B / X / Y diamond cluster.
 * Supports simultaneous multi-finger presses (e.g. A+X, B+Y) and smooth thumb slides across face buttons.
 */
@Composable
fun AbxyDiamondCluster(
  aPressed: Boolean,
  bPressed: Boolean,
  xPressed: Boolean,
  yPressed: Boolean,
  clusterSize: Dp,
  onButtonsChanged: (Set<GamepadButton>) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestCallback by rememberUpdatedState(onButtonsChanged)
  val activePointers = remember { mutableStateMapOf<PointerId, GamepadButton?>() }
  val boxSizeState = remember { mutableStateMapOf<String, IntSize>() }

  fun resolveButton(pos: Offset, boxSize: IntSize): GamepadButton? {
    if (boxSize.width <= 0 || boxSize.height <= 0) return null
    val w = boxSize.width.toFloat()
    val h = boxSize.height.toFloat()
    val radius = (minOf(w, h) * 0.22f)
    val hitRadius = radius * 1.38f

    val targets =
      listOf(
        GamepadButton.Y to Offset(w * 0.50f, h * 0.22f),
        GamepadButton.X to Offset(w * 0.22f, h * 0.50f),
        GamepadButton.B to Offset(w * 0.78f, h * 0.50f),
        GamepadButton.A to Offset(w * 0.50f, h * 0.78f),
      )

    var bestBtn: GamepadButton? = null
    var bestDist = Float.MAX_VALUE
    for ((btn, center) in targets) {
      val d = hypot(pos.x - center.x, pos.y - center.y)
      if (d <= hitRadius && d < bestDist) {
        bestDist = d
        bestBtn = btn
      }
    }
    return bestBtn
  }

  fun publishActive() {
    latestCallback(activePointers.values.filterNotNull().toSet())
  }

  Box(
    modifier =
      modifier
        .size(clusterSize)
        .testTag("abxy_cluster")
        .onSizeChanged { boxSizeState["size"] = it }
        .pointerInput("abxy_multi_touch") {
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent()
              val boxSize = boxSizeState["size"] ?: IntSize(size.width, size.height)
              var changed = false

              for (change in event.changes) {
                if (change.pressed) {
                  val mapped = resolveButton(change.position, boxSize)
                  if (activePointers[change.id] != mapped || !activePointers.containsKey(change.id)) {
                    activePointers[change.id] = mapped
                    changed = true
                  }
                  change.consume()
                } else {
                  if (activePointers.containsKey(change.id)) {
                    activePointers.remove(change.id)
                    changed = true
                  }
                }
              }
              if (changed) {
                publishActive()
              }
            }
          }
        },
  ) {
    val buttonSize = clusterSize * 0.36f
    val edgeOffset = clusterSize * 0.04f

    // Y - Top
    XboxJewelButton(
      label = "Y",
      accentColor = XboxAmberY,
      isPressed = yPressed,
      buttonSize = buttonSize,
      modifier =
        Modifier.align(Alignment.TopCenter)
          .offset(y = edgeOffset)
          .testTag("button_y"),
    )
    // X - Left
    XboxJewelButton(
      label = "X",
      accentColor = XboxBlueX,
      isPressed = xPressed,
      buttonSize = buttonSize,
      modifier =
        Modifier.align(Alignment.CenterStart)
          .offset(x = edgeOffset)
          .testTag("button_x"),
    )
    // B - Right
    XboxJewelButton(
      label = "B",
      accentColor = XboxRedB,
      isPressed = bPressed,
      buttonSize = buttonSize,
      modifier =
        Modifier.align(Alignment.CenterEnd)
          .offset(x = -edgeOffset)
          .testTag("button_b"),
    )
    // A - Bottom
    XboxJewelButton(
      label = "A",
      accentColor = XboxGreenA,
      isPressed = aPressed,
      buttonSize = buttonSize,
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .offset(y = -edgeOffset)
          .testTag("button_a"),
    )
  }
}

@Composable
private fun XboxJewelButton(
  label: String,
  accentColor: Color,
  isPressed: Boolean,
  buttonSize: Dp,
  modifier: Modifier = Modifier,
) {
  val scale by animateFloatAsState(
    targetValue = if (isPressed) 0.90f else 1f,
    animationSpec = spring(stiffness = 850f),
    label = "jewel_$label",
  )

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .scale(scale)
        .size(buttonSize)
        .semantics { contentDescription = "$label action button" }
        .clip(CircleShape)
        .background(
          brush =
            Brush.radialGradient(
              colors =
                if (isPressed) {
                  listOf(accentColor.copy(alpha = 0.55f), Color(0xFF141B26), ObsidianBlack)
                } else {
                  listOf(Color(0xFF283142), Color(0xFF131823), ObsidianBlack)
                },
              center = Offset(0.35f, 0.25f),
            ),
        )
        .border(
          width = if (isPressed) 2.2.dp else 1.4.dp,
          color = if (isPressed) accentColor else accentColor.copy(alpha = 0.55f),
          shape = CircleShape,
        ),
  ) {
    Text(
      text = label,
      color = if (isPressed) TextPrimary else accentColor,
      fontSize = (buttonSize.value * 0.42f).sp,
      fontWeight = FontWeight.Bold,
      style = MaterialTheme.typography.titleLarge,
    )
  }
}

/**
 * Shoulder trigger (LT / RT analog 0..1) stacked over Shoulder Bumper (LB / RB).
 */
@Composable
fun ShoulderClusterControl(
  triggerLabel: String,
  bumperButton: GamepadButton,
  triggerValue: Float,
  isBumperPressed: Boolean,
  isLeftSide: Boolean,
  width: Dp,
  onTriggerChanged: (Float) -> Unit,
  onBumperChanged: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestTriggerCallback by rememberUpdatedState(onTriggerChanged)
  val latestBumperCallback by rememberUpdatedState(onBumperChanged)

  val triggerTag = if (isLeftSide) "trigger_l2" else "trigger_r2"
  val bumperTag = if (isLeftSide) "button_l1" else "button_r1"
  val triggerActive = triggerValue > 0.03f
  val bumperScale by animateFloatAsState(
    targetValue = if (isBumperPressed) 0.94f else 1f,
    animationSpec = spring(stiffness = 800f),
    label = "bumper_$triggerLabel",
  )

  Column(
    verticalArrangement = Arrangement.spacedBy(6.dp),
    horizontalAlignment = if (isLeftSide) Alignment.Start else Alignment.End,
    modifier = modifier.width(width),
  ) {
    // Analog Trigger Paddle (L2 / R2)
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(48.dp)
          .testTag(triggerTag)
          .semantics { contentDescription = "$triggerLabel analog trigger" }
          .clip(
            RoundedCornerShape(
              topStart = if (isLeftSide) 20.dp else 10.dp,
              topEnd = if (isLeftSide) 10.dp else 20.dp,
              bottomStart = 10.dp,
              bottomEnd = 10.dp,
            ),
          )
          .background(
            brush =
              Brush.verticalGradient(
                listOf(
                  if (triggerActive) Color(0xFF183430) else ElevatedBezel,
                  CarbonSurface,
                ),
              ),
          )
          .border(
            width = if (triggerActive) 1.6.dp else 1.dp,
            color = if (triggerActive) CyberCyan else GunmetalBorder,
            shape =
              RoundedCornerShape(
                topStart = if (isLeftSide) 20.dp else 10.dp,
                topEnd = if (isLeftSide) 10.dp else 20.dp,
                bottomStart = 10.dp,
                bottomEnd = 10.dp,
              ),
          )
          .pointerInput(triggerTag) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              down.consume()
              val activeId = down.id

              fun update(pos: Offset) {
                val pull =
                  ControllerMath.computeAnalogTriggerValue(
                    localY = pos.y,
                    height = size.height.toFloat(),
                  )
                latestTriggerCallback(pull)
              }

              update(down.position)

              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == activeId } ?: break
                if (!change.pressed) {
                  change.consume()
                  break
                }
                change.consume()
                update(change.position)
              }
              latestTriggerCallback(0f)
            }
          },
    ) {
      // Live analog pressure fill bar
      Box(
        modifier =
          Modifier.fillMaxWidth(triggerValue.coerceIn(0f, 1f))
            .fillMaxHeight()
            .align(if (isLeftSide) Alignment.CenterStart else Alignment.CenterEnd)
            .background(
              Brush.horizontalGradient(
                listOf(CyberCyan.copy(alpha = 0.25f), EmeraldCore.copy(alpha = 0.45f)),
              ),
            ),
      )

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
      ) {
        Text(
          text = triggerLabel,
          style = MaterialTheme.typography.labelLarge,
          color = if (triggerActive) TextPrimary else TextSecondary,
        )
        Text(
          text = "${(triggerValue * 100).roundToInt()}%",
          style = MaterialTheme.typography.labelMedium,
          color = if (triggerActive) CyberCyan else TextMuted,
        )
      }
    }

    // Bumper Bar (L1 / R1)
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier.scale(bumperScale)
          .fillMaxWidth()
          .height(44.dp)
          .testTag(bumperTag)
          .semantics { contentDescription = "${bumperButton.label} shoulder bumper" }
          .clip(
            RoundedCornerShape(
              topStart = 8.dp,
              topEnd = 8.dp,
              bottomStart = if (isLeftSide) 16.dp else 8.dp,
              bottomEnd = if (isLeftSide) 8.dp else 16.dp,
            ),
          )
          .background(
            brush =
              Brush.verticalGradient(
                if (isBumperPressed) {
                  listOf(EmeraldCore.copy(alpha = 0.42f), Color(0xFF0E2B22))
                } else {
                  listOf(Color(0xFF283346), GraphiteCard)
                },
              ),
          )
          .border(
            width = if (isBumperPressed) 1.6.dp else 1.dp,
            color = if (isBumperPressed) EmeraldGlow else GunmetalBorder,
            shape =
              RoundedCornerShape(
                topStart = 8.dp,
                topEnd = 8.dp,
                bottomStart = if (isLeftSide) 16.dp else 8.dp,
                bottomEnd = if (isLeftSide) 8.dp else 16.dp,
              ),
          )
          .pointerInput(bumperTag) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              down.consume()
              val activeId = down.id
              latestBumperCallback(true)
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == activeId } ?: break
                if (!change.pressed) {
                  change.consume()
                  break
                }
                change.consume()
              }
              latestBumperCallback(false)
            }
          },
    ) {
      Text(
        text = bumperButton.label,
        style = MaterialTheme.typography.labelLarge,
        color = if (isBumperPressed) EmeraldGlow else TextPrimary,
      )
    }
  }
}

/**
 * Center Xbox-style Console: VIEW (Select), glowing Guide Orb, and MENU (Start).
 */
@Composable
fun CenterConsoleControl(
  selectPressed: Boolean,
  guidePressed: Boolean,
  startPressed: Boolean,
  connectionStatus: ConnectionStatus,
  onSelectChanged: (Boolean) -> Unit,
  onGuideChanged: (Boolean) -> Unit,
  onStartChanged: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestGuideCallback by rememberUpdatedState(onGuideChanged)
  val guideScale by animateFloatAsState(
    targetValue = if (guidePressed) 0.90f else 1f,
    animationSpec = spring(stiffness = 750f),
    label = "guide_orb",
  )

  val ringColor =
    when (connectionStatus) {
      ConnectionStatus.CONNECTED -> EmeraldGlow
      ConnectionStatus.CONNECTING,
      ConnectionStatus.DISCOVERING,
      ConnectionStatus.RECONNECTING -> AmberSignal
      ConnectionStatus.DISCONNECTED -> TextMuted
    }

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp),
    modifier = modifier,
  ) {
    // Glowing Xbox-style Guide Orb
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier.scale(guideScale)
          .size(62.dp)
          .testTag("button_guide")
          .semantics { contentDescription = "Guide home button" }
          .clip(CircleShape)
          .background(
            Brush.radialGradient(
              colors =
                if (guidePressed) {
                  listOf(EmeraldCore.copy(alpha = 0.55f), Color(0xFF151C28), ObsidianBlack)
                } else {
                  listOf(Color(0xFF283244), Color(0xFF131823), ObsidianBlack)
                },
            ),
          )
          .border(
            width = if (guidePressed) 2.5.dp else 2.dp,
            color = if (guidePressed) CyberCyan else ringColor,
            shape = CircleShape,
          )
          .pointerInput("guide") {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              down.consume()
              val activeId = down.id
              latestGuideCallback(true)
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == activeId } ?: break
                if (!change.pressed) {
                  change.consume()
                  break
                }
                change.consume()
              }
              latestGuideCallback(false)
            }
          },
    ) {
      Canvas(modifier = Modifier.size(32.dp)) {
        val w = size.width
        val h = size.height
        val glow = if (guidePressed) CyberCyan else ringColor
        // Stylized interlocking X / S emblem inside Guide orb
        drawCircle(
          color = glow.copy(alpha = 0.25f),
          radius = w * 0.48f,
          style = Stroke(width = 1.6.dp.toPx()),
        )
        drawLine(
          color = glow,
          start = Offset(w * 0.24f, h * 0.24f),
          end = Offset(w * 0.76f, h * 0.76f),
          strokeWidth = 3.dp.toPx(),
          cap = StrokeCap.Round,
        )
        drawLine(
          color = glow,
          start = Offset(w * 0.76f, h * 0.24f),
          end = Offset(w * 0.24f, h * 0.76f),
          strokeWidth = 3.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }
    }

    // View (Select) & Menu (Start)
    Row(
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TactileMicroButton(
        button = GamepadButton.SELECT,
        isPressed = selectPressed,
        accentColor = CyberCyan,
        onPressedChanged = onSelectChanged,
        modifier = Modifier.testTag("button_select"),
        iconContent = {
          Icon(
            imageVector = Icons.Rounded.FilterNone,
            contentDescription = null,
            tint = if (selectPressed) CyberCyan else TextSecondary,
            modifier = Modifier.size(16.dp),
          )
        },
      )

      TactileMicroButton(
        button = GamepadButton.START,
        isPressed = startPressed,
        accentColor = EmeraldGlow,
        onPressedChanged = onStartChanged,
        modifier = Modifier.testTag("button_start"),
        iconContent = {
          Icon(
            imageVector = Icons.Rounded.Menu,
            contentDescription = null,
            tint = if (startPressed) EmeraldGlow else TextSecondary,
            modifier = Modifier.size(18.dp),
          )
        },
      )
    }
  }
}
