package dev.lc120.diag

import dev.lc120.diag.session.LastDeviceStore
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.nio.file.Files

class SessionConnectTest {

    private class FakeStore(override var address: String?) : LastDeviceStore

    private fun session(address: String?) = Session(
        CoroutineScope(Dispatchers.Unconfined),
        Files.createTempDirectory("logs").toFile(),
        FakeStore(address),
    )

    @Test fun connectLastWithoutStoredDevice() {
        val s = session(null)
        assertFalse(s.connectLast(null))
        assertEquals(LinkState.Failed("Connect once from the phone first"), s.link.value)
    }

    @Test fun connectLastWithoutAdapter() {
        val s = session("00:11:22:33:44:55")
        assertFalse(s.connectLast(null))
        assertEquals(LinkState.Failed("Connect once from the phone first"), s.link.value)
    }
}
