package dev.lc120.diag.dashboard

import kotlin.math.min

/** A rectangle in pixels, free of Android types so layout is unit-testable. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

data class Dial(val cx: Float, val cy: Float, val radius: Float)

/** Bars in order: coolant (left top), battery (right top), intake (left bottom), rail (right bottom). */
/** [gear]: the gear indicator, right of the dials. */
data class Layout(val status: Box, val boost: Dial, val rpm: Dial, val bars: List<Box>, val gear: Box)

/** Mockup A ("Cluster"): status strip, two dials and the gear indicator, a 2×2 block of bars. */
object DashboardLayout {
    fun compute(area: Box): Layout {
        val w = area.width
        val h = area.height
        fun y(f: Float) = area.top + f * h
        fun x(f: Float) = area.left + f * w

        val status = Box(x(0.03f), y(0f), x(0.97f), y(0.10f))

        val dialTop = y(0.10f)
        val dialBottom = y(0.64f)
        val dialCy = (dialTop + dialBottom) / 2
        // Dial centres are 0.36 w apart; 0.18 w keeps them apart, the band height keeps them inside.
        val radius = min((dialBottom - dialTop) / 2 * 0.95f, w * 0.18f * 0.97f)
        val boost = Dial(x(0.24f), dialCy, radius)
        val rpm = Dial(x(0.60f), dialCy, radius)
        // Gear: right of the rpm dial, as tall as the dials' middle.
        val gearH = min(radius * 1.3f, dialBottom - dialTop)
        val gear = Box(x(0.82f), dialCy - gearH / 2, x(0.96f), dialCy + gearH / 2)

        val barTop = y(0.66f)
        val barH = (y(0.98f) - barTop) / 2
        val leftCol = x(0.05f) to x(0.47f)
        val rightCol = x(0.53f) to x(0.95f)
        fun bar(col: Pair<Float, Float>, row: Int) =
            Box(col.first, barTop + row * barH, col.second, barTop + (row + 1) * barH)

        return Layout(status, boost, rpm, listOf(bar(leftCol, 0), bar(rightCol, 0), bar(leftCol, 1), bar(rightCol, 1)), gear)
    }
}
