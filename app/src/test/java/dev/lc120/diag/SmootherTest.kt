package dev.lc120.diag

import dev.lc120.diag.dashboard.Smoother
import org.junit.Assert.assertEquals
import org.junit.Test

class SmootherTest {
    private val s = Smoother()

    @Test fun oneTimeConstant() = assertEquals(63.2, s.step(0.0, 100.0, 150.0), 0.1)
    @Test fun zeroDtKeepsCurrent() = assertEquals(40.0, s.step(40.0, 100.0, 0.0), 0.0)
    @Test fun longDtReachesTarget() = assertEquals(100.0, s.step(0.0, 100.0, 5_000.0), 0.01)
}
