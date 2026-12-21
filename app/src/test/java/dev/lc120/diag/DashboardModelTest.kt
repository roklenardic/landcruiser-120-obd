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
        val b = build(r(Pids.MAP, 190.0), r(Pids.BARO, 98.0)).boost
        assertEquals(0.92, b.value!!, 1e-9)
        assertEquals("0.9", b.text)
        assertEquals((0.92 / 1.5).toFloat(), b.fraction, 1e-4f)
    }

    @Test fun negativeBoostShowsZero() {
        val b = build(r(Pids.MAP, 96.0), r(Pids.BARO, 98.0)).boost
        assertEquals(0.0, b.value!!, 0.0)
        assertEquals("0.0", b.text)
    }

    @Test fun boostNeedsBaro() {
        val b = build(r(Pids.MAP, 150.0)).boost
        assertNull(b.value)
        assertEquals("—", b.text)
    }

    @Test fun boostIgnoresOldBaro() {
        val b = build(r(Pids.MAP, 150.0), r(Pids.BARO, 98.0, ageMs = 60_000)).boost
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

    @Test fun railInMpa() {
        val g = build(r(Pids.RAIL, 91.84)).rail
        assertEquals("92", g.text)
        assertEquals("MPa", g.unit)
    }

    private fun block(pid: Pid, raw: String, ageMs: Long = 0) = pid.id to Reading(pid, null, raw, now - ageMs, bytes = true)

    @Test fun clutchDownHidesGearAndShowsC() {
        // 3rd-gear cluster (16.5 km/h per 1000 rpm), clutch released: a gear.
        val moving = arrayOf(r(Pids.SPEED, 33.0), r(Pids.RPM, 2000.0))
        assertEquals(3, build(*moving, block(Pids.UNKNOWN_D3, "21 00 00 00 00")).gear)
        val d = build(*moving, block(Pids.UNKNOWN_D3, "21 00 00 00 03"))
        assertTrue(d.clutchIn)
        assertEquals(null, d.gear)
    }

    @Test fun staleClutchIsIgnored() {
        assertFalse(build(block(Pids.UNKNOWN_D3, "00 00 00 00 03", ageMs = 5_000)).clutchIn)
    }

    @Test fun warmFlag() {
        assertEquals(null, build().warm)
        assertEquals(false, build(block(Pids.UNKNOWN_EA, "8D 00 50")).warm)
        assertEquals(true, build(block(Pids.UNKNOWN_EA, "8D 00 92", ageMs = 600_000)).warm)
    }
}
