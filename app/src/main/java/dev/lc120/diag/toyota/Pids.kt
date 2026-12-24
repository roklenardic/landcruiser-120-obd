package dev.lc120.diag.toyota

import dev.lc120.diag.elm.CanMessage

/**
 * Toyota mode 21 values for the 2004 Prado 120 (1KD-FTV) engine ECU, from the 12 December 2026
 * capture (see FINDINGS.md). Request `21 xx`, reply payload `61 xx <data>`.
 * On this truck the PID numbers and formulas equal standard OBD-II mode 01.
 */
class Pid(
    val id: Int,
    val name: String,
    val unit: String,
    /** True when the decoded value matched an ELMScan screenshot. */
    val verified: Boolean,
    val decimals: Int = 0,
    /** Takes the data bytes after `61 xx`; null for values we cannot decode yet. */
    val decode: ((IntArray) -> Double)? = null,
) {
    val request: String get() = "21%02X".format(id)
}

object Pids {
    val LOAD = Pid(0x04, "Calculated load", "%", true, 1) { it[0] / 2.55 }
    val COOLANT = Pid(0x05, "Coolant temp", "°C", true) { it[0] - 40.0 }
    /** Manifold absolute pressure: the ECU sends kPa, shown in bar. */
    val MAP = Pid(0x0B, "MAP", "bar", true, 2) { it[0] / 100.0 }
    val RPM = Pid(0x0C, "Engine speed", "rpm", true) { (it[0] * 256 + it[1]) / 4.0 }
    val SPEED = Pid(0x0D, "Vehicle speed", "km/h", true) { it[0] * Tyres.SPEED_FACTOR }
    val MAF = Pid(0x10, "Air flow (MAF)", "g/s", true, 2) { (it[0] * 256 + it[1]) / 100.0 }
    val RUN_TIME = Pid(0x1F, "Engine run time", "s", true) { (it[0] * 256 + it[1]).toDouble() }
    val EGR_TARGET = Pid(0x2C, "Target EGR", "%", true, 1) { it[0] / 2.55 }
    /** The ECU sends kPa, shown in bar. */
    val BARO = Pid(0x33, "Atmospheric pressure", "bar", true, 2) { it[0] / 100.0 }
    val VOLTAGE = Pid(0x42, "Battery voltage", "V", true, 2) { (it[0] * 256 + it[1]) / 1000.0 }

    /** Multi-byte Toyota block; only the first byte (accelerator %) is known. */
    val ACCEL_BLOCK = Pid(0xDD, "Accelerator (ECU)", "%", true, 1) { it[0] / 2.55 }

    val UNKNOWN_D3 = Pid(0xD3, "D3 status bits (speed / brake)", "", false)
    val UNKNOWN_DF = Pid(0xDF, "DF block (rail pressure?)", "", false)
    val STATUS_E6 = Pid(0xE6, "E6 status bits (A/C / brake / el. load)", "", false)
    val UNKNOWN_EA = Pid(0xEA, "EA block (EGR lift / close learn)", "", false)
    val UNKNOWN_EE = Pid(0xEE, "EE status bits (EGR valve / accel released)", "", false)

    /** Listed as supported by the ECU (2100 bitmap); not yet checked against a reference reading. */
    val INTAKE_AIR = Pid(0x0F, "Intake air", "°C", false) { it[0] - 40.0 }

    /** Standard PID 23, fuel rail gauge pressure (256A+B) x 10 kPa, shown in bar. Listed by the ECU; unverified. */
    val RAIL = Pid(0x23, "Rail pressure", "bar", false) { (it[0] * 256 + it[1]) / 10.0 }

    /** `21AD` bytes 22–23: fuel injected per stroke (FINDINGS.md); idle ≈ 5–6, full load 40+. */
    val INJ_VOLUME = Pid(0xAD, "Injection volume", "mm³/st", true, 1) { (it[21] * 256 + it[22]) / 51.2 }

    /** Standard EGR error: actual against commanded, −100..+99 % (checked with Car Scanner). */
    val EGR_ERROR = Pid(0x2D, "EGR error", "%", true, 1) { it[0] / 1.28 - 100 }

    /** Accelerator pedal position sensors 1 and 2 (standard PIDs 49, 4A), % of 5 V. */
    val PEDAL_1 = Pid(0x49, "Pedal sensor A (VPA)", "%", true, 1) { it[0] / 2.55 }
    val PEDAL_2 = Pid(0x4A, "Pedal sensor B (VPA2)", "%", true, 1) { it[0] / 2.55 }

    /** Read with the trouble codes: how long ago the codes were last cleared. */
    val MIL_DISTANCE = Pid(0x21, "Distance with MIL on", "km", true) { (it[0] * 256 + it[1]) * Tyres.SPEED_FACTOR }
    val WARMUPS_SINCE_CLEAR = Pid(0x30, "Warm-ups since codes cleared", "", true) { it[0].toDouble() }
    val DISTANCE_SINCE_CLEAR = Pid(0x31, "Distance since codes cleared", "km", true) { (it[0] * 256 + it[1]) * Tyres.SPEED_FACTOR }
    val TIME_SINCE_CLEAR = Pid(0x4E, "Time since codes cleared", "min", false) { (it[0] * 256 + it[1]).toDouble() }
    val CLEAR_HISTORY = listOf(DISTANCE_SINCE_CLEAR, WARMUPS_SINCE_CLEAR, TIME_SINCE_CLEAR, MIL_DISTANCE)

    /** Listed as supported by the ECU but never read by ELMScan: candidates for oil temperature. */
    val HUNT = listOf(0xB6, 0xB7, 0xB8, 0xB9, 0xBA, 0xC2, 0xDE, 0xE2, 0xE3, 0xE4, 0xF1)
        .map { Pid(it, "21%02X (unknown)".format(it), "", false) }

    val LIVE = listOf(RPM, SPEED, COOLANT, INTAKE_AIR, RAIL, LOAD, MAP, MAF, INJ_VOLUME, EGR_TARGET, EGR_ERROR, ACCEL_BLOCK, PEDAL_1, PEDAL_2, VOLTAGE, BARO, RUN_TIME)

    /** For decoding: the unknown blocks plus RPM and coolant for context, then the oil-temperature hunt. */
    val RAW = listOf(UNKNOWN_D3, ACCEL_BLOCK, UNKNOWN_DF, STATUS_E6, UNKNOWN_EA, UNKNOWN_EE, RPM, COOLANT) + HUNT

    val ALL = (LIVE + RAW + CLEAR_HISTORY).distinctBy { it.id }
}

/** Data bytes of a mode 21 reply for [pid], or null if [msg] is not that reply. */
fun mode21Data(msg: CanMessage, pid: Pid): IntArray? {
    val p = msg.payload
    if (p.size < 2 || p[0] != 0x61 || p[1] != pid.id) return null
    return p.copyOfRange(2, p.size)
}

fun Pid.decodeOrNull(data: IntArray): Double? = decode?.let { f -> runCatching { f(data) }.getOrNull() }

fun Pid.format(value: Double): String = "%.${decimals}f".format(value)
