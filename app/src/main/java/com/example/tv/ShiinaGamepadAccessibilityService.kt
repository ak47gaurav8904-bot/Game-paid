package com.example.tv

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.gamepad.GamepadButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BridgeDispatchResult(
  val delivered: Boolean,
  val backend: String,
  val note: String,
)

/**
 * Android TV Accessibility Navigation Bridge.
 *
 * When enabled by the user in Android TV Settings -> Accessibility, this service translates
 * incoming Wi-Fi controller inputs into real system-wide TV navigation actions (Back, Home,
 * Recents, Quick Settings, Focus Traversal, Node Click, and Scroll).
 *
 * Raw gamepad buttons (X/Y/L3/R3) and analog joystick axes cannot be injected into third-party
 * apps by an AccessibilityService on unrooted Android TV — this service explicitly reports that
 * limitation instead of simulating success.
 */
class ShiinaGamepadAccessibilityService : AccessibilityService() {

  override fun onServiceConnected() {
    super.onServiceConnected()
    activeInstance = this
    _isServiceConnected.value = true
  }

  override fun onUnbind(intent: Intent?): Boolean {
    if (activeInstance === this) {
      activeInstance = null
    }
    _isServiceConnected.value = false
    return super.onUnbind(intent)
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    // No passive data collection required; actions are driven only by active controller packets.
  }

  override fun onInterrupt() {
    // Nothing to interrupt
  }

  fun handleCrossAppButton(button: GamepadButton): BridgeDispatchResult {
    return when (button) {
      GamepadButton.B -> {
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        BridgeDispatchResult(
          delivered = ok,
          backend = "Accessibility Global Back",
          note = if (ok) "Dispatched GLOBAL_ACTION_BACK" else "System rejected Back action",
        )
      }
      GamepadButton.GUIDE -> {
        val ok = performGlobalAction(GLOBAL_ACTION_HOME)
        BridgeDispatchResult(
          delivered = ok,
          backend = "Accessibility Global Home",
          note = if (ok) "Dispatched GLOBAL_ACTION_HOME" else "System rejected Home action",
        )
      }
      GamepadButton.SELECT -> {
        val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
        BridgeDispatchResult(
          delivered = ok,
          backend = "Accessibility Recents",
          note = if (ok) "Dispatched GLOBAL_ACTION_RECENTS" else "System rejected Recents action",
        )
      }
      GamepadButton.START -> {
        val action =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GLOBAL_ACTION_QUICK_SETTINGS
          else GLOBAL_ACTION_NOTIFICATIONS
        val ok = performGlobalAction(action)
        BridgeDispatchResult(
          delivered = ok,
          backend = "Accessibility System Panel",
          note = if (ok) "Opened TV system panel" else "System rejected panel action",
        )
      }
      GamepadButton.A -> clickFocusedNode()
      GamepadButton.DPAD_UP -> moveFocusInDirection(View.FOCUS_UP, "UP")
      GamepadButton.DPAD_DOWN -> moveFocusInDirection(View.FOCUS_DOWN, "DOWN")
      GamepadButton.DPAD_LEFT -> moveFocusInDirection(View.FOCUS_LEFT, "LEFT")
      GamepadButton.DPAD_RIGHT -> moveFocusInDirection(View.FOCUS_RIGHT, "RIGHT")
      GamepadButton.L1 -> scrollFocusedContainer(forward = false)
      GamepadButton.R1 -> scrollFocusedContainer(forward = true)
      GamepadButton.X,
      GamepadButton.Y,
      GamepadButton.L3,
      GamepadButton.R3 ->
        BridgeDispatchResult(
          delivered = false,
          backend = "OS Injection Restricted",
          note = "Android blocks cross-app ${button.label} gamepad injection without root/INJECT_EVENTS",
        )
    }
  }

  private fun clickFocusedNode(): BridgeDispatchResult {
    val root = rootInActiveWindow
    val focused =
      root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        ?: root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)

    var target: AccessibilityNodeInfo? = focused
    while (target != null && !target.isClickable) {
      target = target.parent
    }
    val clicked = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    return BridgeDispatchResult(
      delivered = clicked,
      backend = "Accessibility Node Click",
      note =
        if (clicked) "Clicked focused TV UI element"
        else "No clickable focused node in active window",
    )
  }

  private fun moveFocusInDirection(direction: Int, dirLabel: String): BridgeDispatchResult {
    val root = rootInActiveWindow
      ?: return BridgeDispatchResult(
        delivered = false,
        backend = "Accessibility Focus",
        note = "Active TV window unavailable",
      )

    val current =
      root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        ?: root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        ?: root

    val next = current.focusSearch(direction)
    val moved = next?.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) == true ||
      next?.performAction(AccessibilityNodeInfo.ACTION_FOCUS) == true

    return if (moved) {
      BridgeDispatchResult(
        delivered = true,
        backend = "Accessibility Focus",
        note = "Moved TV focus $dirLabel",
      )
    } else {
      val scrollFallback =
        when (direction) {
          View.FOCUS_DOWN, View.FOCUS_RIGHT -> scrollFocusedContainer(forward = true)
          View.FOCUS_UP, View.FOCUS_LEFT -> scrollFocusedContainer(forward = false)
          else -> null
        }
      scrollFallback?.takeIf { it.delivered }
        ?: BridgeDispatchResult(
          delivered = false,
          backend = "Accessibility Focus",
          note = "Target app manages D-Pad privately; OS blocks raw KeyEvent injection",
        )
    }
  }

  private fun scrollFocusedContainer(forward: Boolean): BridgeDispatchResult {
    val root = rootInActiveWindow
    var node =
      root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        ?: root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        ?: root

    while (node != null && !node.isScrollable) {
      node = node.parent
    }
    val action =
      if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
      else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
    val scrolled = node?.performAction(action) == true
    return BridgeDispatchResult(
      delivered = scrolled,
      backend = "Accessibility Scroll",
      note =
        if (scrolled) (if (forward) "Scrolled forward" else "Scrolled backward")
        else "No scrollable TV container focused",
    )
  }

  companion object {
    @Volatile
    var activeInstance: ShiinaGamepadAccessibilityService? = null
      private set

    private val _isServiceConnected = MutableStateFlow(false)
    val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

    fun openAccessibilitySettings(context: Context) {
      val intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
    }
  }
}
