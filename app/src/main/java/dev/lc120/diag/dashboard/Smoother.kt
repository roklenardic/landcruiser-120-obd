package dev.lc120.diag.dashboard

import kotlin.math.exp

/** Eases a displayed value toward its target so dials move smoothly between bus readings. */
class Smoother(private val tauMs: Double = 150.0) {
    fun step(current: Double, target: Double, dtMs: Double): Double =
        target + (current - target) * exp(-dtMs / tauMs)
}
