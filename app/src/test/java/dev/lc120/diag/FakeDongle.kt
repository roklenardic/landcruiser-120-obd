package dev.lc120.diag

import dev.lc120.diag.session.LinkTarget
import dev.lc120.diag.transport.Transport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Simulated Vgate on the truck: answers like the 12 December capture. */
class FakeTransport : Transport {
    override val name = "Fake Vgate"
    private val incoming = LinkedBlockingQueue<ByteArray>()

    /** True = the dongle went silent (unplugged, link not yet torn down). */
    @Volatile var silent = false
    @Volatile var closed = false
        private set

    override fun read(buffer: ByteArray): Int {
        val b = incoming.take()
        if (b.isEmpty()) return -1
        b.copyInto(buffer)
        return b.size
    }

    override fun write(bytes: ByteArray) {
        if (closed) throw IOException("closed")
        if (silent) return
        val cmd = String(bytes).trim()
        val reply = when {
            cmd == "ATZ" -> "ELM327 v2.3"
            cmd.startsWith("AT") -> "OK"
            cmd == "2100" -> "7E8 06 61 00 98 3B 00 13"
            cmd == "210C" -> "7E8 04 61 0C 12 C0"
            cmd == "210B" -> "7E8 03 61 0B 60"
            cmd == "2133" -> "7E8 03 61 33 62"
            cmd == "2105" -> "7E8 03 61 05 48"
            cmd == "2142" -> "7E8 04 61 42 36 C7"
            cmd == "210D" -> "7E8 03 61 0D 2A"
            else -> "NO DATA"
        }
        incoming.put("$reply\r\r>".toByteArray())
    }

    override fun close() {
        closed = true
        incoming.put(ByteArray(0))
    }
}

/**
 * A connect target: each open() makes a fresh simulated dongle link (so reconnects work), can be held
 * back by [gate] to simulate a slow RFCOMM connect, and fails the next [failNext] opens.
 */
class FakeTarget(
    private val gate: CountDownLatch? = null,
    private val failAfterGate: Boolean = false,
) : LinkTarget {
    override val address = "00:11:22:33:44:55"
    @Volatile var opens = 0
    @Volatile var aborted = false
    @Volatile var failNext = 0
    val transports = java.util.concurrent.CopyOnWriteArrayList<FakeTransport>()
    val transport: FakeTransport get() = transports.last()

    override suspend fun open(): Transport = withContext(Dispatchers.IO) {
        opens++
        val t = FakeTransport()
        transports.add(t)
        gate?.await(5, TimeUnit.SECONDS)
        if (failAfterGate) throw IOException("socket closed")
        if (failNext > 0) {
            failNext--
            throw IOException("connect failed")
        }
        t
    }

    override fun abort() {
        aborted = true
    }
}

fun await(what: String, timeoutMs: Long = 5_000, cond: () -> Boolean) {
    val end = System.currentTimeMillis() + timeoutMs
    while (!cond()) {
        if (System.currentTimeMillis() > end) throw AssertionError("timed out waiting for: $what")
        Thread.sleep(10)
    }
}
