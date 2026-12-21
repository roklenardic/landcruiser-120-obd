package dev.lc120.diag.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke

/** A small line of the last minute; gaps (null) break the line. */
@Composable
fun TrendLine(points: List<Pair<Long, Double?>>, nowMs: Long, windowMs: Long, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val values = points.mapNotNull { it.second }
        if (values.isEmpty()) return@Canvas
        var lo = values.min()
        var hi = values.max()
        if (hi - lo < 1e-6) {
            lo -= 1.0
            hi += 1.0
        }
        val path = Path()
        var drawing = false
        for ((t, v) in points) {
            if (v == null) {
                drawing = false
                continue
            }
            val x = size.width * (1f - ((nowMs - t).toFloat() / windowMs).coerceIn(0f, 1f))
            val y = size.height * (1f - ((v - lo) / (hi - lo)).toFloat()) * 0.9f + size.height * 0.05f
            if (drawing) path.lineTo(x, y) else path.moveTo(x, y)
            drawing = true
        }
        drawPath(path, color, style = Stroke(width = 1.5f * density))
        // Latest point as a dot, so a single value still shows.
        points.lastOrNull { it.second != null }?.let { (t, v) ->
            val x = size.width * (1f - ((nowMs - t).toFloat() / windowMs).coerceIn(0f, 1f))
            val y = size.height * (1f - ((v!! - lo) / (hi - lo)).toFloat()) * 0.9f + size.height * 0.05f
            drawCircle(color, radius = 2f * density, center = Offset(x, y))
        }
    }
}
