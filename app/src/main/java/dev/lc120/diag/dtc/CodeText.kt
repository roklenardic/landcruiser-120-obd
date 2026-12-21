package dev.lc120.diag.dtc

import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The trouble-code list as (title, text) lines, the same on the phone and in the car. */
object CodeText {

    fun lines(report: Dtc.Report?, connected: Boolean, descriptions: DtcDescriptions): List<Pair<String, String>> {
        if (report == null) {
            return listOf(
                if (connected) "Not read yet" to "Tap Read again."
                else "Not connected" to "Connect to the dongle, then read the codes.",
            )
        }
        val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(report.timeMs))
        if (!report.answered) {
            return listOf("No answer" to "The engine ECU answered none of the trouble-code requests ($time).")
        }
        val codes = report.codes
        val history = listOfNotNull(sinceCleared(report))
        if (codes.isEmpty()) {
            return listOf("No trouble codes" to "The engine ECU reports no stored or pending codes. Read at $time.") + history
        }
        return codes.map { title(it) to text(it, descriptions) } + history +
            ("${codes.size} code${if (codes.size == 1) "" else "s"} · read at $time" to sources(report))
    }

    /** "6031 km · 53 warm-ups · 0 km with the check-engine light on", or null when none answered. */
    fun sinceCleared(report: Dtc.Report): Pair<String, String>? {
        val h = report.sinceCleared
        fun v(pid: Pid) = h[pid.id]?.toLong()
        val parts = listOfNotNull(
            v(Pids.DISTANCE_SINCE_CLEAR)?.let { "$it km" },
            v(Pids.WARMUPS_SINCE_CLEAR)?.let { "$it warm-ups" },
            v(Pids.TIME_SINCE_CLEAR)?.let { duration(it) },
            v(Pids.MIL_DISTANCE)?.let { "$it km with the check-engine light on" },
        )
        return if (parts.isEmpty()) null else "Since codes were last cleared" to parts.joinToString(" · ")
    }

    /** Minutes as "45 min", "12 h 5 min" or "3 d 4 h" of engine running. */
    private fun duration(min: Long): String = when {
        min < 60 -> "$min min running"
        min < 24 * 60 -> "${min / 60} h ${min % 60} min running"
        else -> "${min / (24 * 60)} d ${min / 60 % 24} h running"
    }

    /** "P0401", or "P0401 · pending" when only the pending request reported it. */
    fun title(c: TroubleCode): String = c.code + if (c.sources.all { it.pending }) " · pending" else ""

    fun text(c: TroubleCode, descriptions: DtcDescriptions): String =
        descriptions.of(c.code) ?: (Dtc.family(c.code) + " (no description in this build)")

    private fun sources(report: Dtc.Report): String =
        "Answered: " + report.results.filterValues { it != null }.keys.joinToString { it.request } +
            ". Codes are read only, never cleared."
}
