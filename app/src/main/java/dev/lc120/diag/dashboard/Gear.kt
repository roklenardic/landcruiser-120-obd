package dev.lc120.diag.dashboard

import dev.lc120.diag.toyota.Tyres
import kotlin.math.PI
import kotlin.math.abs

/**
 * Gear estimate for the 6-speed manual from road speed and engine speed: no gear signal is known on the bus.
 *
 * Toyota 6-speed manual ratios [RATIOS] and a 4.100 final drive, on the fitted 265/70 R17 tyres: the speed
 * reading is already corrected to true speed ([Tyres]). Before correction, 2nd–4th land within 1 % of the
 * drives on 21 and 24 December 2026 (16.2, 23.8, 30.0 km/h per 1000 rpm on the stock-tyre reading,
 * FINDINGS.md "Gear estimate").
 */
object Gear {
    val RATIOS = listOf(4.171, 2.190, 1.488, 1.193, 1.000, 0.799)
    const val FINAL_DRIVE = 4.100

    /** True km/h per 1000 rpm in each gear, first gear first. */
    val KMH_PER_1000_RPM: List<Double> = RATIOS.map { 60.0 * PI * Tyres.FITTED_MM / 1000 / (it * FINAL_DRIVE) }

    /** Allowed miss: 8 % (4th–5th are 19 % apart), plus 1 km/h of reading error (whole km/h, lag) at low speed. */
    const val TOLERANCE = 0.08
    const val SPEED_SLACK_KMH = 1.0
    const val MIN_SPEED_KMH = 3.0
    const val MIN_RPM = 600.0

    /** 1-based gear, or null when standing, clutch in or between gears. */
    fun estimate(speedKmh: Double?, rpm: Double?): Int? {
        if (speedKmh == null || rpm == null || speedKmh < MIN_SPEED_KMH || rpm < MIN_RPM) return null
        val ratio = 1000.0 * speedKmh / rpm
        val best = KMH_PER_1000_RPM.indices.minBy { abs(ratio / KMH_PER_1000_RPM[it] - 1.0) }
        val tolerance = TOLERANCE + SPEED_SLACK_KMH / speedKmh
        return if (abs(ratio / KMH_PER_1000_RPM[best] - 1.0) <= tolerance) best + 1 else null
    }
}
