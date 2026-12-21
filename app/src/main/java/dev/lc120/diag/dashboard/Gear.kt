package dev.lc120.diag.dashboard

import kotlin.math.abs

/**
 * Gear estimate for the manual gearbox from road speed and engine speed: no gear signal is known on the bus.
 *
 * [KMH_PER_1000_RPM] are the five clusters of speed / rpm on the 21 December 2026 drive
 * (captures/drive-20261221-065046.csv), first gear first (see FINDINGS.md, "Gear estimate").
 */
object Gear {
    val KMH_PER_1000_RPM = listOf(7.3, 12.2, 16.5, 24.0, 30.0)

    /** A reading further than this from every cluster is no gear (clutch in, shifting, coasting). */
    const val TOLERANCE = 0.10
    const val MIN_SPEED_KMH = 4.0
    const val MIN_RPM = 600.0

    /** 1-based gear, or null when standing, clutch in or between gears. */
    fun estimate(speedKmh: Double?, rpm: Double?): Int? {
        if (speedKmh == null || rpm == null || speedKmh < MIN_SPEED_KMH || rpm < MIN_RPM) return null
        val ratio = 1000.0 * speedKmh / rpm
        val best = KMH_PER_1000_RPM.indices.minBy { abs(ratio / KMH_PER_1000_RPM[it] - 1.0) }
        return if (abs(ratio / KMH_PER_1000_RPM[best] - 1.0) <= TOLERANCE) best + 1 else null
    }
}
