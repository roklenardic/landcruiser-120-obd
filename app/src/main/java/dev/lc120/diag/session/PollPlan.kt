package dev.lc120.diag.session

import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids

enum class PollMode { OFF, LIVE, RAW, DASH, DETAILS, AC }

/**
 * What to request in poll cycle n: all [fast] values every cycle, one of the [slow] values in turn,
 * one of the [extra] values in turn (a separate slot, so recording extra values never slows the
 * dashboard's own values), one of the [watch] values in turn (its own slot, so a short event such as
 * a clutch press is caught however many extras there are), and the [rare] values every [rareEvery]
 * cycles (starting with cycle 0).
 */
/**
 * Seconds per question in the estimates: the truck answers in about 56 ms (median) and 62 ms on average
 * (7,153 answers in 443 s on the 21 December drive, multi-frame blocks included), so 0.08 s leaves a margin.
 */
const val PER_COMMAND_S = 0.08

class PollPlan(
    val fast: List<Pid>,
    val slow: List<Pid> = emptyList(),
    val rare: List<Pid> = emptyList(),
    val rareEvery: Int = 1,
    val extra: List<Pid> = emptyList(),
    val watch: List<Pid> = emptyList(),
) {
    fun cycle(n: Int): List<Pid> = buildList {
        addAll(fast)
        if (slow.isNotEmpty()) add(slow[n % slow.size])
        if (extra.isNotEmpty()) add(extra[n % extra.size])
        if (watch.isNotEmpty()) add(watch[n % watch.size])
        if (rare.isNotEmpty() && n % rareEvery == 0) addAll(rare)
    }

    /**
     * This plan with every PID of [watchPids] that it does not poll yet in the watch slot, then every
     * other PID of [pids] that it does not poll yet in the extra slot.
     */
    fun withExtra(pids: Collection<Pid>, watchPids: Collection<Pid> = emptyList()): PollPlan {
        val known = (fast + slow + rare + extra + watch).toMutableSet()
        val addedWatch = watchPids.filter { it !in known }.distinct().also { known += it }
        val added = pids.filter { it !in known }.distinct()
        return if (added.isEmpty() && addedWatch.isEmpty()) this
        else PollPlan(fast, slow, rare, rareEvery, extra + added, watch + addedWatch)
    }

    /** Questions per cycle, not counting the rare values. */
    private val cycleLength: Int
        get() = fast.size + (if (slow.isEmpty()) 0 else 1) + (if (extra.isEmpty()) 0 else 1) + (if (watch.isEmpty()) 0 else 1)

    /** Rough seconds between two updates of [pid] in this plan; null when the plan does not poll it. */
    fun periodSeconds(pid: Pid, perCommandS: Double = PER_COMMAND_S): Double? {
        val cycle = cycleLength * perCommandS
        return when (pid) {
            in fast -> cycle
            in slow -> slow.size * cycle
            in extra -> extra.size * cycle
            in watch -> watch.size * cycle
            in rare -> rareEvery * cycle
            else -> null
        }
    }

    /**
     * Rough seconds between two updates of one slow value: each cycle asks the fast values plus one
     * slow value, at about [perCommandS] per question. With no slow list, the time of one cycle.
     */
    fun slowPeriodSeconds(perCommandS: Double = PER_COMMAND_S): Double =
        if (slow.isEmpty()) fast.size * perCommandS else slow.size * (fast.size + 1) * perCommandS
}

object PollPlans {
    /** The dials and the load bar, plus road speed in the same cycle as rpm for the gear estimate. */
    private val DASH_FAST = listOf(Pids.RPM, Pids.MAP, Pids.SPEED, Pids.LOAD)

    /** Status blocks: A/C signal and brake (E6), road speed (D3), EGR valve and accelerator contact (EE). */
    private val STATUS = listOf(Pids.STATUS_E6, Pids.UNKNOWN_D3, Pids.UNKNOWN_EE)

    /**
     * Car dashboard: rpm, MAP and road speed every cycle, the bars in turn, the status blocks and the
     * injection volume (consumption dial) in turn, barometric pressure now and then.
     */
    val DASH = PollPlan(
        fast = DASH_FAST,
        slow = listOf(Pids.COOLANT, Pids.INTAKE_AIR, Pids.VOLTAGE, Pids.RAIL),
        rare = listOf(Pids.BARO),
        rareEvery = 20,
        watch = STATUS + Pids.INJ_VOLUME,
    )

    /** Car A/C screen: rpm and load every cycle (idle-up and compressor load), battery in turn, the status blocks in turn. */
    val AC = PollPlan(
        fast = listOf(Pids.RPM, Pids.LOAD),
        slow = listOf(Pids.VOLTAGE, Pids.COOLANT, Pids.SPEED),
        watch = STATUS,
    )

    /** Car details list: the dials stay fast, every other live value in turn. */
    val DETAILS = PollPlan(
        fast = DASH_FAST,
        slow = Pids.LIVE.filter { it !in DASH_FAST && it != Pids.BARO },
        rare = listOf(Pids.BARO),
        rareEvery = 20,
    )

    private val LIVE = PollPlan(fast = Pids.LIVE)
    private val RAW = PollPlan(fast = Pids.RAW)

    fun forMode(mode: PollMode): PollPlan? = when (mode) {
        PollMode.OFF -> null
        PollMode.LIVE -> LIVE
        PollMode.RAW -> RAW
        PollMode.DASH -> DASH
        PollMode.DETAILS -> DETAILS
        PollMode.AC -> AC
    }
}
