package dev.lc120.diag.dashboard

/** Recent values per gauge for the phone's trend lines; null marks a gap (stale or missing). */
class TrendHistory(private val windowMs: Long = 60_000) {
    private val series = mutableMapOf<String, ArrayDeque<Pair<Long, Double?>>>()

    @Synchronized
    fun add(label: String, value: Double?, tMs: Long) {
        val q = series.getOrPut(label) { ArrayDeque() }
        q.addLast(tMs to value)
        while (q.isNotEmpty() && tMs - q.first().first > windowMs) q.removeFirst()
    }

    @Synchronized
    fun points(label: String, nowMs: Long): List<Pair<Long, Double?>> =
        series[label]?.filter { nowMs - it.first <= windowMs }.orEmpty()
}
