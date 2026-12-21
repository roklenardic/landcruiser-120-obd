package dev.lc120.diag

import dev.lc120.diag.dashboard.Fuel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Values from the 21 December 2026 drive (FINDINGS.md). */
class FuelTest {
    @Test fun idle() = assertEquals(0.58, Fuel.litresPerHour(6.0, 800.0), 0.01)

    @Test fun cruise() {
        val lh = Fuel.litresPerHour(30.1, 1938.0)
        assertEquals(7.0, lh, 0.01)
        assertEquals(12.7, Fuel.litresPer100Km(lh, 55.0)!!, 0.05)
    }

    @Test fun noPer100WhenStanding() {
        assertNull(Fuel.litresPer100Km(0.6, 0.0))
        assertNull(Fuel.litresPer100Km(0.6, 4.9))
    }
}
