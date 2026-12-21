package dev.lc120.diag.log

import java.io.File
import java.io.FileWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * One text file per connection, in the app's private files dir (logs/).
 * Pull with: adb shell run-as dev.lc120.diag cat files/logs/<name>
 *
 * Line format: `HH:mm:ss.SSS KIND text`, KIND is TX, RX, MARK or INFO.
 * Carriage returns inside replies are written as " | ".
 */
class SessionLog(dir: File) {
    val file: File
    private val writer: FileWriter

    init {
        dir.mkdirs()
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        file = File(dir, "session-$stamp.log")
        writer = FileWriter(file, true)
    }

    fun tx(text: String) = write("TX", text)
    fun rx(text: String) = write("RX", text)
    fun mark(text: String) = write("MARK", text)
    fun info(text: String) = write("INFO", text)

    @Synchronized
    private fun write(kind: String, text: String) {
        val time = LocalDateTime.now().format(TIME)
        val clean = text.split('\r', '\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" | ")
        runCatching {
            writer.write("$time $kind $clean\n")
            writer.flush()
        }
    }

    @Synchronized
    fun close() {
        runCatching { writer.close() }
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    }
}
