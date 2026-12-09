package dev.fedebyes.miboxhdrfix

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.util.Log

/**
 * One-shot JobScheduler job that fires [Config.VPN_BOOT_DELAY_MS] after boot
 * and starts [VpnEnsureActivity] once.
 *
 * A job (instead of a bare Handler in the receiver) survives the several
 * minutes a cold TV boot spends before the launcher is usable, and the
 * persisted flag lets the framework re-schedule it after a reboot. It is
 * one-shot: nothing re-arms it, so there is no polling loop.
 */
class VpnBootJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        Log.i(TAG, "boot vpn job fired")
        VpnEnsureActivity.start(this)
        jobFinished(params, false)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val TAG = "VpnEnsure"

        /** Schedule (or replace) the delayed boot attempt. Safe to call repeatedly. */
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            val info = JobInfo.Builder(
                Config.VPN_JOB_ID,
                ComponentName(context, VpnBootJobService::class.java)
            )
                .setMinimumLatency(Config.VPN_BOOT_DELAY_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            try {
                scheduler.schedule(info)
                Log.i(TAG, "boot vpn job scheduled (+${Config.VPN_BOOT_DELAY_MS}ms)")
            } catch (e: Exception) {
                // Persisted jobs can be refused when the app has never been
                // launched by the user; the screen-on path still covers us.
                Log.w(TAG, "cannot schedule boot vpn job: ${e.message}")
            }
        }
    }
}
