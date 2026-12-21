package dev.lc120.diag.record

import java.io.File
import java.util.Properties

enum class EndReason(val text: String) {
    USER("Stopped by you"),
    DISCONNECT("Disconnected by you"),
    CAR("Car disconnected"),
    NO_DONGLE("No dongle for 10 min"),
    STORAGE("Storage error"),
}

/** Written next to a finished drive's CSV; a CSV without one was interrupted. */
data class DriveMeta(val startMs: Long, val endMs: Long, val rows: Int, val reason: EndReason) {

    fun write(file: File) {
        val p = Properties()
        p["startMs"] = startMs.toString()
        p["endMs"] = endMs.toString()
        p["rows"] = rows.toString()
        p["reason"] = reason.name
        file.outputStream().use { p.store(it, null) }
    }

    companion object {
        fun read(file: File): DriveMeta? = runCatching {
            val p = Properties()
            file.inputStream().use { p.load(it) }
            DriveMeta(
                p.getProperty("startMs").toLong(),
                p.getProperty("endMs").toLong(),
                p.getProperty("rows").toInt(),
                EndReason.valueOf(p.getProperty("reason")),
            )
        }.getOrNull()
    }
}
