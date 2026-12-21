package dev.lc120.diag.elm

import dev.lc120.diag.log.SessionLog
import dev.lc120.diag.transport.Transport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

class ElmTimeoutException(command: String) : IOException("No reply to $command")

/**
 * Sends one command at a time and waits for the ELM327 `>` prompt.
 * Every command and reply goes to the session log.
 */
class ElmConnection(
    private val transport: Transport,
    private val log: SessionLog,
) {
    private val mutex = Mutex()
    private val replies = Channel<String>(Channel.UNLIMITED)
    private var reader: Job? = null

    /** Called with the cause when the link drops. */
    var onClosed: ((Throwable?) -> Unit)? = null

    fun start(scope: CoroutineScope) {
        reader = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(512)
            val text = StringBuilder()
            var cause: Throwable? = null
            try {
                while (isActive) {
                    val n = transport.read(buf)
                    if (n < 0) break
                    for (i in 0 until n) {
                        val c = (buf[i].toInt() and 0xFF).toChar()
                        when (c) {
                            '>' -> {
                                replies.trySend(text.toString())
                                text.clear()
                            }
                            '\u0000' -> Unit
                            else -> text.append(c)
                        }
                    }
                }
            } catch (e: IOException) {
                cause = e
            }
            replies.close(cause)
            onClosed?.invoke(cause)
        }
    }

    /** Sends [command] and returns the raw reply text (without the prompt). */
    suspend fun sendRaw(command: String, timeoutMs: Long = 2_000): String = mutex.withLock {
        // Drop a late reply to an earlier command that timed out.
        while (replies.tryReceive().isSuccess) Unit
        log.tx(command)
        withContext(Dispatchers.IO) { transport.write("$command\r".toByteArray()) }
        val reply = withTimeoutOrNull(timeoutMs) { replies.receive() }
        if (reply == null) {
            log.info("timeout after $timeoutMs ms: $command")
            throw ElmTimeoutException(command)
        }
        log.rx(reply)
        reply
    }

    suspend fun send(command: String, timeoutMs: Long = 2_000): ElmResult =
        ElmParser.parse(sendRaw(command, timeoutMs), command)

    fun close() {
        reader?.cancel()
        transport.close()
    }
}
