package dev.lc120.diag.record

import dev.lc120.diag.dashboard.DashboardModel
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.PollPlan
import dev.lc120.diag.session.PollPlans
import dev.lc120.diag.session.Session
import dev.lc120.diag.toyota.Pid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.time.ZoneId

sealed interface RecState {
    data object Idle : RecState
    data class Recording(val startMs: Long, val file: File) : RecState
    data class Ended(val reason: EndReason, val file: File) : RecState
}

/**
 * Records the selected values over a whole drive: one CSV row every [rowEveryMs] from the latest
 * readings. While recording it keeps the link alive (Session reconnects) and makes Session poll the
 * recorded values whatever screen is showing. It ends on Stop, a user Disconnect, the end of a car
 * session it saw, [giveUpMs] without a dongle, or a write error — never silently.
 */
class Recorder(
    private val scope: CoroutineScope,
    private val session: Session,
    private val store: DriveStore,
    private val settings: RecordSettings,
    private val rowEveryMs: Long = 500,
    private val giveUpMs: Long = 600_000,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val _state = MutableStateFlow<RecState>(RecState.Idle)
    val state: StateFlow<RecState> = _state

    private val _drives = MutableStateFlow(store.list())
    val drives: StateFlow<List<Drive>> = _drives

    private val lock = Any()
    private var writer: BufferedWriter? = null
    private var columns: List<Pid> = emptyList()
    private var startMs = 0L
    private var rows = 0
    private var lastFlushMs = 0L
    private var lastReadyMs = 0L
    private var pendingMark: String? = null
    private var markCount = 0
    private var loop: Job? = null

    private var carActive = false
    private var sawCar = false
    private var autoUsed = false

    init {
        scope.launch {
            session.link.collect { if (it is LinkState.Ready) maybeAutoStart() }
        }
    }

    /** Starts a recording on a Ready link; false when not connected or already recording. */
    fun start(): Boolean = synchronized(lock) {
        if (_state.value is RecState.Recording || session.link.value !is LinkState.Ready) return false
        val now = clock()
        val file = store.newFile(now, zone)
        val cols = Recording.columns(settings.selected)
        val w = try {
            file.bufferedWriter().also {
                it.write(CsvFormat.header(cols))
                it.newLine()
                it.flush()
            }
        } catch (e: IOException) {
            _state.value = RecState.Ended(EndReason.STORAGE, file)
            return false
        }
        writer = w
        columns = cols
        startMs = now
        rows = 0
        lastFlushMs = now
        lastReadyMs = now
        pendingMark = null
        markCount = 0
        sawCar = carActive
        if (carActive) autoUsed = true
        session.extraPids = cols.toSet()
        session.watchPids = Recording.WATCH.toSet()
        session.keepAlive = true
        // Recording needs readings: if polling was stopped (Lab), start the dashboard plan.
        if (session.poll.value == PollMode.OFF) session.startPolling(PollMode.DASH)
        session.onUserDisconnect = { stop(EndReason.DISCONNECT) }
        _state.value = RecState.Recording(now, file)
        loop = scope.launch {
            while (isActive) {
                delay(rowEveryMs)
                tick()
            }
        }
        refresh()
        true
    }

    fun stop(reason: EndReason = EndReason.USER) = synchronized(lock) { stopLocked(reason) }

    /** A numbered mark in the recording (and the session log); without a recording just a log mark. */
    fun mark() {
        val text = synchronized(lock) {
            if (_state.value !is RecState.Recording) null
            else "mark ${++markCount}".also { pendingMark = pendingMark?.let { p -> "$p; $it" } ?: it }
        }
        session.mark(text ?: "mark")
    }

    fun onCarSessionStarted() {
        synchronized(lock) {
            carActive = true
            autoUsed = false
            if (_state.value is RecState.Recording) sawCar = true
        }
        if (session.link.value is LinkState.Ready) maybeAutoStart()
    }

    fun onCarSessionEnded() = synchronized(lock) {
        carActive = false
        autoUsed = false
        if (_state.value is RecState.Recording && sawCar) stopLocked(EndReason.CAR)
    }

    fun delete(drive: Drive) {
        store.delete(drive)
        refresh()
    }

    private fun maybeAutoStart() {
        synchronized(lock) {
            if (!settings.autoRecord || !carActive || autoUsed || _state.value is RecState.Recording) return
            autoUsed = true
            start()
        }
    }

    private fun tick(): Unit = synchronized(lock) {
        val w = writer ?: return
        val now = clock()
        if (session.link.value is LinkState.Ready) {
            lastReadyMs = now
        } else if (now - lastReadyMs >= giveUpMs) {
            stopLocked(EndReason.NO_DONGLE)
            return
        }
        try {
            val plan = PollPlans.forMode(session.poll.value)?.withExtra(columns, Recording.WATCH)
            w.write(CsvFormat.row(now, startMs, columns, session.readings.value, pendingMark, zone) { pid -> staleLimit(plan, pid) })
            w.newLine()
            rows++
            pendingMark = null
            if (now - lastFlushMs >= FLUSH_MS) {
                w.flush()
                lastFlushMs = now
            }
        } catch (e: IOException) {
            stopLocked(EndReason.STORAGE)
        }
    }

    private fun stopLocked(reason: EndReason) {
        val rec = _state.value as? RecState.Recording ?: return
        loop?.cancel()
        loop = null
        runCatching { writer?.close() }
        writer = null
        runCatching { DriveMeta(startMs, clock(), rows, reason).write(store.metaFile(rec.file)) }
        session.onUserDisconnect = null
        session.keepAlive = false
        session.extraPids = emptySet()
        session.watchPids = emptySet()
        if (carActive) autoUsed = true
        _state.value = RecState.Ended(reason, rec.file)
        refresh()
    }

    /**
     * A cell stays filled for twice the value's expected update period (at least the usual 3 s), so a
     * slowly polled value (barometric pressure, many ticked extras) is not blank most of the time.
     */
    private fun staleLimit(plan: PollPlan?, pid: Pid): Long {
        val period = plan?.periodSeconds(pid) ?: return DashboardModel.STALE_MS
        return maxOf(DashboardModel.STALE_MS, (2 * period * 1000).toLong())
    }

    private fun refresh() {
        _drives.value = store.list()
    }

    private companion object {
        const val FLUSH_MS = 5_000L
    }
}
