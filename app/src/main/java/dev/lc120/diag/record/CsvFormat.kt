package dev.lc120.diag.record

import dev.lc120.diag.dashboard.DashboardModel
import dev.lc120.diag.dashboard.Fuel
import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
import dev.lc120.diag.toyota.StatusBits
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The drive CSV: one header, then one row per sample with only fresh values. */
object CsvFormat {
    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US)

    fun header(columns: List<Pid>): String = buildList {
        add("time")
        add("elapsed_s")
        columns.forEach { add(quote(if (it.unit.isEmpty()) it.name else "${it.name} [${it.unit}]")) }
        add("boost_bar")
        DECODED.forEach { add(it.first) }
        add("mark")
    }.joinToString(",")

    /**
     * Columns decoded from the status blocks (see StatusBits), after the raw bytes: empty when the block is
     * stale or not recorded. 1 = on / pressed, 0 = off.
     */
    private val DECODED: List<Pair<String, (Map<Int, Reading>, Long) -> String>> = listOf(
        "ac_compressor" to { r, now -> status(r, now, Pids.STATUS_E6) { StatusBits.acCompressor(it)?.bit() } },
        "brake" to { r, now -> status(r, now, Pids.STATUS_E6) { StatusBits.brake(it)?.bit() } },
        "egr_valve" to { r, now -> status(r, now, Pids.UNKNOWN_EE) { StatusBits.egrValve(it)?.bit() } },
        "accel_released" to { r, now -> status(r, now, Pids.UNKNOWN_EE) { StatusBits.accelReleased(it)?.bit() } },
        "fuel_l_h" to { r, now -> fuel(r, now)?.let { "%.2f".format(Locale.US, it) } ?: "" },
        "fuel_l_100km" to { r, now ->
            val lh = fuel(r, now)
            val speed = r[Pids.SPEED.id]?.takeIf { fresh(it, now) }?.value
            if (lh == null || speed == null) "" else Fuel.litresPer100Km(lh, speed)?.let { "%.1f".format(Locale.US, it) } ?: ""
        },
    )

    /** Litres per hour from a fresh rpm and an injection volume of at most [DashboardModel.FUEL_STALE_MS]. */
    private fun fuel(r: Map<Int, Reading>, nowMs: Long): Double? {
        val inj = r[Pids.INJ_VOLUME.id]?.takeIf { fresh(it, nowMs, DashboardModel.FUEL_STALE_MS) }?.value ?: return null
        val rpm = r[Pids.RPM.id]?.takeIf { fresh(it, nowMs) }?.value ?: return null
        return Fuel.litresPerHour(inj, rpm)
    }

    private fun Boolean.bit() = if (this) "1" else "0"

    private fun status(
        readings: Map<Int, Reading>, nowMs: Long, pid: Pid, limitMs: Long = DashboardModel.STALE_MS,
        decode: (IntArray) -> String?,
    ): String {
        val r = readings[pid.id]
        if (!fresh(r, nowMs, limitMs)) return ""
        return StatusBits.parse(r!!.raw)?.let(decode) ?: ""
    }

    fun row(
        nowMs: Long,
        startMs: Long,
        columns: List<Pid>,
        readings: Map<Int, Reading>,
        mark: String?,
        zone: ZoneId,
        staleMs: (Pid) -> Long = { DashboardModel.STALE_MS },
    ): String = buildList {
        add(TIME.format(Instant.ofEpochMilli(nowMs).atZone(zone)))
        add(String.format(Locale.US, "%.1f", (nowMs - startMs) / 1000.0))
        columns.forEach { add(cell(it, readings[it.id], nowMs, staleMs(it))) }
        add(boost(readings, nowMs))
        DECODED.forEach { add(it.second(readings, nowMs)) }
        add(mark?.let { quote(it, force = true) } ?: "")
    }.joinToString(",")

    private fun fresh(r: Reading?, nowMs: Long, limitMs: Long = DashboardModel.STALE_MS) =
        r != null && nowMs - r.timeMs <= limitMs

    private fun cell(pid: Pid, r: Reading?, nowMs: Long, limitMs: Long): String {
        if (!fresh(r, nowMs, limitMs)) return ""
        r!!
        if (pid.decode == null) return if (r.bytes && r.raw.isNotBlank()) quote(r.raw, force = true) else ""
        val v = r.value ?: return ""
        return String.format(Locale.US, "%.${pid.decimals}f", v)
    }

    /** As on the dashboard: needs fresh MAP, takes the last barometric pressure of any age. */
    private fun boost(readings: Map<Int, Reading>, nowMs: Long): String {
        val map = readings[Pids.MAP.id]
        val baro = readings[Pids.BARO.id]?.value ?: return ""
        if (!fresh(map, nowMs)) return ""
        val m = map!!.value ?: return ""
        return String.format(Locale.US, "%.2f", DashboardModel.boostBar(m, baro))
    }

    private fun quote(s: String, force: Boolean = false): String =
        if (force || s.contains(',') || s.contains('"')) "\"" + s.replace("\"", "\"\"") + "\"" else s
}
