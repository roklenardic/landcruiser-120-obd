package dev.lc120.diag.dtc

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
        if (codes.isEmpty()) {
            return listOf("No trouble codes" to "The engine ECU reports no stored or pending codes. Read at $time.")
        }
        return codes.map { title(it) to text(it, descriptions) } +
            ("${codes.size} code${if (codes.size == 1) "" else "s"} · read at $time" to sources(report))
    }

    /** "P0401", or "P0401 · pending" when only the pending request reported it. */
    fun title(c: TroubleCode): String = c.code + if (c.sources.all { it.pending }) " · pending" else ""

    fun text(c: TroubleCode, descriptions: DtcDescriptions): String =
        descriptions.of(c.code) ?: (Dtc.family(c.code) + " (no description in this build)")

    private fun sources(report: Dtc.Report): String =
        "Answered: " + report.results.filterValues { it != null }.keys.joinToString { it.request } +
            ". Codes are read only, never cleared."
}
