package dev.fedebyes.miboxhdrfix

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import java.net.NetworkInterface

/**
 * Transparent, invisible activity that brings the Tailscale tunnel back up.
 *
 * Why an activity and not a background service: a background start of
 * com.tailscale.ipn does not work while the Aerial Views daydream owns window
 * focus — Tailscale only opens the tunnel once its own activity is focused.
 * Starting it from a foreground activity (this one), with the screen woken up,
 * is the only path that reliably works on the box.
 *
 * Flow: check the tunnel -> apply the bounded attempt policy -> start Tailscale ->
 * poll for the tunnel until [Config.VPN_CONFIRM_TIMEOUT_MS] -> finish. Never touches
 * display settings, so it cannot interfere with the toggle sequence.
 */
class VpnEnsureActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var attemptStartedAt = 0L
    private var poll: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The screen may be off/locked when this runs (boot job, screen-on
        // race); a sleeping screen would keep Tailscale from taking focus.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        )

        if (tunnelUp()) {
            Log.i(TAG, "tunnel already up, nothing to do")
            finishNow()
            return
        }

        // Never steal focus from the display-settings UI mid-sequence: the
        // toggle flow owns the window for ~17s and a Tailscale launch would
        // break its taps. Skip without spending an attempt; the next
        // screen-on / boot wakes this path again.
        if (DeepColorAccessibilityService.togglingNow()) {
            Log.i(TAG, "toggle sequence in flight — deferring this attempt")
            finishNow()
            return
        }

        val prefs = getSharedPreferences(Config.PREF_NAME, Context.MODE_PRIVATE)
        val now = SystemClock.elapsedRealtime()
        val attemptsDone = prefs.getInt(Config.PREF_VPN_ATTEMPTS, 0)
        val lastAttempt = prefs.getLong(Config.PREF_VPN_LAST_ATTEMPT_ELAPSED, 0L)
        val decision = VpnBootstrap().decide(attemptsDone, lastAttempt, now)

        if (!decision.allowed) {
            Log.i(
                TAG,
                "attempt skipped: attempts=${decision.effectiveAttempts} " +
                    "rebooted=${decision.rebooted} last=${lastAttempt} now=$now"
            )
            finishNow()
            return
        }

        prefs.edit()
            .putInt(Config.PREF_VPN_ATTEMPTS, VpnBootstrap().nextAttempts(decision))
            .putLong(Config.PREF_VPN_LAST_ATTEMPT_ELAPSED, now)
            .apply()

        Log.i(TAG, "attempt ${decision.effectiveAttempts + 1}/" +
            "${Config.VPN_MAX_ATTEMPTS} — starting ${Config.VPN_START_ACTIVITY}")

        attemptStartedAt = SystemClock.elapsedRealtime()

        // A daydream would keep Tailscale from ever taking focus, and starting
        // its activity behind the dream does not open the tunnel (measured).
        // Dismiss it first through the accessibility service, then start.
        val service = DeepColorAccessibilityService.instance
        if (service != null) {
            service.dismissDream()
        }
        handler.postDelayed({ startTailscale() }, Config.VPN_DREAM_SETTLE_MS)
        val runnable = object : Runnable {
            override fun run() {
                if (tunnelUp()) {
                    Log.i(TAG, "tunnel is up after ${SystemClock.elapsedRealtime() - attemptStartedAt}ms")
                    finishNow()
                    return
                }
                if (SystemClock.elapsedRealtime() - attemptStartedAt >= Config.VPN_CONFIRM_TIMEOUT_MS) {
                    Log.w(TAG, "tunnel did not appear within ${Config.VPN_CONFIRM_TIMEOUT_MS}ms")
                    finishNow()
                    return
                }
                handler.postDelayed(this, Config.VPN_CONFIRM_POLL_MS)
            }
        }
        poll = runnable
        handler.postDelayed(runnable, Config.VPN_CONFIRM_POLL_MS)
    }

    /** Explicit start; the component string is "pkg/.Activity" or "pkg/Activity". */
    private fun startTailscale() {
        val parts = Config.VPN_START_ACTIVITY.split("/".toRegex(), 2)
        val pkg = parts[0]
        val cls = if (parts.size > 1) parts[1] else ""
        val fullCls = if (cls.startsWith(".")) pkg + cls else cls
        try {
            val intent = Intent().setComponent(ComponentName(pkg, fullCls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            // Tailscale not installed / activity renamed: nothing to retry
            // against, so stop here instead of burning the attempt budget.
            Log.w(TAG, "cannot start $pkg/$fullCls: ${e.message}")
        }
    }

    private fun finishNow() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        poll?.let { handler.removeCallbacks(it) }
        poll = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VpnEnsure"

        /** True when a Tailscale tunnel interface exists (no permission needed). */
        fun tunnelUp(): Boolean = try {
            java.util.Collections.list(NetworkInterface.getNetworkInterfaces()).any { nif ->
                val addresses = java.util.Collections.list(nif.inetAddresses)
                    .map { it.hostAddress ?: "" }
                VpnInterface.isTunnel(nif.name ?: "", addresses)
            }
        } catch (e: Exception) {
            false
        }

        /** Fire-and-forget start used by the accessibility service and the boot job. */
        fun start(context: Context) {
            val intent = Intent(context, VpnEnsureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
            } catch (e: Exception) {
                Log.w(TAG, "cannot start VpnEnsureActivity: ${e.message}")
            }
        }
    }
}
