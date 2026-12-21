package dev.lc120.diag

import dev.lc120.diag.record.EndReason
import dev.lc120.diag.record.RecState
import dev.lc120.diag.session.LinkService
import dev.lc120.diag.session.LinkState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The foreground service runs while the link is up or a drive is being recorded. */
class ServiceRuleTest {
    private val f = File("drive.csv")

    @Test fun shouldRun() {
        assertTrue(LinkService.shouldRun(LinkState.Ready("x"), RecState.Idle))
        assertTrue(LinkService.shouldRun(LinkState.Busy("x"), RecState.Idle))
        assertTrue(LinkService.shouldRun(LinkState.Failed("lost"), RecState.Recording(0, f)))
        assertFalse(LinkService.shouldRun(LinkState.Failed("lost"), RecState.Idle))
        assertFalse(LinkService.shouldRun(LinkState.Disconnected, RecState.Ended(EndReason.USER, f)))
    }
}
