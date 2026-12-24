package dev.lc120.diag.car

import dev.lc120.diag.dashboard.DashboardModel
import dev.lc120.diag.dashboard.Severity
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pid
import java.util.Locale

/** Texts for the car screens: short enough to read while driving, never showing old values as current. */
object CarText {
    const val MAX_STATUS = 48

    /** True while the link is up, or down but being reconnected for a recording: offer Disconnect then. */
    fun linkActive(link: LinkState, recording: Boolean): Boolean =
        link is LinkState.Busy || link is LinkState.Ready || (recording && link is LinkState.Failed)

    fun status(link: LinkState, reconnecting: Boolean = false): String = when (link) {
        is LinkState.Failed if reconnecting -> "Dongle lost · reconnecting…"
        LinkState.Disconnected -> "Not connected"
        is LinkState.Busy -> "Connecting… ${link.step}".cap()
        is LinkState.Ready -> "● Connected"
        is LinkState.Failed -> shortReason(link.reason)
    }

    private fun shortReason(reason: String): String {
        val r = reason.lowercase()
        return when {
            "permission" in r || "securityexception" in r -> "Bluetooth permission missing: open the app on the phone"
            "no reply from dongle" in r -> "Dongle not responding"
            "link lost" in r || "read failed" in r || "socket" in r || "broken pipe" in r -> "Dongle connection lost"
            "no answer from engine" in r -> "No answer from engine (ignition on?)"
            "timeout" in r || "no reply to" in r -> "Dongle not responding"
            else -> reason.cap()
        }
    }

    private fun String.cap() = if (length <= MAX_STATUS) this else take(MAX_STATUS - 1) + "…"

    /** One Details row: value, unit and raw bytes, or "—" when missing or older than the stale limit. */
    fun detail(pid: Pid, reading: Reading?, nowMs: Long, staleMs: Long = DashboardModel.STALE_MS): String {
        val v = reading?.value
        if (v == null || nowMs - reading.timeMs > staleMs) return "—"
        val text = String.format(Locale.US, "%.${pid.decimals}f", v)
        val unit = if (pid.unit.isEmpty()) "" else " ${pid.unit}"
        val raw = reading.raw.takeIf { it.isNotBlank() }?.let { "   raw $it" } ?: ""
        return "$text$unit$raw"
    }

    /** Gauge label in caps, with a warning sign when not normal (the colour alone must not carry it). */
    fun gaugeLabel(label: String, severity: Severity): String {
        val caps = label.uppercase(Locale.US)
        return if (severity == Severity.NORMAL) caps else "⚠ $caps"
    }

    /** Recording time: "mm:ss", or "h:mm:ss" from one hour. */
    fun elapsed(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.US, "%02d:%02d", m, sec)
    }
}
