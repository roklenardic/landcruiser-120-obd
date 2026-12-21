package dev.lc120.diag.ac

import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids

/** One stretch of a bit lane: [on] from [startMs] to [endMs]. */
data class Segment(val startMs: Long, val endMs: Long, val on: Boolean)

/**
 * A status bit in the window. [name] is "D3 4.7" = block 21D3, data byte 4, bit 7 (0x80); [label] is its
 * meaning when known ("Compressor"), otherwise the name.
 */
data class Lane(val name: String, val segments: List<Segment>, val onNow: Boolean?, val label: String = name)

/**
 * The A/C screen's history: the status blocks (21E6 holds the A/C signal, see FINDINGS.md; 21D3, 21EE) and
 * the values the A/C affects (rpm idle-up, load, battery), for the last [keepMs]. The compressor always
 * has a lane; every other bit gets one when it changes, with its meaning when known.
 */
class AcHistory(private val keepMs: Long = 10 * 60_000L) {

    data class Point(val tMs: Long, val value: Double?)

    private val blocks = BLOCKS.associateWith { ArrayDeque<Pair<Long, IntArray>>() }
    private val lastBlockTime = mutableMapOf<Int, Long>()
    private val values = VALUES.associateWith { ArrayDeque<Point>() }

    /** Takes new block replies (each reply once) and the current values from [readings]. */
    @Synchronized
    fun sample(readings: Map<Int, Reading>, nowMs: Long, staleMs: Long = 3_000) {
        for (pid in BLOCKS) {
            val r = readings[pid.id] ?: continue
            if (!r.bytes || lastBlockTime[pid.id] == r.timeMs) continue
            val bytes = parse(r.raw) ?: continue
            lastBlockTime[pid.id] = r.timeMs
            blocks.getValue(pid).trim(nowMs).addLast(r.timeMs to bytes)
        }
        for (pid in VALUES) {
            val r = readings[pid.id]
            val v = r?.value?.takeIf { nowMs - r.timeMs <= staleMs }
            values.getValue(pid).trim(nowMs).addLast(Point(nowMs, v))
        }
    }

    @Synchronized
    fun points(pid: Pid, sinceMs: Long): List<Point> = values[pid]?.filter { it.tMs >= sinceMs }.orEmpty()

    /**
     * Lanes for every bit that was both set and clear since [sinceMs], in block, byte and bit order.
     * A gap of more than [gapMs] between replies ends a segment (no data there).
     */
    @Synchronized
    fun lanes(sinceMs: Long, nowMs: Long, gapMs: Long = 5_000): List<Lane> = buildList {
        for (pid in BLOCKS) {
            val samples = blocks.getValue(pid).filter { it.first >= sinceMs }
            if (samples.size < 2) continue
            val width = samples.maxOf { it.second.size }
            for (byte in 0 until width) for (bit in 7 downTo 0) {
                val name = laneName(pid, byte, bit)
                if (name in HIDDEN) continue
                val states = samples.map { (t, b) -> t to (b.getOrNull(byte)?.let { (it shr bit) and 1 == 1 }) }
                val seen = states.mapNotNull { it.second }.toSet()
                if (seen.size < 2 && name != COMPRESSOR) continue
                val onNow = states.last().second.takeIf { nowMs - states.last().first <= gapMs }
                add(Lane(name, segments(states, nowMs, gapMs), onNow, NAMES[name] ?: name))
            }
        }
    }.sortedBy { if (it.name == COMPRESSOR) 0 else if (it.name in NAMES) 1 else 2 }

    private fun segments(states: List<Pair<Long, Boolean?>>, nowMs: Long, gapMs: Long): List<Segment> {
        val out = mutableListOf<Segment>()
        for (i in states.indices) {
            val (t, on) = states[i]
            on ?: continue
            val next = states.getOrNull(i + 1)?.first ?: nowMs
            val end = if (next - t > gapMs) t + gapMs else next
            val last = out.lastOrNull()
            if (last != null && last.on == on && last.endMs == t) out[out.size - 1] = last.copy(endMs = end)
            else out += Segment(t, end, on)
        }
        return out
    }

    private fun <T> ArrayDeque<T>.trim(nowMs: Long): ArrayDeque<T> = apply {
        while (isNotEmpty() && nowMs - time(first()) > keepMs) removeFirst()
    }

    private fun time(item: Any?): Long = when (item) {
        is Point -> item.tMs
        is Pair<*, *> -> item.first as Long
        else -> 0
    }

    companion object {
        val BLOCKS: List<Pid> = listOf(Pids.STATUS_E6, Pids.UNKNOWN_D3, Pids.UNKNOWN_EE)

        /** 21E6 byte 1 bit 5: the A/C signal; cycles like a compressor (FINDINGS.md). */
        const val COMPRESSOR = "E6 1.5"

        /** Known bits (FINDINGS.md, "Status bits decoded"). */
        val NAMES = mapOf(
            COMPRESSOR to "Compressor",
            "E6 1.2" to "Brake",
            "E6 1.3" to "Electrical load",
            "E6 1.7" to "Starter",
            "EE 1.3" to "EGR valve",
            "EE 2.2" to "Foot off accel",
        )

        /**
         * Not on/off signals: `21D3` byte 1 is the road speed in km/h, and D3 5.0 / 5.1 are the brake again
         * (same as E6 1.2).
         */
        val HIDDEN = (0..7).map { "D3 1.$it" }.toSet() + setOf("D3 5.0", "D3 5.1")
        val VALUES: List<Pid> = listOf(Pids.RPM, Pids.LOAD, Pids.VOLTAGE)

        /** "D3 4.7": block, 1-based data byte, bit (7 = 0x80). */
        fun laneName(pid: Pid, byte: Int, bit: Int) = "%02X %d.%d".format(pid.id, byte + 1, bit)

        /** "00 00 00 80 00" → bytes; null when it is not hex bytes. */
        fun parse(raw: String): IntArray? = runCatching {
            raw.trim().split(Regex("\\s+")).map { it.toInt(16) }.toIntArray()
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }
}
