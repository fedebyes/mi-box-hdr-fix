package dev.fedebyes.miboxhdrfix

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Boot handling: (1) asks the system to bind the accessibility service (the
 * system usually auto-binds it anyway once the user has enabled it in
 * accessibility settings) and (2) schedules the one-shot delayed job that
 * brings the Tailscale tunnel back up.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        val ctx = context ?: return
        try {
            ctx.startService(Intent(ctx, DeepColorAccessibilityService::class.java))
        } catch (e: SecurityException) {
            // Service start refused by the system — ignore; the system
            // auto-binds the accessibility service at boot regardless.
        } catch (e: IllegalStateException) {
            // App in a background/stopped state — ignore.
        }
        VpnBootJobService.schedule(ctx)
    }
}
