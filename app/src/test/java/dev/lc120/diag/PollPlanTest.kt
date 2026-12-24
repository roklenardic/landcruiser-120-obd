package dev.lc120.diag

import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.PER_COMMAND_S
import dev.lc120.diag.session.PollPlan
import dev.lc120.diag.session.PollPlans
import dev.lc120.diag.toyota.Pids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PollPlanTest {

    @Test fun dashFastEveryCycle() {
        for (n in 0..39) {
            val c = PollPlans.DASH.cycle(n)
            assertTrue("cycle $n", Pids.RPM in c && Pids.MAP in c && Pids.SPEED in c)
        }
    }

    @Test fun dashSlowRotates() {
        val slow = (0..3).map { n -> PollPlans.DASH.cycle(n).single { it in PollPlans.DASH.slow } }
        assertEquals(listOf(Pids.COOLANT, Pids.INTAKE_AIR, Pids.VOLTAGE, Pids.RAIL), slow)
    }

    @Test fun baroOnFirstCycleThenRare() {
        assertTrue(Pids.BARO in PollPlans.DASH.cycle(0))
        assertTrue(Pids.BARO in PollPlans.DASH.cycle(20))
        for (n in 1..19) assertFalse("cycle $n", Pids.BARO in PollPlans.DASH.cycle(n))
    }

    @Test fun liveAndRawAreFlat() {
        assertEquals(Pids.LIVE, PollPlans.forMode(PollMode.LIVE)!!.cycle(5))
        assertEquals(Pids.RAW, PollPlans.forMode(PollMode.RAW)!!.cycle(5))
        assertNull(PollPlans.forMode(PollMode.OFF))
    }

    @Test fun detailsCoversAllLive() {
        val seen = (0..19).flatMap { PollPlans.DETAILS.cycle(it) }.map { it.id }.toSet()
        assertEquals(Pids.LIVE.map { it.id }.toSet(), seen)
    }

    @Test fun withExtraUsesOwnSlot() {
        val p = PollPlans.DASH.withExtra(listOf(Pids.SPEED, Pids.LOAD, Pids.MAF, Pids.RPM, Pids.COOLANT, Pids.BARO))
        assertEquals(PollPlans.DASH.slow, p.slow)
        assertEquals(listOf(Pids.MAF), p.extra)
        assertEquals(listOf(Pids.RPM, Pids.MAP, Pids.SPEED, Pids.LOAD, Pids.COOLANT, Pids.MAF, Pids.STATUS_E6, Pids.BARO), p.cycle(0))
        assertEquals(listOf(Pids.RPM, Pids.MAP, Pids.SPEED, Pids.LOAD, Pids.INTAKE_AIR, Pids.MAF, Pids.UNKNOWN_D3), p.cycle(1))
        assertEquals(PollPlans.DASH.fast, p.fast)
        assertEquals(PollPlans.DASH.rare, p.rare)
        assertEquals(PollPlans.DASH.rareEvery, p.rareEvery)
    }

    @Test fun withExtraOnFastOnlyPlan() {
        val p = PollPlan(fast = listOf(Pids.RPM)).withExtra(listOf(Pids.SPEED))
        assertEquals(listOf(Pids.SPEED), p.extra)
    }

    @Test fun slowPeriodEstimate() {
        assertEquals(4 * 5 * PER_COMMAND_S, PollPlans.DASH.slowPeriodSeconds(), 1e-9)
        assertEquals(2 * PER_COMMAND_S, PollPlan(fast = listOf(Pids.RPM, Pids.MAP)).slowPeriodSeconds(), 1e-9)
    }

    @Test fun dashboardValuesStayFreshWithManyExtras() {
        val all = dev.lc120.diag.record.Recording.columns(
            (dev.lc120.diag.record.Recording.OPTIONAL_VALUES + dev.lc120.diag.record.Recording.RAW_BLOCKS).map { it.id }.toSet(),
        )
        val p = PollPlans.DASH.withExtra(all)
        // 4 dashboard bars, cycles of RPM + MAP + speed + load + one bar + one extra + one status block:
        // 4 × 7 × 0.08 s, under the 3 s stale limit
        val c = 7 * PER_COMMAND_S
        assertEquals(4 * c, p.periodSeconds(Pids.COOLANT)!!, 1e-9)
        assertEquals(c, p.periodSeconds(Pids.RPM)!!, 1e-9)
        assertEquals(c, p.periodSeconds(Pids.SPEED)!!, 1e-9)
        assertEquals(4 * c, p.periodSeconds(Pids.UNKNOWN_D3)!!, 1e-9)
        assertTrue(p.periodSeconds(Pids.INJ_VOLUME)!! * 1000 < dev.lc120.diag.dashboard.DashboardModel.FUEL_STALE_MS)
        assertEquals(20 * c, p.periodSeconds(Pids.BARO)!!, 1e-9)
        assertTrue(p.periodSeconds(Pids.COOLANT)!! * 1000 < dev.lc120.diag.dashboard.DashboardModel.STALE_MS)
    }
}
