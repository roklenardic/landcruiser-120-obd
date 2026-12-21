package dev.lc120.diag.record

import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One recorded drive. [meta] is null when the app stopped before the drive was closed ("Interrupted"). */
data class Drive(val csv: File, val startMs: Long, val meta: DriveMeta?)

/** The drive files in `files/recordings`: `drive-YYYYMMDD-HHMMSS.csv` plus a `.meta` once finished. */
class DriveStore(val dir: File, private val zone: ZoneId = ZoneId.systemDefault()) {

    fun newFile(startMs: Long, zone: ZoneId = this.zone): File {
        dir.mkdirs()
        val stamp = NAME.format(java.time.Instant.ofEpochMilli(startMs).atZone(zone))
        var f = File(dir, "drive-$stamp.csv")
        var n = 2
        while (f.exists()) f = File(dir, "drive-$stamp-${n++}.csv")
        return f
    }

    fun metaFile(csv: File) = File(csv.parentFile, csv.nameWithoutExtension + ".meta")

    fun list(): List<Drive> {
        val files = dir.listFiles { f -> PATTERN.matches(f.name) } ?: return emptyList()
        return files.map { csv ->
            val meta = DriveMeta.read(metaFile(csv))
            Drive(csv, meta?.startMs ?: startFromName(csv) ?: csv.lastModified(), meta)
        }.sortedByDescending { it.startMs }
    }

    fun delete(drive: Drive) {
        drive.csv.delete()
        metaFile(drive.csv).delete()
    }

    private fun startFromName(csv: File): Long? = runCatching {
        LocalDateTime.parse(csv.name.substring(6, 21), NAME).atZone(zone).toInstant().toEpochMilli()
    }.getOrNull()

    private companion object {
        val NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)
        val PATTERN = Regex("""drive-\d{8}-\d{6}(-\d+)?\.csv""")
    }
}
