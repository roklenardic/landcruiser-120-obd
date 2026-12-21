package dev.lc120.diag.dtc

/** One trouble code as the ECU reported it, and which requests reported it. */
data class TroubleCode(val code: String, val sources: Set<DtcSource>)

/**
 * The read-only requests for trouble codes on this ECU (FINDINGS.md). The Toyota `13` requests and `07`
 * are what ELMScan uses; `03` is the standard OBD request. Clearing codes (`04`, `14`) is blocked app-wide.
 */
enum class DtcSource(val request: String, val label: String, val pending: Boolean) {
    TOYOTA_B0("13B0", "Toyota 13 B0", false),
    TOYOTA_80("1380", "Toyota 13 80", false),
    OBD_STORED("03", "OBD stored", false),
    OBD_PENDING("07", "OBD pending", true),
}

object Dtc {
    /** Two bytes in SAE J2012 form → "P0401". 00 00 is padding, not a code: null. */
    fun decode(hi: Int, lo: Int): String? {
        if (hi == 0 && lo == 0) return null
        val letter = "PCBU"[(hi shr 6) and 0x03]
        return "%c%d%X%02X".format(letter, (hi shr 4) and 0x03, hi and 0x0F, lo)
    }

    /**
     * Codes in a reply payload to [request] (e.g. `53 01 04 01` to `13…`). Null when the ECU refused the
     * request (`7F …`) or the reply is for something else; empty list for "no codes".
     * After the reply byte comes either a count and then pairs (odd length: CAN form) or just pairs.
     */
    fun parse(request: String, payload: IntArray): List<String>? {
        val service = request.take(2).toIntOrNull(16) ?: return null
        if (payload.isEmpty() || payload[0] != service + 0x40) return null
        val body = payload.copyOfRange(1, payload.size)
        val pairs = if (body.size % 2 == 1) body.copyOfRange(1, body.size) else body
        return (0 until pairs.size / 2).mapNotNull { decode(pairs[2 * it], pairs[2 * it + 1]) }.distinct()
    }

    /** One read: per request the codes, or null when the ECU did not answer it. */
    /**
     * [results] per request (null = no answer); [sinceCleared] holds the standard "since codes cleared"
     * values that answered (Pids.CLEAR_HISTORY), by PID id.
     */
    data class Report(
        val results: Map<DtcSource, List<String>?>,
        val timeMs: Long,
        val sinceCleared: Map<Int, Double> = emptyMap(),
    ) {
        val codes: List<TroubleCode> get() = merge(results.mapNotNull { (k, v) -> v?.let { k to it } }.toMap())
        val answered: Boolean get() = results.values.any { it != null }
    }

    /** Merges per-request results into one list, sorted by code. */
    fun merge(results: Map<DtcSource, List<String>>): List<TroubleCode> =
        results.flatMap { (src, codes) -> codes.map { it to src } }
            .groupBy({ it.first }, { it.second })
            .map { (code, srcs) -> TroubleCode(code, srcs.toSet()) }
            .sortedBy { it.code }

    /** What a code's letter and second digit say, for codes without a description. */
    fun family(code: String): String {
        val system = when (code.firstOrNull()) {
            'P' -> "Engine / transmission"
            'C' -> "Chassis"
            'B' -> "Body"
            'U' -> "Network"
            else -> "Unknown"
        }
        val digit = code.getOrNull(1)
        val maker = if (code.firstOrNull() == 'P') digit == '1' else digit == '1' || digit == '2'
        return "$system, " + if (maker) "Toyota-specific" else "generic"
    }
}
