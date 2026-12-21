package dev.lc120.diag.elm

/** One reassembled CAN message from one ECU (ISO-TP frames joined). */
class CanMessage(val header: String, val payload: IntArray) {
    override fun toString(): String = "$header ${payload.joinToString(" ") { "%02X".format(it) }}"
}

sealed interface ElmResult {
    val raw: String

    /** CAN data, e.g. `7E8 04 61 0C 12 C0`. */
    class Data(val messages: List<CanMessage>, override val raw: String) : ElmResult

    /** NO DATA, ?, BUS INIT: ...ERROR, CAN ERROR and so on. */
    class Error(val message: String, override val raw: String) : ElmResult

    /** Anything else: OK, ELM327 v2.3, 12.6V ... */
    class Text(val lines: List<String>, override val raw: String) : ElmResult
}

/**
 * Parses an ELM327 reply (everything before the `>` prompt).
 * Expects headers on (ATH1) and spaces on (the default), as the app's init sets them up.
 */
object ElmParser {
    private val ERROR_MARKERS = listOf(
        "NO DATA", "ERROR", "UNABLE TO CONNECT", "STOPPED", "BUFFER FULL",
        "BUS BUSY", "LV RESET", "ACT ALERT", "CAN ERROR",
    )
    private val FRAME = Regex("^([0-9A-F]{3}) ((?:[0-9A-F]{2} ?)+)$")

    fun parse(raw: String, sent: String? = null): ElmResult {
        val echo = sent?.replace(" ", "")?.uppercase()
        val lines = raw.split('\r', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "SEARCHING..." }
            .filter { echo == null || it.replace(" ", "").uppercase() != echo }

        lines.firstOrNull { line -> line == "?" || ERROR_MARKERS.any { line.contains(it) } }
            ?.let { return ElmResult.Error(it, raw) }

        val frames = lines.mapNotNull { line ->
            FRAME.matchEntire(line)?.let { m ->
                m.groupValues[1] to m.groupValues[2].trim().split(' ').map { it.toInt(16) }.toIntArray()
            }
        }
        if (frames.isEmpty()) return ElmResult.Text(lines, raw)
        return ElmResult.Data(assemble(frames), raw)
    }

    /** Joins ISO-TP single, first and consecutive frames per header. */
    private fun assemble(frames: List<Pair<String, IntArray>>): List<CanMessage> {
        val out = mutableListOf<CanMessage>()
        val pending = mutableMapOf<String, Pair<Int, MutableList<Int>>>()
        for ((header, bytes) in frames) {
            if (bytes.isEmpty()) continue
            val pci = bytes[0]
            when (pci shr 4) {
                0x0 -> {
                    val len = pci and 0x0F
                    out += CanMessage(header, bytes.copyOfRange(1, minOf(1 + len, bytes.size)))
                }
                0x1 -> if (bytes.size >= 2) {
                    val total = ((pci and 0x0F) shl 8) or bytes[1]
                    pending[header] = total to bytes.drop(2).toMutableList()
                }
                0x2 -> pending[header]?.let { (total, buf) ->
                    buf += bytes.drop(1)
                    if (buf.size >= total) {
                        out += CanMessage(header, buf.take(total).toIntArray())
                        pending.remove(header)
                    }
                }
            }
        }
        // A multi-frame reply that was cut short is still returned, so the raw bytes are visible.
        pending.forEach { (header, p) -> out += CanMessage(header, p.second.toIntArray()) }
        return out
    }
}
