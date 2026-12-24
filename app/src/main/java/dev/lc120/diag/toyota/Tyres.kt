package dev.lc120.diag.toyota

/**
 * The engine computer counts the gearbox output shaft and turns it into speed and distance as if the stock
 * 265/65 R17 tyres (776 mm) were fitted. This truck runs 265/70 R17 (803 mm), one size up, so every speed and
 * distance it reports is about 3.5 % low (the speedometer too). [SPEED_FACTOR] corrects them to true values.
 */
object Tyres {
    /** Outer diameter in mm of a tyre: rim (inches) plus two sidewalls (aspect % of the width). */
    fun diameterMm(widthMm: Int, aspectPercent: Int, rimInches: Int): Double =
        rimInches * 25.4 + 2 * widthMm * aspectPercent / 100.0

    /** What the engine computer assumes: 265/65 R17. */
    val STOCK_MM = diameterMm(265, 65, 17)

    /** What is fitted: 265/70 R17. */
    val FITTED_MM = diameterMm(265, 70, 17)

    /** True speed (or distance) = reported × this, about 1.035. */
    val SPEED_FACTOR = FITTED_MM / STOCK_MM
}
