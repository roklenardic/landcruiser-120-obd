package dev.lc120.diag

import dev.lc120.diag.record.CsvFormat
import dev.lc120.diag.record.DriveMeta
import dev.lc120.diag.record.DriveStore
import dev.lc120.diag.record.EndReason
import dev.lc120.diag.record.RecState
import dev.lc120.diag.record.RecordSettings
import dev.lc120.diag.record.Recorder
import dev.lc120.diag.record.Recording
import dev.lc120.diag.session.LastDeviceStore
import dev.lc120.diag.session.LinkState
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
import java.io.File
import java.nio.file.Files
import java.time.ZoneId

/** Recording a drive against the simulated dongle. */
class RecorderTest {

    private class Store(override var address: String? = null) : LastDeviceStore
    private class Settings(override var selected: Set<Int> = emptySet(), override var autoRecord: Boolean = false) : RecordSettings

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dir = Files.createTempDirectory("rec").toFile()
    private val session = Session(scope, File(dir, "logs"), Store(), pollTimeoutMs = 100, reconnectDelayMs = 200)
    private val settings = Settings()
    private val store = DriveStore(File(dir, "recordings"), ZoneId.systemDefault())
    private val recorder = Recorder(scope, session, store, settings, rowEveryMs = 50, giveUpMs = 800)

    @After fun tearDown() = scope.cancel()

    private fun ready() = session.link.value is LinkState.Ready
    private fun connected(t: FakeTarget = FakeTarget()): FakeTarget {
        session.connect(t)
        await("ready") { ready() }
        return t
    }
    private fun recording() = recorder.state.value as RecState.Recording
    private fun ended() = recorder.state.value as? RecState.Ended
    private fun lines(f: File) = f.readLines()
    private fun column(f: File, name: String): List<String> {
        val all = lines(f)
        val i = all[0].split(",").indexOf(name)
        return all.drop(1).map { it.split(",")[i] }
    }

    @Test fun startNeedsReadyLink() {
        assertFalse(recorder.start())
        assertEquals(RecState.Idle, recorder.state.value)
    }

    @Test fun recordsRowsWithHeader() {
        connected()
        assertTrue(recorder.start())
        val file = recording().file
        Thread.sleep(400)
        recorder.stop()
        val l = lines(file)
        assertEquals(CsvFormat.header(Recording.columns(emptySet())), l[0])
        assertTrue("rows: ${l.size}", l.size >= 5)
        assertEquals(EndReason.USER, DriveMeta.read(store.metaFile(file))!!.reason)
        assertEquals(EndReason.USER, ended()!!.reason)
    }

    @Test fun selectedExtraIsPolledAndWritten() {
        settings.selected = setOf(Pids.LOAD.id)
        connected()
        recorder.start()
        val file = recording().file
        await("speed polled") { session.readings.value[Pids.SPEED.id]?.value == 42.0 }
        Thread.sleep(150)
        recorder.stop() // rows reach the disk on flush (every 5 s) or at stop
        assertTrue(column(file, "Vehicle speed [km/h]").contains("42"))
    }

    @Test fun selectionChangeDoesNotAlterRunningFile() {
        connected()
        recorder.start()
        val file = recording().file
        Thread.sleep(150)
        settings.selected = setOf(Pids.SPEED.id)
        Thread.sleep(200)
        recorder.stop()
        val l = lines(file)
        val n = l[0].split(",").size
        assertTrue(l.all { it.split(",").size == n })
        assertFalse(l[0].contains("Calculated load"))
    }

    @Test fun markNumbersPerRecording() {
        connected()
        recorder.start()
        val file = recording().file
        recorder.mark()
        Thread.sleep(150)
        recorder.mark()
        Thread.sleep(150)
        recorder.stop()
        val marks = column(file, "mark").filter { it.isNotEmpty() }
        assertEquals(listOf("\"mark 1\"", "\"mark 2\""), marks)
    }

    @Test fun dropoutKeepsRecordingAndReconnects() {
        val t = connected()
        recorder.start()
        val file = recording().file
        await("rpm polled") { session.readings.value[Pids.RPM.id]?.value == 1200.0 }
        Thread.sleep(150)
        t.transport.close()
        await("lost") { session.link.value is LinkState.Failed }
        Thread.sleep(100)
        assertTrue(recorder.state.value is RecState.Recording)
        await("reconnected") { t.opens == 2 && ready() }
        recorder.stop()
        val rpm = column(file, "Engine speed [rpm]")
        assertTrue(rpm.contains("1200"))
        assertTrue("blank cells during the dropout", rpm.any { it.isEmpty() })
    }

    @Test fun userDisconnectEndsRecording() {
        connected()
        recorder.start()
        session.disconnect()
        assertEquals(EndReason.DISCONNECT, ended()!!.reason)
        assertFalse(session.keepAlive)
    }

    @Test fun noDongleGivesUp() {
        val t = connected()
        recorder.start()
        t.failNext = 1000
        t.transport.close()
        await("gave up", timeoutMs = 3_000) { ended()?.reason == EndReason.NO_DONGLE }
        assertFalse(session.keepAlive)
    }

    @Test fun carSessionEndStopsWithCar() {
        recorder.onCarSessionStarted()
        connected()
        recorder.start()
        recorder.onCarSessionEnded()
        assertEquals(EndReason.CAR, ended()!!.reason)
    }

    @Test fun phoneRecordingSurvivesNoCarSession() {
        connected()
        recorder.start()
        recorder.onCarSessionEnded()
        assertTrue(recorder.state.value is RecState.Recording)
        recorder.stop()
    }

    @Test fun autoRecordOncePerCarSession() {
        settings.autoRecord = true
        recorder.onCarSessionStarted()
        connected()
        await("auto started") { recorder.state.value is RecState.Recording }
        recorder.stop()
        session.disconnect()
        connected()
        Thread.sleep(200)
        assertEquals(EndReason.USER, ended()!!.reason)
    }

    @Test fun autoRecordOffByDefault() {
        recorder.onCarSessionStarted()
        connected()
        Thread.sleep(200)
        assertEquals(RecState.Idle, recorder.state.value)
    }

    @Test fun stopClearsExtrasAndKeepAlive() {
        settings.selected = setOf(Pids.SPEED.id)
        connected()
        recorder.start()
        assertTrue(session.keepAlive)
        assertTrue(Pids.SPEED in session.extraPids)
        recorder.stop()
        assertFalse(session.keepAlive)
        assertTrue(session.extraPids.isEmpty())
        assertEquals(1, recorder.drives.value.size)
    }

    @Test fun startTurnsPollingOnWhenOff() {
        connected()
        session.stopPolling()
        recorder.start()
        assertEquals(dev.lc120.diag.session.PollMode.DASH, session.poll.value)
        recorder.stop()
    }

    @Test fun disconnectDuringRetryEndsWithDisconnect() {
        val t = connected()
        recorder.start()
        t.failNext = 1000
        t.transport.close()
        await("lost") { session.link.value is LinkState.Failed }
        session.disconnect()
        assertEquals(EndReason.DISCONNECT, ended()!!.reason)
        val opens = t.opens
        Thread.sleep(500)
        assertEquals(opens, t.opens)
    }
}
