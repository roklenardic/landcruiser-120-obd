package dev.lc120.diag

import dev.lc120.diag.car.DetailsScreen
import dev.lc120.diag.car.HelpScreen
import dev.lc120.diag.dashboard.Box
import dev.lc120.diag.dashboard.DashboardLayout
import dev.lc120.diag.dashboard.DashboardModel
import dev.lc120.diag.session.PollPlans
import dev.lc120.diag.session.Reading
import dev.lc120.diag.toyota.Help
import dev.lc120.diag.toyota.Pids
import dev.lc120.diag.toyota.ValueHelp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Load bar, Details staleness and value help. */
class NewBitsTest {

    @Test fun loadGaugeFromCalculatedLoad() {
        val now = 10_000L
        val d = DashboardModel.build(mapOf(Pids.LOAD.id to Reading(Pids.LOAD, 45.0, "73", now)), now)
        assertEquals("45", d.load.text)
        assertEquals(0.45f, d.load.fraction, 0.001f)
        assertTrue(d.load in d.all)
    }

    @Test fun loadBarSitsLeftOfDialAndBars() {
        for ((w, h) in listOf(800f to 480f, 800f to 400f, 1280f to 720f, 1920f to 720f)) {
            val l = DashboardLayout.compute(Box(0f, 0f, w, h))
            assertTrue("load inside the screen", l.load.left >= 0f && l.load.bottom <= h)
            assertTrue("bar panel clear", l.load.right < l.bars[0].left - (l.bars[2].bottom - l.bars[0].top) * 0.12f)
            // Nearest point of the boost dial circle to the load track.
            val b = l.boost
            val dy = maxOf(0f, maxOf(l.load.top - b.cy, b.cy - l.load.bottom))
            val reach = if (dy >= b.radius) 0f else kotlin.math.sqrt(b.radius * b.radius - dy * dy)
            assertTrue("dial clear at ${w}x$h", l.load.right < b.cx - reach)
        }
    }

    @Test fun loadIsPolledEveryDashCycle() {
        assertTrue(Pids.LOAD in PollPlans.DASH.cycle(0) && Pids.LOAD in PollPlans.DASH.cycle(7))
    }

    @Test fun detailsKeepSlowValuesBetweenTurns() {
        // A slow value comes round every slow.size × cycle commands at ~60 ms each on the truck.
        val plan = PollPlans.DETAILS
        val realPeriodMs = (plan.periodSeconds(Pids.COOLANT, perCommandS = 0.075)!! * 1000).toLong()
        assertTrue(DetailsScreen.staleMs(Pids.COOLANT) > realPeriodMs)
        assertEquals(DashboardModel.STALE_MS, DetailsScreen.staleMs(Pids.RPM))
    }

    @Test fun everyLiveValueHasHelp() {
        for (pid in Pids.LIVE) assertNotNull(pid.name, ValueHelp.forPid(pid))
    }

    @Test fun helpRowsSkipMissingNote() {
        assertEquals(3, HelpScreen.rows(Help("a", "b", "c")).size)
        assertEquals("Good to know", HelpScreen.rows(Help("a", "b", "c", "d")).last().first)
    }
}

class TyresTest {
    @Test fun speedAndDistanceCorrectedForTheLargerTyres() {
        assertEquals(776.2, dev.lc120.diag.toyota.Tyres.STOCK_MM, 0.1)
        assertEquals(802.8, dev.lc120.diag.toyota.Tyres.FITTED_MM, 0.1)
        assertEquals(103.4, Pids.SPEED.decode!!(intArrayOf(100)), 0.1)
        assertEquals(1034.1, Pids.DISTANCE_SINCE_CLEAR.decode!!(intArrayOf(0x03, 0xE8)), 0.1)
    }
}

class GearHoldTest {
    @Test fun keepsLastGearThroughShortGaps() {
        val h = dev.lc120.diag.dashboard.GearHold()
        assertEquals(3, h.step(3, false, 0))
        assertEquals(3, h.step(null, false, 1_500))
        assertEquals(null, h.step(null, false, 2_100))
        assertEquals(4, h.step(4, false, 3_000))
    }

    @Test fun standingClearsAtOnce() {
        val h = dev.lc120.diag.dashboard.GearHold()
        h.step(1, false, 0)
        assertEquals(null, h.step(null, true, 100))
    }
}
