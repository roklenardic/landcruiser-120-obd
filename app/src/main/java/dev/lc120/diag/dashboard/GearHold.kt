package dev.lc120.diag.dashboard

/**
 * Keeps the gear tile steady: when the estimate drops out for a moment (a bump, clutch slip, a reading taken
 * between rpm and speed), the last gear stays up for [HOLD_MS]. Standing still clears it at once.
 */
class GearHold(private val holdMs: Long = HOLD_MS) {
    private var last: Int? = null
    private var lastMs = 0L

    /** The gear to show for this frame's [estimate]; [standing] when the truck is stopped or speed is unknown. */
    fun step(estimate: Int?, standing: Boolean, nowMs: Long): Int? {
        when {
            estimate != null -> { last = estimate; lastMs = nowMs }
            standing || nowMs - lastMs > holdMs -> last = null
        }
        return last
    }

    companion object {
        const val HOLD_MS = 2_000L
    }
}
