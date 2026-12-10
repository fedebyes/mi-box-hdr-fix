package dev.fedebyes.miboxhdrfix

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView

/**
 * Leanback launcher activity: shows the accessibility-service status and a
 * "Fix now" button for a manual deep-color toggle.
 *
 * The box's Aerial Views daydream takes window focus on sleep/dock and keeps
 * it, which left this activity resumed but invisible and unclickable. So the
 * activity now keeps the screen on, turns it on / shows over the keyguard, and
 * requests focus on the button at start.
 *
 * Opening the app is an explicit request to run the fix: the toggle flow is
 * started once on a cold start (never again on resume or a rotation).
 */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var pollStartedAt = 0L

    /**
     * Keeps the label honest while the activity is visible.
     *
     * The status used to be written once, on resume: if the accessibility
     * service bound a second later (or was stopped while the screen was open),
     * the label kept saying "not enabled" — which reads as "the app is broken"
     * while the button in fact works.
     */
    private val refreshRunnable = object : Runnable {
        override fun run() {
            renderState()
            handler.postDelayed(this, REFRESH_MS)
        }
    }

    private fun renderState() {
        val service = DeepColorAccessibilityService.instance
        when {
            service == null -> setStatus(getString(R.string.status_accessibility_off), Color.parseColor("#FFB74D"))
            service.isToggling() -> setStatus(getString(R.string.status_running), Color.parseColor("#64B5F6"))
            service.lastToggleSucceeded() == true -> setStatus(getString(R.string.status_done), Color.parseColor("#66BB6A"))
            service.lastToggleSucceeded() == false -> setStatus(getString(R.string.status_failed), Color.parseColor("#EF5350"))
            else -> setStatus(getString(R.string.status_ok), Color.parseColor("#9E9E9E"))
        }
    }

    /** Polls while a sequence runs, then hands the label back to [renderState]. */
    private val pollRunnable = object : Runnable {
        override fun run() {
            val service = DeepColorAccessibilityService.instance
            val running = service != null && service.isToggling()
            if (running && SystemClock.elapsedRealtime() - pollStartedAt < MAX_WAIT_MS) {
                handler.postDelayed(this, POLL_MS)
            } else {
                // Finished, refused, or outlived MAX_WAIT_MS: renderState tells
                // the truth instead of the old unconditional "complete".
                renderState()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Method calls need API 27; the legacy window flags still cover older
        // releases and keep the screen from sleeping while we are visible.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setTurnScreenOn(true)
            setShowWhenLocked(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        )

        setContentView(R.layout.activity_main)

        val button = findViewById<Button>(R.id.button_toggle)
        button.setOnClickListener { startToggleFlow() }
        button.requestFocus()

        // savedInstanceState == null => cold start only: the user tapped the
        // app icon, which is itself the request to run the fix. The daydream
        // may still own the focus, so make sure we are actually in front first.
        if (savedInstanceState == null) {
            ensureForegroundThen { startToggleFlow() }
        }
    }

    /**
     * The Aerial Views daydream is dismissed by user input only, so a cold
     * start from the launcher lands behind it: resumed, invisible, button not
     * clickable. Dismiss the dream through the accessibility service, bring
     * this activity back to the front, then run [action].
     */
    private fun ensureForegroundThen(action: () -> Unit) {
        handler.postDelayed({
            if (hasWindowFocus()) {
                action()
                return@postDelayed
            }
            DeepColorAccessibilityService.instance?.dismissDream()
            handler.postDelayed({
                if (!hasWindowFocus()) {
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                }
                handler.postDelayed({ action() }, Config.VPN_DREAM_SETTLE_MS)
            }, Config.VPN_DREAM_SETTLE_MS)
        }, FOCUS_CHECK_MS)
    }

    override fun onResume() {
        super.onResume()
        renderState()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, REFRESH_MS)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        handler.removeCallbacks(refreshRunnable)
        super.onDestroy()
    }

    /**
     * Runs the toggle flow once: "running" while the sequence executes (the
     * coordinator's in-flight guard serialises taps), "done" when it ends,
     * "service off" when the accessibility service is not bound.
     */
    private fun startToggleFlow() {
        val service = DeepColorAccessibilityService.instance
        if (service == null) {
            setStatus(getString(R.string.status_accessibility_off), Color.parseColor("#FFB74D"))
            return
        }
        service.toggleNow()
        setStatus(getString(R.string.status_running), Color.parseColor("#64B5F6"))
        pollStartedAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(pollRunnable)
        handler.postDelayed(pollRunnable, POLL_MS)
    }

    private fun setStatus(text: String, color: Int) {
        val statusText = findViewById<TextView>(R.id.text_status)
        statusText.text = text
        statusText.setTextColor(color)
    }

    private companion object {
        const val POLL_MS = 500L

        /** Label refresh while the activity is visible (see [refreshRunnable]). */
        const val REFRESH_MS = 1_000L

        /** Upper bound on the status poll; the sequence itself is ~17s. */
        const val MAX_WAIT_MS = 30_000L

        /** Grace period before deciding the daydream still owns the focus. */
        const val FOCUS_CHECK_MS = 1_200L
    }
}
