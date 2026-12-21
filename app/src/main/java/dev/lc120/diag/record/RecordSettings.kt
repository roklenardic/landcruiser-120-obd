package dev.lc120.diag.record

import android.content.Context
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids

/** Which values a recording holds. */
object Recording {
    /** The dashboard's values: always recorded (boost needs both MAP and BARO). */
    val LOCKED: Set<Pid> = setOf(Pids.MAP, Pids.BARO, Pids.RPM, Pids.COOLANT, Pids.INTAKE_AIR, Pids.VOLTAGE, Pids.RAIL)

    /**
     * Status-bit blocks (FINDINGS.md): always recorded as raw bytes and polled often. D3 holds the clutch,
     * EE the accelerator contact; the A/C compressor bit may still be in one of them.
     */
    val WATCH: List<Pid> = listOf(Pids.UNKNOWN_D3, Pids.UNKNOWN_EE)

    /** Always recorded: the gear estimate needs road speed; the EA block holds the engine-warm flag. */
    val ALWAYS: List<Pid> = listOf(Pids.SPEED, Pids.UNKNOWN_EA)

    val OPTIONAL_VALUES: List<Pid> = Pids.LIVE.filter { it !in LOCKED && it !in ALWAYS }

    /** Blocks we cannot decode yet: recorded as raw bytes, for the oil-temperature hunt. */
    val RAW_BLOCKS: List<Pid> = Pids.RAW.filter { it.decode == null && it !in WATCH && it !in ALWAYS }

    /**
     * Locked values in LIVE order, road speed, then the selected optional values, the watched blocks
     * and the selected raw blocks.
     */
    fun columns(selected: Set<Int>): List<Pid> =
        (Pids.LIVE.filter { it in LOCKED } + ALWAYS +
            OPTIONAL_VALUES.filter { it.id in selected } +
            WATCH +
            RAW_BLOCKS.filter { it.id in selected }).distinct()
}

interface RecordSettings {
    var selected: Set<Int>
    var autoRecord: Boolean
}

class PrefsRecordSettings(context: Context) : RecordSettings {
    private val prefs = context.getSharedPreferences("record", Context.MODE_PRIVATE)

    override var selected: Set<Int>
        get() = prefs.getStringSet("selected", emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet()
        set(value) = prefs.edit().putStringSet("selected", value.map { it.toString() }.toSet()).apply()

    override var autoRecord: Boolean
        get() = prefs.getBoolean("auto", false)
        set(value) = prefs.edit().putBoolean("auto", value).apply()
}
