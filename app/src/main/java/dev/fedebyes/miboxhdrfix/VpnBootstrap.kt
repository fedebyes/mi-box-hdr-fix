package dev.fedebyes.miboxhdrfix

/**
 * Decides whether the VPN bootstrap may make another attempt.
 *
 * Pure Kotlin, no Android imports, so the policy is unit-testable: the caller
 * passes the persisted attempt counter, the elapsedRealtime() of the last
 * attempt and the current elapsedRealtime().
 *
 * Rules:
 * 1. Reboot reset — elapsedRealtime() restarts at zero on reboot, so a
 *    `nowElapsedMs` *below* `lastAttemptElapsedMs` proves a new boot and the
 *    per-boot counter starts again from zero.
 * 2. Bound — at most [maxAttempts] attempts per boot; nothing is retried after
 *    the cap, so a device that never gets its tunnel back cannot loop.
 * 3. Spacing — two attempts in the same boot must be at least
 *    [retrySpacingMs] apart (boot job + screen-on must not both fire at once).
 */
class VpnBootstrap(
    private val maxAttempts: Int = Config.VPN_MAX_ATTEMPTS,
    private val retrySpacingMs: Long = Config.VPN_RETRY_SPACING_MS
) {

    /**
     * @param effectiveAttempts attempts already spent in *this* boot (the
     *        reboot reset has been applied).
     * @param rebooted true when the persisted counter belonged to a past boot.
     */
    data class Decision(
        val allowed: Boolean,
        val effectiveAttempts: Int,
        val rebooted: Boolean
    )

    /**
     * @param attemptsDone           persisted counter from SharedPreferences.
     * @param lastAttemptElapsedMs   elapsedRealtime() of the last attempt (0 if none).
     * @param nowElapsedMs           elapsedRealtime() now.
     */
    fun decide(
        attemptsDone: Int,
        lastAttemptElapsedMs: Long,
        nowElapsedMs: Long
    ): Decision {
        val rebooted = attemptsDone > 0 && nowElapsedMs < lastAttemptElapsedMs
        val attempts = if (rebooted) 0 else attemptsDone.coerceAtLeast(0)

        if (attempts >= maxAttempts) {
            return Decision(allowed = false, effectiveAttempts = attempts, rebooted = rebooted)
        }
        if (attempts > 0 && lastAttemptElapsedMs > 0L &&
            nowElapsedMs - lastAttemptElapsedMs < retrySpacingMs
        ) {
            return Decision(allowed = false, effectiveAttempts = attempts, rebooted = rebooted)
        }
        return Decision(allowed = true, effectiveAttempts = attempts, rebooted = rebooted)
    }

    /** Counter value to persist once the allowed attempt has been spent. */
    fun nextAttempts(decision: Decision): Int = decision.effectiveAttempts + 1
}
