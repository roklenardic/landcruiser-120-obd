package dev.lc120.diag

import dev.lc120.diag.session.LastDeviceStore
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.Session
import dev.lc120.diag.toyota.Pids
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/** Session support for recording: extra PIDs, polling on every connect, reconnect while recording. */
class SessionKeepAliveTest {

    private class Store(override var address: String? = null) : LastDeviceStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val session = Session(
        scope, Files.createTempDirectory("logs").toFile(), Store(), pollTimeoutMs = 100, reconnectDelayMs = 200,
    )

    @After fun tearDown() = scope.cancel()

    private fun ready() = session.link.value is LinkState.Ready

    @Test fun phoneConnectStartsDash() {
        session.connect(FakeTarget())
        await("dash") { session.poll.value == PollMode.DASH }
    }

    @Test fun extraPidsArePolled() {
        session.connect(FakeTarget())
        await("ready") { ready() }
        session.extraPids = setOf(Pids.SPEED)
        await("speed read") { session.readings.value[Pids.SPEED.id]?.raw?.contains("2A") == true }
        assertEquals(PollMode.DASH, session.poll.value)
    }

    @Test fun keepAliveReconnectsAfterLoss() {
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        session.keepAlive = true
        t.transport.close()
        await("lost") { session.link.value is LinkState.Failed }
        await("ready again") { ready() && t.opens == 2 }
    }

    @Test fun reconnectRestoresPollMode() {
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        session.startPolling(PollMode.DETAILS)
        session.keepAlive = true
        t.transport.close()
        await("ready again") { t.opens == 2 && ready() }
        await("details") { session.poll.value == PollMode.DETAILS }
    }

    @Test fun retriesAfterFailedReconnect() {
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        session.keepAlive = true
        t.failNext = 2
        t.transport.close()
        await("ready after retries", timeoutMs = 5_000) { t.opens == 4 && ready() }
    }

    @Test fun disconnectStopsRetries() {
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        session.keepAlive = true
        t.transport.close()
        await("lost") { session.link.value is LinkState.Failed }
        session.disconnect()
        Thread.sleep(600)
        assertEquals(1, t.opens)
        assertEquals(LinkState.Disconnected, session.link.value)
    }

    @Test fun withoutKeepAliveLossStaysFailed() {
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        t.transport.close()
        await("lost") { session.link.value is LinkState.Failed }
        Thread.sleep(600)
        assertEquals(1, t.opens)
        assertTrue(session.link.value is LinkState.Failed)
    }

    @Test fun userDisconnectCallbackFires() {
        val calls = AtomicInteger()
        session.onUserDisconnect = { calls.incrementAndGet() }
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        t.transport.close()
        await("lost") { session.link.value is LinkState.Failed }
        assertEquals(0, calls.get())
        session.disconnect()
        assertEquals(1, calls.get())
    }

    @Test fun startPollingDuringRetryIsResumed() {
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        session.startPolling(PollMode.DETAILS)
        session.keepAlive = true
        t.failNext = 1
        t.transport.close()
        await("lost") { session.link.value is LinkState.Failed }
        session.startPolling(PollMode.DASH) // back on the dashboard while reconnecting
        await("ready again") { t.opens == 3 && ready() }
        await("dash") { session.poll.value == PollMode.DASH }
    }

    @Test fun manualConnectAfterLossStartsDash() {
        val t = FakeTarget()
        session.connect(t)
        await("ready") { ready() }
        session.startPolling(PollMode.LIVE)
        t.transport.close()
        await("lost") { session.link.value is LinkState.Failed }
        session.connect(t)
        await("ready again") { t.opens == 2 && ready() }
        await("dash") { session.poll.value == PollMode.DASH }
    }

    @Test fun autoConnectRetriesUntilReady() {
        val t = FakeTarget().apply { failNext = 2 }
        session.autoConnect(attempts = 3, gapMs = 50) { session.connect(t); true }
        await("ready after retries") { ready() }
        assertEquals(3, t.opens)
    }

    @Test fun autoConnectGivesUpAfterAttempts() {
        val t = FakeTarget().apply { failNext = 10 }
        session.autoConnect(attempts = 2, gapMs = 50) { session.connect(t); true }
        Thread.sleep(800)
        assertEquals(2, t.opens)
        assertTrue(session.link.value is LinkState.Failed)
    }

    @Test fun disconnectStopsAutoConnect() {
        val t = FakeTarget().apply { failNext = 10 }
        session.autoConnect(attempts = 5, gapMs = 300) { session.connect(t); true }
        await("first attempt failed") { session.link.value is LinkState.Failed }
        session.disconnect()
        Thread.sleep(700)
        assertEquals(1, t.opens)
    }
}
