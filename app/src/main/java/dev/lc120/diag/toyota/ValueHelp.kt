package dev.lc120.diag.toyota

/**
 * The help page behind each live value (car Details screen): what it is, the scale it can show, what this
 * truck normally reads, and a note. "Seen" figures come from our own drives (FINDINGS.md); service figures
 * from Toyota's 1KD-FTV workshop data. Keep each part short: the car screen shows a few lines per row.
 */
data class Help(val what: String, val range: String, val normal: String, val note: String? = null)

object ValueHelp {
    private val HELP: Map<Int, Help> = mapOf(
        Pids.RPM.id to Help(
            "Crankshaft revolutions per minute, from the engine computer.",
            "0 – about 4500 rpm (the needle scale).",
            "Warm idle 700–760 rpm; cold idle up to about 1200 rpm.",
            "The diesel makes its best torque around 1600–3000 rpm.",
        ),
        Pids.SPEED.id to Help(
            "Road speed, corrected for the 265/70 R17 tyres.",
            "0 – about 264 km/h.",
            "About 3.5 % above the speedometer, which assumes the stock 265/65 R17.",
            "Raw byte = what the engine computer reports, in km/h for stock tyres.",
        ),
        Pids.COOLANT.id to Help(
            "Engine coolant temperature at the cylinder head.",
            "−40 – 215 °C (sensor scale).",
            "80–90 °C once warm. Takes 10–15 minutes in winter.",
            "Above 105 °C is a warning; above 110 °C stop and check.",
        ),
        Pids.INTAKE_AIR.id to Help(
            "Temperature of the air entering the engine, measured at the air-flow meter.",
            "−40 – 215 °C.",
            "Close to the outside temperature while driving; higher in slow traffic.",
        ),
        Pids.RAIL.id to Help(
            "Diesel pressure in the common rail that feeds the injectors.",
            "0 – about 1600 bar (Toyota: max 160 MPa).",
            "Idle 300–400 bar; 500–700 bar at 3000 rpm with no load; over 1000 bar at full throttle.",
            "A pressure limiter opens around 2000 bar. Ours: 280–1300 bar seen.",
        ),
        Pids.LOAD.id to Help(
            "How hard the engine is working, as a share of what it could do at this rpm.",
            "0 – 100 %.",
            "Idle 15–25 %; light cruise 20–40 %; full throttle near 100 %.",
        ),
        Pids.MAP.id to Help(
            "Manifold absolute pressure: air pressure after the turbo, counted from vacuum.",
            "0 – 2.55 bar.",
            "Idle ≈ atmospheric (about 0.97 bar). Up to about 1.7 bar on a hard pull.",
            "Boost on the dashboard = this minus atmospheric pressure.",
        ),
        Pids.MAF.id to Help(
            "Mass of air the engine breathes in, from the air-flow meter.",
            "0 – 655 g/s.",
            "About 10 g/s at warm idle; over 60 g/s at full load.",
            "With the injection volume it gives the air-to-fuel ratio: about 80:1 idle, 24:1 full load.",
        ),
        Pids.INJ_VOLUME.id to Help(
            "Diesel injected per cylinder per stroke (block 21AD).",
            "0 – about 60 mm³.",
            "Idle 5–6 mm³; up to about 43 mm³ seen under full load.",
            "The fuel dial uses it: l/h = volume × 4 × rpm / 2 × 60 / 10⁶.",
        ),
        Pids.EGR_TARGET.id to Help(
            "How far the engine computer wants the exhaust-gas recirculation valve open.",
            "0 – 100 %.",
            "About 63 % at idle, 98–100 % at light cruise, falling toward 0 under load.",
            "EGR feeds some exhaust back in to cut NOx; it closes when you need power.",
        ),
        Pids.EGR_ERROR.id to Help(
            "Difference between the wanted and the actual EGR opening.",
            "−100 – +99 %.",
            "Near 0; short jumps up to about 40 % when the target changes are normal.",
            "Staying high for long can mean a sticking or sooted EGR valve.",
        ),
        Pids.ACCEL_BLOCK.id to Help(
            "Accelerator position as the engine computer uses it (first byte of block 21DD).",
            "0 – 100 %.",
            "A few % released; rises with the pedal.",
            "Worked out from the two pedal sensors below.",
        ),
        Pids.PEDAL_1.id to Help(
            "Pedal sensor A (VPA): one of two separate sensors in the accelerator pedal, as a share of 5 V.",
            "0 – 100 % (0 – 5 V).",
            "Low with the pedal released, rising as you press.",
            "Two sensors so a fault is caught: the computer compares them.",
        ),
        Pids.PEDAL_2.id to Help(
            "Pedal sensor B (VPA2): the second, back-up sensor in the pedal, as a share of 5 V.",
            "0 – 100 % (0 – 5 V).",
            "Always higher than sensor A by design (offset), moving with it.",
            "If A and B disagree the engine computer limits power (limp mode).",
        ),
        Pids.VOLTAGE.id to Help(
            "Supply voltage at the engine computer.",
            "0 – 65 V (scale).",
            "13.8–14.4 V with the engine running; 12.4–12.7 V engine off.",
            "Under 13 V while running points to the alternator or wiring. The dongle’s own reading is about 0.7 V low.",
        ),
        Pids.BARO.id to Help(
            "Outside air pressure, from a sensor in the engine computer.",
            "0 – 2.55 bar.",
            "About 1.0 bar at sea level; about 0.012 bar less per 100 m of altitude.",
            "Used to turn manifold pressure into boost.",
        ),
        Pids.RUN_TIME.id to Help(
            "Seconds since the engine was started.",
            "0 – 65535 s.",
            "Counts up while running; resets at each start.",
        ),
    )

    fun forPid(pid: Pid): Help? = HELP[pid.id]
}
