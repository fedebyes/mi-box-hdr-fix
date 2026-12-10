package dev.fedebyes.miboxhdrfix

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility service that triggers the deep-color toggle at boot and on
 * every screen-on. One [ToggleCoordinator] is shared by all triggers so the
 * in-flight guard prevents overlapping sequences; the BootGuard inside the
 * coordinator ensures the sequence runs at most once per boot/wake window.
 *
 * It also arms the bounded VPN bootstrap on screen-on: if the Tailscale
 * tunnel interface is gone, [VpnEnsureActivity] is started a few seconds later.
 * The two flows are kept apart — the VPN path never touches display settings,
 * and it is skipped (not queued) while a toggle sequence is in flight.
 */
class DeepColorAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var coordinator: ToggleCoordinator? = null
    private val screenOnReceiver = ScreenOnReceiver {
        coordinator?.runToggle()
        armVpnEnsure()
    }
    private var bootToggleRunnable: Runnable? = null
    private var vpnRunnable: Runnable? = null
    private var screenOnRegistered = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        // N2: a rebind without an intervening onDestroy must not re-register.
        if (screenOnRegistered) return

        coordinator = ToggleCoordinator(this, this)

        // React to every screen-on; plain registerReceiver is fine on API 28
        // (and ACTION_SCREEN_ON is a protected system broadcast, exempt from
        // the RECEIVER_EXPORTED/RECEIVER_NOT_EXPORTED requirement).
        registerReceiver(screenOnReceiver, IntentFilter(Intent.ACTION_SCREEN_ON))
        screenOnRegistered = true

        // Boot-delayed toggle: let the TV/LED chain settle (~20s) before
        // driving the sequence. The coordinator's guard prevents re-triggering.
        bootToggleRunnable = Runnable {
            coordinator?.runToggle()
        }
        handler.postDelayed(bootToggleRunnable!!, Config.BOOT_DELAY_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Gestures do not depend on window events; nothing to do here.
    }

    override fun onInterrupt() {
        // No-op.
    }

    override fun onDestroy() {
        bootToggleRunnable?.let { handler.removeCallbacks(it) }
        bootToggleRunnable = null
        vpnRunnable?.let { handler.removeCallbacks(it) }
        vpnRunnable = null
        coordinator?.cancel() // N3: also cancels in-flight sequence steps
        coordinator = null
        if (screenOnRegistered) {
            unregisterReceiver(screenOnReceiver)
            screenOnRegistered = false
        }
        instance = null
        super.onDestroy()
    }

    /** Manual trigger, invoked by the MainActivity button — always runs. */
    fun toggleNow() {
        coordinator?.runToggle(force = true)
    }

    /** @return true while the toggle sequence is executing. */
    fun isToggling(): Boolean = coordinator?.isRunning() ?: false

    /** @return null = running/never ran, true = full success, false = a step failed. */
    fun lastToggleSucceeded(): Boolean? = coordinator?.lastSucceeded()

    /**
     * Dismisses an active daydream (Aerial Views and friends) by dispatching a
     * harmless tap in the top-left corner.
     *
     * Why this is needed: a dream owns window focus, so an activity started
     * from the launcher stays resumed but invisible and unclickable, and
     * Tailscale never opens its tunnel. Waking the screen is not enough (the
     * screen is already on); a user-input event is what ends a dream, and an
     * accessibility service can inject one where a background app cannot.
     */
    fun dismissDream() {
        try {
            val path = Path().apply { moveTo(2f, 2f) }
            val stroke = StrokeDescription(path, 0L, 60L)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (e: Exception) {
            // Gesture dispatch refused: nothing else to do, the caller retries
            // the foreground step anyway.
        }
    }

    /**
     * Arm one delayed VPN check per screen-on. Repeated screen-on events
     * collapse onto the same pending runnable (bounded, no polling loop).
     */
    private fun armVpnEnsure() {
        if (VpnEnsureActivity.tunnelUp()) return
        vpnRunnable?.let { handler.removeCallbacks(it) }
        val runnable = Runnable {
            if (!VpnEnsureActivity.tunnelUp()) {
                VpnEnsureActivity.start(this)
            }
        }
        vpnRunnable = runnable
        handler.postDelayed(runnable, Config.VPN_SCREEN_ON_DELAY_MS)
    }

    companion object {
        @Volatile
        var instance: DeepColorAccessibilityService? = null

        /** True when a toggle sequence is running (used by the VPN bootstrap). */
        fun togglingNow(): Boolean = instance?.isToggling() ?: false
    }
}
