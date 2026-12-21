package dev.lc120.diag.dashboard

/**
 * Diesel fuel use from the ECU's injection volume (`21AD`, mm³ per stroke and cylinder, FINDINGS.md).
 * A 4-stroke engine injects once per cylinder every two turns: 4 cylinders × rpm / 2 injections a minute.
 * Checked against the air flow: air/fuel ratio ≈ 80 at idle, ≈ 29 cruising, ≈ 24 at full load.
 */
object Fuel {
    const val CYLINDERS = 4

    /** Below this road speed consumption per distance means nothing: show litres per hour instead. */
    const val MOVING_KMH = 5.0

    /** Litres per hour. */
    fun litresPerHour(injectionMm3: Double, rpm: Double): Double =
        injectionMm3 * CYLINDERS * (rpm / 2) * 60 / 1_000_000

    /** Litres per 100 km; null when standing or crawling (below [MOVING_KMH]). */
    fun litresPer100Km(litresPerHour: Double, speedKmh: Double): Double? =
        if (speedKmh < MOVING_KMH) null else litresPerHour / speedKmh * 100
}
