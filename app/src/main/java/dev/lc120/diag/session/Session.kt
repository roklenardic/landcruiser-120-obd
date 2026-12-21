package dev.lc120.diag.session

import dev.lc120.diag.dtc.Dtc
import dev.lc120.diag.dtc.DtcSource

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import dev.lc120.diag.elm.ElmConnection
import dev.lc120.diag.elm.ElmResult
import dev.lc120.diag.log.SessionLog
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.decodeOrNull
import dev.lc120.diag.toyota.Pids
import dev.lc120.diag.toyota.mode21Data
import dev.lc120.diag.elm.ElmTimeoutException
import dev.lc120.diag.transport.SppTarget
import dev.lc120.diag.transport.Transport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

sealed interface LinkState {
    data object Disconnected : LinkState
    data class Busy(val step: String) : LinkState
    data class Ready(val device: String) : LinkState
    data class Failed(val reason: String) : LinkState
}

/** Where a connection was started; a car-started link ends with the Android Auto session. */
enum class Origin { PHONE, CAR }

/** One answer. [bytes] is true only when [raw] holds the data bytes of a matching reply (not error text). */
class Reading(val pid: Pid, val value: Double?, val raw: String, val timeMs: Long, val bytes: Boolean = false)

class TermLine(val outgoing: Boolean, val text: String)

/**
 * The connection to the truck: setup, polling and the terminal.
 * Lives in the Application so it survives screen rotation.
 */
class Session(
    private val scope: CoroutineScope,
    private val logDir: File,
    private val lastDevice: LastDeviceStore,
    private val pollTimeoutMs: Long = 2_000,
    private val reconnectDelayMs: Long = 5_000,
) {

    private val _link = MutableStateFlow<LinkState>(LinkState.Disconnected)
    val link: StateFlow<LinkState> = _link

    private val _readings = MutableStateFlow<Map<Int, Reading>>(emptyMap())
    val readings: StateFlow<Map<Int, Reading>> = _readings

    private val _terminal = MutableStateFlow<List<TermLine>>(emptyList())
    val terminal: StateFlow<List<TermLine>> = _terminal

    private val _poll = MutableStateFlow(PollMode.OFF)
    val poll: StateFlow<PollMode> = _poll

    private val _logFile = MutableStateFlow<File?>(null)
    val logFile: StateFlow<File?> = _logFile

    private val _origin = MutableStateFlow<Origin?>(null)
    val origin: StateFlow<Origin?> = _origin

    // All link state below is guarded by [lock]; it is touched from Main (UI, car), Default (connect,
    // polling) and IO (the reader noticing a dropped link).
    private val lock = Any()
    private var elm: ElmConnection? = null
    private var log: SessionLog? = null
    private var pollJob: Job? = null
    private var connectJob: Job? = null
    private var target: LinkTarget? = null

    /** Bumped by every connect and disconnect; a connect attempt only writes state for its own generation. */
    private var generation = 0

    private var retryJob: Job? = null

    /** Poll mode to restore after a keepAlive reconnect (the mode active when the link was lost). */
    private var resumeMode: PollMode? = null

    /** Values polled in addition to whatever the active mode asks for (the recording's columns). */
    var extraPids: Set<Pid> = emptySet()
        set(value) = synchronized(lock) {
            if (field == value) return
            field = value
            val mode = _poll.value
            if (mode != PollMode.OFF) startPollingLocked(mode)
        }

    /** Values polled often in their own slot while recording (clutch candidates), see [PollPlan.watch]. */
    var watchPids: Set<Pid> = emptySet()
        set(value) = synchronized(lock) {
            if (field == value) return
            field = value
            val mode = _poll.value
            if (mode != PollMode.OFF) startPollingLocked(mode)
        }

    /** While true (a recording runs), a lost or failed link is retried every [reconnectDelayMs]. */
    var keepAlive: Boolean = false
        set(value) = synchronized(lock) {
            field = value
            if (!value) {
                retryJob?.cancel()
                retryJob = null
                resumeMode = null
            }
        }

    private var autoJob: Job? = null

    /** True once a dongle has connected successfully: the car screen can connect to it without a tap. */
    val hasLastDevice: Boolean get() = lastDevice.address != null

    /**
     * Car screen opened: connects without a tap, trying up to [attempts] times [gapMs] apart (the adapter may
     * still be waking up with the ignition). [connectOnce] starts one attempt and returns false when it cannot
     * (e.g. no remembered dongle). Stops at the first success, or when the user disconnects.
     */
    fun autoConnect(attempts: Int = 3, gapMs: Long = 5_000, connectOnce: () -> Boolean) = synchronized(lock) {
        autoJob?.cancel()
        autoJob = scope.launch {
            repeat(attempts) { i ->
                val now = _link.value
                if (now is LinkState.Busy || now is LinkState.Ready) return@launch
                if (i > 0) log?.info("auto-connect: attempt ${i + 1} of $attempts")
                if (!connectOnce()) return@launch
                val end = link.first { it is LinkState.Ready || it is LinkState.Failed || it is LinkState.Disconnected }
                if (end !is LinkState.Failed) return@launch
                delay(gapMs)
            }
        }
    }

    /** Called when the user (phone, car or notification) asks to disconnect, before the link closes. */
    @Volatile var onUserDisconnect: (() -> Unit)? = null

    fun connect(adapter: BluetoothAdapter, device: BluetoothDevice, origin: Origin = Origin.PHONE) =
        connect(SppTarget(device), origin)

    fun connect(target: LinkTarget, origin: Origin = Origin.PHONE) {
        synchronized(lock) {
            if (_link.value is LinkState.Busy || _link.value is LinkState.Ready) return
            val gen = ++generation
            this.target = target
            _origin.value = origin
            _link.value = LinkState.Busy("Connecting over Bluetooth…")
            connectJob = scope.launch { runConnect(target, origin, gen) }
        }
    }

    private suspend fun runConnect(target: LinkTarget, origin: Origin, gen: Int) {
        val newLog = SessionLog(logDir)
        synchronized(lock) {
            if (gen != generation) {
                newLog.close()
                return
            }
            log = newLog
            _logFile.value = newLog.file
        }
        var transport: Transport? = null
        try {
            // Not cancellable: a blocking RFCOMM connect ignores cancellation, so wait for it and close
            // the socket ourselves if the attempt was abandoned meanwhile (Disconnect calls target.abort()).
            transport = withContext(NonCancellable) { target.open() }
            currentCoroutineContext().ensureActive()
            newLog.info("connected to ${transport.name}")
            val conn = ElmConnection(transport, newLog)
            conn.onClosed = { cause -> onLinkLost(conn, cause?.message ?: "closed") }
            synchronized(lock) {
                if (gen != generation) throw CancellationException("superseded")
                elm = conn
            }
            conn.start(scope)

            for ((cmd, timeout) in INIT) {
                setBusy(gen, "Init: $cmd")
                val r = conn.send(cmd, timeout)
                if (r is ElmResult.Error) throw IllegalStateException("$cmd → ${r.message}")
            }
            setBusy(gen, "Asking the engine ECU…")
            val probe = conn.send("2100", 5_000)
            if (probe !is ElmResult.Data || probe.messages.none { it.header == "7E8" }) {
                throw IllegalStateException("No answer from engine ECU (7E8): ${probe.raw.trim()}")
            }
            synchronized(lock) {
                if (gen != generation) throw CancellationException("superseded")
                newLog.info("engine ECU answered, ready (started from $origin)")
                lastDevice.address = target.address
                _link.value = LinkState.Ready(transport.name)
                val mode = resumeMode ?: PollMode.DASH
                resumeMode = null
                startPollingLocked(mode)
            }
        } catch (e: CancellationException) {
            transport?.close()
            throw e
        } catch (e: Exception) {
            synchronized(lock) {
                if (gen != generation) {
                    transport?.close()
                    return
                }
                newLog.info("setup failed: $e")
                closeLinkLocked()
                transport?.close()
                _link.value = LinkState.Failed(e.message ?: e.toString())
                scheduleRetryLocked()
            }
        }
    }

    private fun setBusy(gen: Int, step: String) = synchronized(lock) {
        if (gen != generation) throw CancellationException("superseded")
        _link.value = LinkState.Busy(step)
    }

    /**
     * Connects to the dongle last used successfully, for the car screen's Connect button.
     * Does nothing while already connecting or connected. Returns false (and sets Failed) when there is
     * no remembered dongle, it is no longer paired, or Bluetooth access is missing.
     */
    @SuppressLint("MissingPermission")
    fun connectLast(adapter: BluetoothAdapter?): Boolean {
        val state = _link.value
        if (state is LinkState.Busy || state is LinkState.Ready) return false
        val address = lastDevice.address
        val device = try {
            adapter?.bondedDevices?.firstOrNull { it.address == address }
        } catch (_: SecurityException) {
            null
        }
        if (address == null || adapter == null || device == null) {
            synchronized(lock) {
                if (_link.value !is LinkState.Busy && _link.value !is LinkState.Ready) {
                    _link.value = LinkState.Failed(NEED_PHONE)
                }
            }
            return false
        }
        connect(SppTarget(device), Origin.CAR)
        return true
    }

    fun disconnect() {
        onUserDisconnect?.invoke()
        synchronized(lock) { disconnectLocked() }
    }

    private fun disconnectLocked() {
        generation++
        autoJob?.cancel()
        autoJob = null
        keepAlive = false
        resumeMode = null
        log?.info("disconnect requested")
        connectJob?.cancel()
        connectJob = null
        target?.abort()
        target = null
        closeLinkLocked()
        _origin.value = null
        _link.value = LinkState.Disconnected
    }

    /** The Android Auto session ended (ignition off, cable out): end a link the car started. */
    fun onCarSessionEnded() {
        if (_origin.value == Origin.CAR) disconnect()
    }

    fun startPolling(mode: PollMode) = synchronized(lock) {
        // No link while reconnecting for a recording: remember the screen's wish for when it is back.
        if (elm == null && keepAlive && mode != PollMode.OFF) resumeMode = mode
        startPollingLocked(mode)
    }

    private fun startPollingLocked(mode: PollMode) {
        stopPollingLocked()
        val conn = elm ?: return
        val plan = PollPlans.forMode(mode)?.withExtra(extraPids, watchPids) ?: return
        _poll.value = mode
        log?.info("polling $mode")
        pollJob = scope.launch {
            var n = 0
            var timeouts = 0
            while (isActive) {
                for (pid in plan.cycle(n++)) {
                    if (!isActive) break
                    try {
                        val r = conn.send(pid.request, pollTimeoutMs)
                        timeouts = 0
                        record(pid, r)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ElmTimeoutException) {
                        // A dongle that loses power stays "connected" until Bluetooth gives up (~20 s).
                        if (++timeouts >= MAX_TIMEOUTS) {
                            onLinkLost(conn, "No reply from dongle")
                            return@launch
                        }
                    } catch (e: Exception) {
                        _readings.update { it + (pid.id to Reading(pid, null, e.message ?: "error", now())) }
                    }
                }
            }
        }
    }

    fun stopPolling() = synchronized(lock) { stopPollingLocked() }

    private fun stopPollingLocked() {
        pollJob?.cancel()
        pollJob = null
        if (_poll.value != PollMode.OFF) log?.info("polling stopped")
        _poll.value = PollMode.OFF
    }

    /** Writes a note into the log, e.g. "A/C on", to line up with value changes later. */
    fun mark(text: String) {
        synchronized(lock) { log }?.mark(text)
        addTerm(TermLine(false, "— mark: $text"))
    }

    fun sendTerminal(input: String) {
        val cmd = input.trim().uppercase()
        if (cmd.isEmpty()) return
        addTerm(TermLine(true, cmd))
        blockedReason(cmd)?.let {
            addTerm(TermLine(false, "Not sent: $it"))
            return
        }
        val conn = synchronized(lock) { elm } ?: run {
            addTerm(TermLine(false, "Not connected"))
            return
        }
        scope.launch {
            val text = try {
                conn.sendRaw(cmd, if (cmd == "ATZ") 3_000 else 5_000)
                    .split('\r', '\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            } catch (e: Exception) {
                "Error: ${e.message}"
            }
            addTerm(TermLine(false, text.ifEmpty { "(empty)" }))
        }
    }

    /**
     * Asks the ECU for its trouble codes with every [DtcSource] request, between poll requests (the
     * connection takes one command at a time). Read-only; null when not connected.
     */
    suspend fun readTroubleCodes(): Dtc.Report? {
        val conn = synchronized(lock) { elm } ?: return null
        val results = DtcSource.entries.associateWith { src ->
            check(blockedReason(src.request) == null)
            val r = runCatching { conn.send(src.request, 3_000) }.getOrNull()
            (r as? ElmResult.Data)?.messages?.firstNotNullOfOrNull { Dtc.parse(src.request, it.payload) }
        }
        log?.info("trouble codes: " + results.entries.joinToString { (k, v) -> "${k.request}=${v ?: "no answer"}" })
        val history = Pids.CLEAR_HISTORY.mapNotNull { pid ->
            val r = runCatching { conn.send(pid.request, 2_000) }.getOrNull() as? ElmResult.Data ?: return@mapNotNull null
            val data = r.messages.firstOrNull { it.header == "7E8" }?.let { mode21Data(it, pid) } ?: return@mapNotNull null
            pid.decodeOrNull(data)?.let { pid.id to it }
        }.toMap()
        log?.info("since codes cleared: $history")
        return Dtc.Report(results, now(), history)
    }

    fun clearTerminal() {
        _terminal.value = emptyList()
    }

    private fun record(pid: Pid, r: ElmResult) {
        val reading = when (r) {
            is ElmResult.Data -> {
                val msg = r.messages.firstOrNull { it.header == "7E8" }
                val data = msg?.let { mode21Data(it, pid) }
                if (data == null) {
                    Reading(pid, null, r.messages.joinToString("; "), now())
                } else {
                    Reading(pid, pid.decodeOrNull(data), data.joinToString(" ") { "%02X".format(it) }, now(), bytes = true)
                }
            }
            is ElmResult.Error -> Reading(pid, null, r.message, now())
            is ElmResult.Text -> Reading(pid, null, r.lines.joinToString(" "), now())
        }
        _readings.update { it + (pid.id to reading) }
    }

    private fun onLinkLost(conn: ElmConnection, reason: String) {
        synchronized(lock) {
            if (elm !== conn) return
            log?.info("link lost: $reason")
            if (keepAlive && _poll.value != PollMode.OFF) resumeMode = _poll.value
            closeLinkLocked()
            _link.value = LinkState.Failed("Bluetooth link lost: $reason")
            scheduleRetryLocked()
        }
    }

    /** With [keepAlive], tries the same dongle again (same origin) after [reconnectDelayMs]. */
    private fun scheduleRetryLocked() {
        if (!keepAlive) return
        val t = target ?: return
        val o = _origin.value ?: Origin.PHONE
        val gen = generation
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(reconnectDelayMs)
            synchronized(lock) {
                if (gen != generation || !keepAlive) return@launch
                log?.info("reconnecting")
            }
            connect(t, o)
        }
    }

    /** Ends polling and the link, closes the log and forgets all values (gauges show "—"). */
    private fun closeLinkLocked() {
        stopPollingLocked()
        val conn = elm
        elm = null
        conn?.close()
        log?.close()
        log = null
        _readings.value = emptyMap()
    }

    private fun addTerm(line: TermLine) {
        _terminal.update { (it + line).takeLast(500) }
    }

    private fun now() = System.currentTimeMillis()

    companion object {
        const val NEED_PHONE = "Connect once from the phone first"

        /** Consecutive poll timeouts that count as a lost link. */
        const val MAX_TIMEOUTS = 3

        /** Verified on the truck: the sequence ELMScan uses once K-line fails. */
        val INIT = listOf(
            "ATZ" to 3_000L,
            "ATE0" to 2_000L,
            "ATAL" to 2_000L,
            "ATSP6" to 2_000L,
            "ATD0" to 2_000L,
            "ATSH7E0" to 2_000L,
            "ATCRA7E8" to 2_000L,
            "ATH1" to 2_000L,
        )

        /**
         * The app only reads. These diagnostic services can change things in the ECU:
         * clear codes, control/reset, security access, writes, active tests, routines.
         */
        private val BLOCKED_SERVICES = mapOf(
            "04" to "clears trouble codes",
            "14" to "clears trouble codes",
            "10" to "changes diagnostic session",
            "11" to "resets the ECU",
            "27" to "security access",
            "2E" to "writes data",
            "2F" to "controls outputs",
            "30" to "Toyota active test (moves actuators)",
            "31" to "starts a routine",
            "3B" to "writes data",
            "3D" to "writes memory",
        )

        fun blockedReason(cmd: String): String? {
            val compact = cmd.replace(" ", "")
            if (compact.startsWith("AT") || compact.startsWith("ST")) return null
            return BLOCKED_SERVICES.entries.firstOrNull { compact.startsWith(it.key) }
                ?.let { "service ${it.key} ${it.value}; this app only reads" }
        }
    }
}
