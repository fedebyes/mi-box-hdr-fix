package dev.fedebyes.miboxhdrfix

/**
 * Central configuration for the deep-color toggle automation.
 *
 * Screen coordinates are in the Mi Box's native display-settings coordinate
 * space (1080p UI): row positions where the display-settings dialog shows
 * the resolution selector, the color-depth row, and the two color-depth
 * dialog options (OFF / ON).
 *
 * NOTE: coordinates assume a 1080p-rendered UI. If the box ever renders the
 * settings UI at a different resolution (e.g. 720p scale), every tap misses —
 * re-verify with `uiautomator dump` and update these constants.
 */
object Config {
    /** Package of the system TV settings app that hosts the display settings. */
    const val DISPLAY_ACTIVITY_PKG = "com.android.tv.settings"

    /** Full component name of the Droidlogic display settings activity. */
    const val DISPLAY_ACTIVITY_CLS = "com.droidlogic.tv.settings.display.DisplayActivity"

    /** Tap coordinates (x, y) for the screen-resolution row. */
    val SCREEN_RESOLUTION_ROW = 1350 to 250

    /** Tap coordinates (x, y) for the color-depth row. */
    val COLOR_DEPTH_ROW = 1350 to 530

    /** Tap coordinates (x, y) for the "OFF" option in the color-depth dialog. */
    val DIALOG_OFF = 1350 to 306

    /** Tap coordinates (x, y) for the "ON" option in the color-depth dialog. */
    val DIALOG_ON = 1350 to 220

    /** Extra delay before the FIRST step, letting the settings activity render. */
    const val FIRST_STEP_DELAY_MS = 2500L

    /** Pause between consecutive taps/keys, in milliseconds. */
    const val STEP_DELAY_MS = 1800L

    /**
     * Delay after boot before the toggle sequence starts, in milliseconds.
     * Kept short (~9s) so the fix applies as early as possible after boot;
     * the HDMI/LED chain gets enough settle time before the first tap.
     */
    const val BOOT_DELAY_MS = 9000L

    /**
     * Wall-clock gap above which the guard treats the trigger as a new boot
     * (or a real wake from standby) rather than a same-boot retrigger.
     */
    const val WALL_GAP_MS = 600_000L // 10 minutes

    /** SharedPreferences file holding the toggle bookkeeping. */
    const val PREF_NAME = "deepcolor_toggle"

    /** SharedPreferences key storing the elapsedRealtime() of the last toggle. */
    const val PREF_LAST_TOGGLE_ELAPSED = "last_toggle_elapsed_ms"

    /** SharedPreferences key storing the wall-clock (currentTimeMillis) of the last toggle. */
    const val PREF_LAST_TOGGLE_WALL = "last_toggle_wall_ms"

    // ---------------------------------------------------------------------
    // VPN bootstrap (Tailscale tunnel recovery)
    // ---------------------------------------------------------------------
    // The box loses its Tailscale tunnel when it reboots or deep-sleeps and
    // Tailscale's activity never gets focus (the daydream owns the window).
    // A bounded, self-contained bootstrap brings it back: at most
    // VPN_MAX_ATTEMPTS per boot, once at boot and once per screen-on.

    /** Package of the Tailscale app whose activity must run to open the tunnel. */
    const val TAILSCALE_PKG = "com.tailscale.ipn"

    /** Explicit component started by the bootstrap (pkg/.Activity form). */
    const val VPN_START_ACTIVITY = "com.tailscale.ipn/.MainActivity"

    /**
     * Interface name is NOT fixed: Android hands the VPN its lowest free
     * `tunN` (on this box it is `tun1`, measured 2026-12-10), so detection
     * scans for a `tunN` interface / a 100.64.0.0/10 address —
     * see [VpnInterface].
     */

    /** Delay after BOOT_COMPLETED before the first tunnel attempt. */
    const val VPN_BOOT_DELAY_MS = 60_000L

    /** Delay after ACTION_SCREEN_ON before the tunnel is checked/started. */
    const val VPN_SCREEN_ON_DELAY_MS = 5_000L

    /** Hard cap on attempts per boot (counter resets when a reboot is detected). */
    const val VPN_MAX_ATTEMPTS = 3

    /** How long a single attempt waits for the tunnel interface to appear. */
    const val VPN_CONFIRM_TIMEOUT_MS = 25_000L

    /** Poll period while waiting for the tunnel. */
    const val VPN_CONFIRM_POLL_MS = 1_000L

    /** Minimum spacing between two attempts in the same boot. */
    const val VPN_RETRY_SPACING_MS = 60_000L

    /**
     * Pause between dismissing an active daydream and starting the target
     * activity: the dream needs a frame to hand focus back before the next
     * activity can take it.
     */
    const val VPN_DREAM_SETTLE_MS = 900L

    /** SharedPreferences key: attempts spent in the current boot. */
    const val PREF_VPN_ATTEMPTS = "vpn_attempts_done"

    /** SharedPreferences key: elapsedRealtime() of the last VPN attempt. */
    const val PREF_VPN_LAST_ATTEMPT_ELAPSED = "vpn_last_attempt_elapsed_ms"

    /** JobScheduler id of the one-shot boot job (stable, replaced on reschedule). */
    const val VPN_JOB_ID = 4201
}
