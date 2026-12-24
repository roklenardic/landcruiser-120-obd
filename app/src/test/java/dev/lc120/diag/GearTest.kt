package dev.lc120.diag

import dev.lc120.diag.dashboard.Gear
import dev.lc120.diag.toyota.Tyres
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GearTest {

    @Test fun clustersFollowTheSixSpeedRatios() {
        // As the engine computer reports it (stock tyres), then corrected to true speed.
        val reported = listOf(8.56, 16.30, 23.99, 29.92, 35.69, 44.67)
        Gear.KMH_PER_1000_RPM.zip(reported).forEach { (got, want) -> assertEquals(want * Tyres.SPEED_FACTOR, got, 0.03) }
        assertEquals(1.035, Tyres.SPEED_FACTOR, 0.001)
    }

    /** A recorded speed (stock-tyre reading) corrected the way the app now decodes it. */
    private fun est(reported: Double, rpm: Double) = Gear.estimate(reported * Tyres.SPEED_FACTOR, rpm)

    @Test fun rowsFromTheDrivesGiveTheirGear() {
        // Speed and rpm as recorded on 21 and 24 December.
        assertEquals(1, est(8.0, 1100.0))
        assertEquals(1, est(7.0, 920.0))
        assertEquals(2, est(36.0, 2190.0))
        assertEquals(2, est(26.0, 1620.0))
        assertEquals(3, est(38.0, 1580.0))
        assertEquals(4, est(54.0, 1800.0))
        assertEquals(4, est(74.0, 2470.0))
    }

    @Test fun secondGearIsNotSkipped() {
        // Pulling away 1-2-3-4 at about 2000 rpm.
        assertEquals(
            listOf(1, 2, 3, 4),
            listOf(16.0 to 2000.0, 32.0 to 2000.0, 47.0 to 2000.0, 59.0 to 2000.0).map { Gear.estimate(it.first, it.second) },
        )
    }

    @Test fun everyClusterCentreIsItsOwnGear() {
        Gear.KMH_PER_1000_RPM.forEachIndexed { i, k -> assertEquals(i + 1, Gear.estimate(k * 2, 2000.0)) }
    }

    @Test fun noGearWhenStandingOrClutchIn() {
        assertNull(Gear.estimate(0.0, 770.0))
        assertNull(Gear.estimate(null, 1500.0))
        assertNull(Gear.estimate(30.0, null))
        // Between 2nd (16.3) and 3rd (24.0) at speed: 20 km/h per 1000 rpm.
        assertNull(Gear.estimate(40.0, 2000.0))
        // Coasting with the engine at idle.
        assertNull(Gear.estimate(50.0, 780.0))
    }
}
