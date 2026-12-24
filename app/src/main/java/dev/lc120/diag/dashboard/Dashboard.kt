package dev.lc120.diag.dashboard

import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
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
    /** Instant consumption: l/100 km while moving, l/h when standing (unit says which). */
    val fuel: Gauge,
    val coolant: Gauge,
    val intake: Gauge,
    val battery: Gauge,
    val rail: Gauge,
    /** Calculated engine load, 0–100 %: the vertical bar on the left edge. */
    val load: Gauge = Gauge("LOAD", "%", null, "—", 0f, Severity.NORMAL, true),
    /** Estimated gear (1-based), null when unknown: standing, clutch in, or no fresh speed and rpm. */
    val gear: Int? = null,
    /** Fresh road speed in km/h, null when stale. */
    val speedKmh: Double? = null,
) {
    /** Every gauge, dials first. */
    val all: List<Gauge> get() = listOf(boost, rpm, fuel, coolant, intake, battery, rail, load)
}

/** Turns session readings into the six car-screen gauges (scales and limits from the design spec). */
object DashboardModel {
    const val STALE_MS = 3_000L

    /** The injection volume is polled about every 3 s on the dashboard (PollPlans.DASH). */
    const val FUEL_STALE_MS = 6_000L

    /** Top of the consumption dial, l/100 km (and l/h when standing). */
    const val FUEL_MAX = 30.0
    private const val NO_VALUE = "—"

    /** Boost in bar: manifold minus atmospheric pressure (both in bar), never below 0. */
    fun boostBar(mapBar: Double, baroBar: Double): Double = max(0.0, mapBar - baroBar)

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
        val gear = if (speedStale || rpmStale) null else Gear.estimate(speed, rpmNow)

        val inj = readings[Pids.INJ_VOLUME.id]
        val injFresh = inj?.value != null && nowMs - inj.timeMs <= FUEL_STALE_MS
        val lh = if (injFresh && rpmNow != null && !rpmStale) Fuel.litresPerHour(inj!!.value!!, rpmNow) else null
        val per100 = if (lh != null && speed != null && !speedStale) Fuel.litresPer100Km(lh, speed) else null
        val fuel = when {
            per100 != null -> gauge("FUEL", "l/100 km", per100, false, "%.1f", 0.0, FUEL_MAX) { Severity.NORMAL }
            lh != null -> gauge("FUEL", "l/h", lh, false, "%.1f", 0.0, FUEL_MAX) { Severity.NORMAL }
            else -> gauge("FUEL", "l/100 km", null, true, "%.1f", 0.0, FUEL_MAX) { Severity.NORMAL }
        }

        return Dashboard(
            boost = gauge("BOOST", "bar", boost, boostStale, "%.1f", 0.0, 1.5) { Severity.NORMAL },
            rpm = gauge(Pids.RPM, "RPM", "rpm", "%.0f", 0.0, 4500.0) { Severity.NORMAL },
            fuel = fuel,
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
            rail = gauge(Pids.RAIL, "RAIL", "bar", "%.0f", 0.0, 1600.0) { Severity.NORMAL },
            load = gauge(Pids.LOAD, "LOAD", "%", "%.0f", 0.0, 100.0) { Severity.NORMAL },
            gear = gear,
            speedKmh = if (speedStale) null else speed,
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
