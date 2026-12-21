package dev.lc120.diag.dashboard

import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
import dev.lc120.diag.toyota.StatusBits
import java.util.Locale
import kotlin.math.max

enum class Severity { NORMAL, WARN, ALARM }

data class Gauge(
    val label: String,
    val unit: String,
    val value: Double?,
    val text: String,
    /** Position on the gauge scale, 0..1. */
    val fraction: Float,
    val severity: Severity,
    /** No fresh value: draw grey. */
    val stale: Boolean,
)

data class Dashboard(
    val boost: Gauge,
    val rpm: Gauge,
    val coolant: Gauge,
    val intake: Gauge,
    val battery: Gauge,
    val rail: Gauge,
    /** Estimated gear (1-based), null when unknown: standing, clutch in, or no fresh speed and rpm. */
    val gear: Int? = null,
    /** Clutch pedal down (fresh `21D3`): the gear tile shows C. */
    val clutchIn: Boolean = false,
    /** The ECU's engine-warm flag (`21EA`), any age; null until read. */
    val warm: Boolean? = null,
)

/** Turns session readings into the six car-screen gauges (scales and limits from the design spec). */
object DashboardModel {
    const val STALE_MS = 3_000L
    private const val NO_VALUE = "—"

    fun boostBar(mapKpa: Double, baroKpa: Double): Double = max(0.0, (mapKpa - baroKpa) / 100.0)

    fun build(readings: Map<Int, Reading>, nowMs: Long): Dashboard {
        fun fresh(pid: Pid): Pair<Double?, Boolean> {
            val r = readings[pid.id]
            val v = r?.value
            val stale = v == null || nowMs - r.timeMs > STALE_MS
            return v to stale
        }

        fun gauge(
            pid: Pid, label: String, unit: String, format: String, min: Double, maxV: Double,
            severity: (Double) -> Severity,
        ): Gauge = fresh(pid).let { (v, stale) -> gauge(label, unit, v, stale, format, min, maxV, severity) }

        // Boost: MAP must be fresh; barometric pressure barely changes and is read rarely.
        val (map, mapStale) = fresh(Pids.MAP)
        val baro = readings[Pids.BARO.id]?.value
        val boost = if (map != null && baro != null) boostBar(map, baro) else null
        val boostStale = boost == null || mapStale

        val (speed, speedStale) = fresh(Pids.SPEED)
        val (rpmNow, rpmStale) = fresh(Pids.RPM)
        val d3 = readings[Pids.UNKNOWN_D3.id]?.takeIf { nowMs - it.timeMs <= STALE_MS }?.let { StatusBits.parse(it.raw) }
        val clutchIn = d3?.let { StatusBits.clutchIn(it) } == true
        val gear = if (speedStale || rpmStale || clutchIn) null else Gear.estimate(speed, rpmNow)
        val warm = readings[Pids.UNKNOWN_EA.id]?.let { StatusBits.parse(it.raw) }?.let { StatusBits.warm(it) }

        return Dashboard(
            boost = gauge("BOOST", "bar", boost, boostStale, "%.1f", 0.0, 1.5) { Severity.NORMAL },
            rpm = gauge(Pids.RPM, "RPM", "rpm", "%.0f", 0.0, 4500.0) { Severity.NORMAL },
            coolant = gauge(Pids.COOLANT, "COOLANT", "°C", "%.0f", 40.0, 120.0) {
                when {
                    it >= 110 -> Severity.ALARM
                    it >= 105 -> Severity.WARN
                    else -> Severity.NORMAL
                }
            },
            intake = gauge(Pids.INTAKE_AIR, "INTAKE AIR", "°C", "%.0f", 0.0, 80.0) {
                if (it >= 60) Severity.WARN else Severity.NORMAL
            },
            battery = gauge(Pids.VOLTAGE, "BATTERY", "V", "%.1f", 11.0, 15.5) {
                if (it < 12.5 || it > 15.0) Severity.WARN else Severity.NORMAL
            },
            rail = gauge(Pids.RAIL, "RAIL", "MPa", "%.0f", 0.0, 160.0) { Severity.NORMAL },
            gear = gear,
            clutchIn = clutchIn,
            warm = warm,
        )
    }

    private fun gauge(
        label: String,
        unit: String,
        value: Double?,
        stale: Boolean,
        format: String,
        min: Double,
        maxV: Double,
        severity: (Double) -> Severity,
    ): Gauge {
        if (value == null) return Gauge(label, unit, null, NO_VALUE, 0f, Severity.NORMAL, true)
        val fraction = ((value - min) / (maxV - min)).coerceIn(0.0, 1.0).toFloat()
        return Gauge(label, unit, value, String.format(Locale.US, format, value), fraction, severity(value), stale)
    }
}
