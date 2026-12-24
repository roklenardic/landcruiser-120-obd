package dev.lc120.diag.demo

import dev.lc120.diag.session.LinkTarget
import dev.lc120.diag.transport.Transport
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * A simulated OBD adapter for demo videos (debug build only): answers like the truck's ECU with made-up,
 * plausible values from [DemoDrive]. [address] is reported as the real adapter's, so a demo never changes
 * the remembered dongle.
 */
class SimulatedTarget(override val address: String) : LinkTarget {
    override suspend fun open(): Transport = SimulatedTransport()
    override fun abort() {}
}

/** One engine state at a moment of the scripted demo drive. */
data class EngineState(
    val rpm: Double, val speed: Double, val boostBar: Double, val injMm3: Double, val load: Double,
    val accel: Double, val railBar: Double, val maf: Double, val egrTarget: Double,
    val brake: Boolean, val compressor: Boolean, val accelReleased: Boolean,
)

/**
 * A 40-second loop: idle with the A/C cycling, a pull through 1st–3rd of the 6-speed with boost rising to 1 bar as rpm
 * climbs, a cruise in 4th, then lifting off and braking. Warm engine (89 °C).
 */
object DemoDrive {
    const val LOOP_S = 40.0
    const val COOLANT = 89.0
    const val INTAKE = 24.0
    const val BARO_KPA = 97.0
    const val VOLTS = 14.1

    private fun lerp(a: Double, b: Double, f: Double) = a + (b - a) * f.coerceIn(0.0, 1.0)

    /** Boost while pulling hard: none below 1200 rpm, 1 bar from 3000 rpm. */
    private fun pullBoost(rpm: Double) = ((rpm - 1200) / 1800).coerceIn(0.0, 1.0)

    private fun pull(rpm: Double, kmhPer1000: Double, compressor: Boolean) = EngineState(
        rpm = rpm, speed = kmhPer1000 * rpm / 1000, boostBar = pullBoost(rpm), injMm3 = lerp(38.0, 52.0, (rpm - 900) / 2400),
        load = lerp(70.0, 96.0, (rpm - 900) / 2400), accel = 92.0, railBar = lerp(900.0, 1350.0, (rpm - 900) / 2400),
        maf = lerp(25.0, 95.0, (rpm - 900) / 2400), egrTarget = 0.0, brake = false, compressor = compressor, accelReleased = false,
    )

    private fun shift(rpm: Double, kmh: Double, compressor: Boolean) = EngineState(
        rpm, kmh, 0.1, 0.0, 5.0, 0.0, 600.0, 15.0, 0.0, false, compressor, true,
    )

    /** km/h per 1000 rpm in each gear, as the dashboard estimates it. */
    private val g = dev.lc120.diag.dashboard.Gear.KMH_PER_1000_RPM

    fun at(seconds: Double): EngineState {
        val t = seconds % LOOP_S
        val ac = (seconds % 20.0) in 3.0..7.0
        return when {
            t < 6 -> EngineState(760.0, 0.0, 0.0, 6.5, 14.0, 0.0, 300.0, 10.5, 60.0, true, ac, true)
            t < 10 -> pull(lerp(900.0, 3000.0, (t - 6) / 4), g[0], ac)
            t < 10.8 -> shift(lerp(3000.0, 1600.0, (t - 10) / 0.8), 3.0 * g[0], ac)
            t < 16 -> pull(lerp(1600.0, 3200.0, (t - 10.8) / 5.2), g[1], ac)
            t < 16.8 -> shift(lerp(3200.0, 2170.0, (t - 16) / 0.8), 3.2 * g[1], ac)
            t < 24 -> pull(lerp(2170.0, 3000.0, (t - 16.8) / 7.2), g[2], ac)
            t < 24.8 -> shift(lerp(3000.0, 2400.0, (t - 24) / 0.8), 3.0 * g[2], ac)
            t < 34 -> EngineState(2400.0, 2.4 * g[3], 0.25, 14.0, 35.0, 24.0, 650.0, 32.0, 40.0, false, ac, false)
            else -> {
                val rpm = lerp(2400.0, 950.0, (t - 34) / 6)
                EngineState(rpm, g[3] * rpm / 1000, 0.0, 0.0, 4.0, 0.0, 350.0, 9.0, 60.0, t > 36, ac, true)
            }
        }
    }
}

private class SimulatedTransport : Transport {
    override val name = "Simulated adapter (demo)"
    private val started = System.currentTimeMillis()
    private val incoming = LinkedBlockingQueue<ByteArray>()
    private val timer = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var closed = false
    @Volatile private var pending: java.util.concurrent.ScheduledFuture<*>? = null

    override fun read(buffer: ByteArray): Int {
        val b = incoming.take()
        if (b.isEmpty()) return -1
        b.copyInto(buffer)
        return b.size
    }

    override fun write(bytes: ByteArray) {
        if (closed) throw java.io.IOException("closed")
        val cmd = String(bytes).trim()
        // Like the ELM327: bytes arriving while a request is still running interrupt it; it answers
        // "STOPPED" and the interrupting command is dropped.
        pending?.let { p ->
            if (!p.isDone && p.cancel(false)) {
                incoming.put("STOPPED\r\r>".toByteArray())
                pending = null
                return
            }
        }
        val s = (System.currentTimeMillis() - started) / 1000.0
        val reply = when {
            cmd == "ATZ" -> "ATZ\rELM327 v2.3"
            cmd.startsWith("AT") -> "OK"
            else -> answer(cmd, s) ?: "NO DATA"
        }
        // About as quick as the real adapter on the CAN bus.
        val delayMs = if (cmd.startsWith("AT")) 20L else 70L
        pending = timer.schedule({ if (!closed) incoming.put("$reply\r\r>".toByteArray()) }, delayMs, TimeUnit.MILLISECONDS)
    }

    override fun close() {
        closed = true
        timer.shutdownNow()
        incoming.put(ByteArray(0))
    }

    private fun answer(cmd: String, s: Double): String? {
        val e = DemoDrive.at(s)
        fun b(v: Double) = v.roundToInt().coerceIn(0, 255)
        fun w(v: Double) = v.roundToInt().coerceIn(0, 65535).let { listOf(it shr 8, it and 0xFF) }
        if (cmd == "13B0" || cmd == "1380") return "7E8 02 53 00"
        if (cmd == "03") return "7E8 02 43 00"
        if (cmd == "07") return "7E8 02 47 00"
        if (cmd.length != 4 || !cmd.startsWith("21")) return null
        val pid = cmd.substring(2).toInt(16)
        val data: List<Int> = when (pid) {
            0x00 -> listOf(0x98, 0x3B, 0x00, 0x13)
            0x04 -> listOf(b(e.load * 2.55))
            0x05 -> listOf(b(DemoDrive.COOLANT + 40))
            0x0B -> listOf(b(DemoDrive.BARO_KPA + e.boostBar * 100))
            0x0C -> w(e.rpm * 4)
            0x0D -> listOf(b(e.speed / dev.lc120.diag.toyota.Tyres.SPEED_FACTOR))
            0x0F -> listOf(b(DemoDrive.INTAKE + 40))
            0x10 -> w(e.maf * 100)
            0x1F -> w(900 + s)
            0x21 -> w(0.0)
            0x23 -> w(e.railBar * 10)
            0x2C -> listOf(b(e.egrTarget * 2.55))
            0x2D -> listOf(128)
            0x30 -> listOf(53)
            0x31 -> w(6031.0)
            0x33 -> listOf(b(DemoDrive.BARO_KPA))
            0x42 -> w(DemoDrive.VOLTS * 1000)
            0x49 -> listOf(b(18 + e.accel * 0.6))
            0x4A -> listOf(b(34 + e.accel * 0.6))
            0xAD -> List(21) { 0 } + w(e.injMm3 * 51.2)
            0xD3 -> listOf(b(e.speed / dev.lc120.diag.toyota.Tyres.SPEED_FACTOR), 0, 0, 0, if (e.brake) 3 else 0)
            0xDD -> listOf(b(e.accel * 2.55), 0x46, 0x20, 0x7A, 0xF6, 0xBA)
            0xE6 -> listOf((if (e.compressor) 0x20 else 0) or (if (e.brake) 0x04 else 0), 0x0C, 0x00)
            0xEE -> listOf(if (e.egrTarget > 0 && !e.brake) 0x08 else 0, if (e.accelReleased) 0x04 else 0)
            else -> return null
        }
        return frames(listOf(0x61, pid) + data)
    }

    /** ISO-TP frames as the adapter prints them with headers on (single frame, or first + consecutive). */
    private fun frames(payload: List<Int>): String {
        fun hex(l: List<Int>) = l.joinToString(" ") { "%02X".format(it) }
        if (payload.size <= 7) return "7E8 %02X ".format(payload.size) + hex(payload)
        val out = mutableListOf("7E8 10 %02X ".format(payload.size) + hex(payload.take(6)))
        var rest = payload.drop(6)
        var seq = 1
        while (rest.isNotEmpty()) {
            val chunk = rest.take(7)
            out += "7E8 %02X ".format(0x20 or (seq and 0xF)) + hex(chunk + List(7 - chunk.size) { 0 })
            rest = rest.drop(7)
            seq++
        }
        return out.joinToString("\r")
    }
}
