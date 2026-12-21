package dev.lc120.diag

import dev.lc120.diag.dashboard.Gear
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GearTest {

    @Test fun clustersFromTheDriveGiveTheirGear() {
        // Rows from captures/drive-20261221-065046.csv: speed, rpm.
        assertEquals(3, Gear.estimate(36.0, 2190.0))
        assertEquals(4, Gear.estimate(38.0, 1580.0))
        assertEquals(5, Gear.estimate(54.0, 1800.0))
        assertEquals(1, Gear.estimate(8.0, 1100.0))
    }

    @Test fun everyClusterCentreIsItsOwnGear() {
        Gear.KMH_PER_1000_RPM.forEachIndexed { i, k -> assertEquals(i + 1, Gear.estimate(k * 2, 2000.0)) }
    }

    @Test fun noGearWhenStandingOrClutchIn() {
        assertNull(Gear.estimate(0.0, 770.0))
        assertNull(Gear.estimate(null, 1500.0))
        assertNull(Gear.estimate(30.0, null))
        // Between 4th (24) and 5th (30): 26.5 km/h per 1000 rpm, more than 10 % from both.
        assertNull(Gear.estimate(26.5, 1000.0))
        // Coasting with the engine at idle.
        assertNull(Gear.estimate(50.0, 780.0))
    }
}
