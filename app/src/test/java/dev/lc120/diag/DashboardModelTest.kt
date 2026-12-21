package dev.lc120.diag

import dev.lc120.diag.dashboard.DashboardModel
import dev.lc120.diag.dashboard.Severity
import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardModelTest {

    private val now = 1_000_000L

    private fun r(pid: Pid, value: Double, ageMs: Long = 0) = pid.id to Reading(pid, value, "", now - ageMs)

    private fun build(vararg rs: Pair<Int, Reading>) = DashboardModel.build(mapOf(*rs), now)

    @Test fun boostIsMapMinusBaroInBar() {
        val b = build(r(Pids.MAP, 1.90), r(Pids.BARO, 0.98)).boost
        assertEquals(0.92, b.value!!, 1e-9)
        assertEquals("0.9", b.text)
        assertEquals((0.92 / 1.5).toFloat(), b.fraction, 1e-4f)
    }

    @Test fun negativeBoostShowsZero() {
        val b = build(r(Pids.MAP, 0.96), r(Pids.BARO, 0.98)).boost
        assertEquals(0.0, b.value!!, 0.0)
        assertEquals("0.0", b.text)
    }

    @Test fun boostNeedsBaro() {
        val b = build(r(Pids.MAP, 1.50)).boost
        assertNull(b.value)
        assertEquals("—", b.text)
    }

    @Test fun boostIgnoresOldBaro() {
        val b = build(r(Pids.MAP, 1.50), r(Pids.BARO, 0.98, ageMs = 60_000)).boost
        assertFalse(b.stale)
    }

    @Test fun coolantSeverity() {
        assertEquals(Severity.NORMAL, build(r(Pids.COOLANT, 104.0)).coolant.severity)
        val warn = build(r(Pids.COOLANT, 105.0)).coolant
        assertEquals(Severity.WARN, warn.severity)
        assertEquals("105", warn.text)
        assertEquals(Severity.ALARM, build(r(Pids.COOLANT, 110.0)).coolant.severity)
    }

    @Test fun intakeSeverity() {
        assertEquals(Severity.NORMAL, build(r(Pids.INTAKE_AIR, 59.0)).intake.severity)
        assertEquals(Severity.WARN, build(r(Pids.INTAKE_AIR, 60.0)).intake.severity)
    }

    @Test fun batterySeverity() {
        assertEquals(Severity.WARN, build(r(Pids.VOLTAGE, 12.4)).battery.severity)
        val ok = build(r(Pids.VOLTAGE, 14.1)).battery
        assertEquals(Severity.NORMAL, ok.severity)
        assertEquals("14.1", ok.text)
        assertEquals(Severity.WARN, build(r(Pids.VOLTAGE, 15.1)).battery.severity)
    }

    @Test fun fractionIsClamped() {
        assertEquals(1f, build(r(Pids.RPM, 5000.0)).rpm.fraction, 0f)
        assertEquals(0f, build(r(Pids.COOLANT, 20.0)).coolant.fraction, 0f)
    }

    @Test fun staleAfterThreeSeconds() {
        assertTrue(build(r(Pids.RPM, 800.0, ageMs = 3_001)).rpm.stale)
        assertFalse(build(r(Pids.RPM, 800.0, ageMs = 2_999)).rpm.stale)
    }

    @Test fun missingValueShowsDash() {
        val d = build()
        for (g in listOf(d.boost, d.rpm, d.coolant, d.intake, d.battery, d.rail)) {
            assertNull(g.label, g.value)
            assertEquals(g.label, "—", g.text)
            assertTrue(g.label, g.stale)
        }
    }

    @Test fun railInBar() {
        val g = build(r(Pids.RAIL, 918.4)).rail
        assertEquals("918", g.text)
        assertEquals("bar", g.unit)
    }

    @Test fun fuelPer100WhileMoving() {
        val f = build(r(Pids.RPM, 1938.0), r(Pids.SPEED, 55.0), r(Pids.INJ_VOLUME, 30.1, ageMs = 4_000)).fuel
        assertEquals("12.7", f.text)
        assertEquals("l/100 km", f.unit)
        assertFalse(f.stale)
    }

    @Test fun fuelPerHourWhenStanding() {
        val f = build(r(Pids.RPM, 800.0), r(Pids.SPEED, 0.0), r(Pids.INJ_VOLUME, 6.0)).fuel
        assertEquals("0.6", f.text)
        assertEquals("l/h", f.unit)
    }

    @Test fun fuelNeedsFreshInjection() {
        val f = build(r(Pids.RPM, 800.0), r(Pids.SPEED, 0.0), r(Pids.INJ_VOLUME, 6.0, ageMs = 7_000)).fuel
        assertNull(f.value)
        assertTrue(f.stale)
    }
}
