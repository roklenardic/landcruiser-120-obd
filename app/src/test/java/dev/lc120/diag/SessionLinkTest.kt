package dev.lc120.diag

import dev.lc120.diag.session.LastDeviceStore
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.Origin
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.Session
import dev.lc120.diag.toyota.Pids
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch

/** Session against a simulated dongle (fixes from the final review: I1, I2, I4, M2). */
class SessionLinkTest {

    private class Store(override var address: String? = null) : LastDeviceStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = Store()
    private val session = Session(scope, Files.createTempDirectory("logs").toFile(), store, pollTimeoutMs = 100)

    @After fun tearDown() = scope.cancel()

    private fun ready() = session.link.value is LinkState.Ready

    @Test fun connectReachesReady() {
        session.connect(FakeTarget())
        await("ready") { ready() }
        assertEquals("00:11:22:33:44:55", store.address)
    }

    @Test fun doubleConnectOpensOnce() {
        val t = FakeTarget(gate = CountDownLatch(1))
        session.connect(t)
        session.connect(t)
        await("open called") { t.opens >= 1 }
        Thread.sleep(100)
        assertEquals(1, t.opens)
    }

    @Test fun disconnectDuringConnectClosesLateSocket() {
        val gate = CountDownLatch(1)
        val t = FakeTarget(gate = gate)
        session.connect(t, Origin.CAR)
        await("open called") { t.opens == 1 }
        session.disconnect()
        assertTrue(t.aborted)
        gate.countDown() // the blocking connect succeeds anyway
        await("late socket closed") { t.transport.closed }
        Thread.sleep(100)
        assertEquals(LinkState.Disconnected, session.link.value)
    }

    @Test fun failedOpenAfterDisconnectStaysDisconnected() {
        val gate = CountDownLatch(1)
        val t = FakeTarget(gate = gate, failAfterGate = true)
        session.connect(t)
        await("open called") { t.opens == 1 }
        session.disconnect()
        gate.countDown()
        Thread.sleep(200)
        assertEquals(LinkState.Disconnected, session.link.value)
    }

    @Test fun connectLastWhileReadyKeepsLink() {
        session.connect(FakeTarget())
        await("ready") { ready() }
        assertFalse(session.connectLast(null))
        assertTrue(ready())
    }

    @Test fun carConnectStartsDashPolling() {
        session.connect(FakeTarget(), Origin.CAR)
        await("dash polling") { session.poll.value == PollMode.DASH }
        await("rpm read") { session.readings.value[Pids.RPM.id]?.value == 1200.0 }
    }

    @Test fun silentDongleMeansLinkLost() {
        val t = FakeTarget()
        session.connect(t, Origin.CAR)
        await("dash polling") { session.poll.value == PollMode.DASH }
        t.transport.silent = true
        await("link lost", timeoutMs = 3_000) { session.link.value is LinkState.Failed }
        assertEquals(PollMode.OFF, session.poll.value)
    }

    @Test fun readingsClearedOnDisconnect() {
        session.connect(FakeTarget(), Origin.CAR)
        await("rpm read") { session.readings.value.isNotEmpty() }
        session.disconnect()
        assertTrue(session.readings.value.isEmpty())
    }

    @Test fun startPollingAfterLinkLostDoesNothing() {
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        t.transport.close()
        await("link lost") { session.link.value is LinkState.Failed }
        session.startPolling(PollMode.DASH)
        assertEquals(PollMode.OFF, session.poll.value)
    }
}
