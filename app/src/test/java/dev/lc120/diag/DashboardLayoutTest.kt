package dev.lc120.diag

import dev.lc120.diag.dashboard.Box
import dev.lc120.diag.dashboard.DashboardLayout
import dev.lc120.diag.dashboard.Dial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class DashboardLayoutTest {

    private fun Box.contains(o: Box) = o.left >= left && o.top >= top && o.right <= right && o.bottom <= bottom

    private fun Dial.square() = Box(cx - radius, cy - radius, cx + radius, cy + radius)

    @Test fun layoutFitsCommonSizes() {
        val areas = listOf(Box(0f, 0f, 800f, 480f), Box(0f, 0f, 1280f, 720f), Box(0f, 0f, 1920f, 720f), Box(96f, 0f, 1280f, 720f))
        for (area in areas) {
            val l = DashboardLayout.compute(area)
            assertTrue("$area status", area.contains(l.status))
            assertTrue("$area boost", area.contains(l.boost.square()))
            assertTrue("$area rpm", area.contains(l.rpm.square()))
            assertTrue("$area fuel", area.contains(l.fuel.square()))
            assertTrue("$area gear above dials", l.gear.bottom <= l.rpm.cy - l.rpm.radius)
            assertEquals(4, l.bars.size)
            l.bars.forEachIndexed { i, b -> assertTrue("$area bar $i", area.contains(b)) }
            assertTrue("$area gear", area.contains(l.gear))
            assertTrue("$area gear right of status text", l.gear.left >= l.status.left + l.status.width * 0.6f)
        }
    }

    @Test fun dialsDoNotOverlap() {
        val l = DashboardLayout.compute(Box(0f, 0f, 800f, 480f))
        assertTrue(hypot(l.boost.cx - l.rpm.cx, l.boost.cy - l.rpm.cy) >= l.boost.radius + l.rpm.radius)
        assertTrue(hypot(l.fuel.cx - l.rpm.cx, l.fuel.cy - l.rpm.cy) >= l.fuel.radius + l.rpm.radius)
    }

    @Test fun dialsAreLarge() {
        val l = DashboardLayout.compute(Box(0f, 0f, 800f, 480f))
        assertTrue("radius ${l.boost.radius}", l.boost.radius >= 0.23f * 480f)
    }
}
