package dev.lc120.diag

import dev.lc120.diag.dashboard.TrendHistory
import org.junit.Assert.assertEquals
import org.junit.Test

/** The phone tiles' 60-second trend lines. */
class TrendHistoryTest {
    @Test fun dropsOldPoints() {
        val h = TrendHistory(windowMs = 60_000)
        h.add("BOOST", 0.1, 0)
        h.add("BOOST", 0.5, 30_000)
        h.add("BOOST", 0.9, 61_000)
        assertEquals(listOf(30_000L to 0.5, 61_000L to 0.9), h.points("BOOST", 61_000))
    }

    @Test fun keepsGapsAsNull() {
        val h = TrendHistory()
        h.add("RPM", 800.0, 0)
        h.add("RPM", null, 500)
        assertEquals(listOf(0L to 800.0, 500L to null), h.points("RPM", 500))
    }

    @Test fun separatePerLabel() {
        val h = TrendHistory()
        h.add("RPM", 800.0, 0)
        h.add("COOLANT", 84.0, 0)
        assertEquals(1, h.points("RPM", 0).size)
        assertEquals(emptyList<Pair<Long, Double?>>(), h.points("RAIL", 0))
    }
}
