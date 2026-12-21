package dev.lc120.diag.ac

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import dev.lc120.diag.background.BackgroundPainter
import dev.lc120.diag.dashboard.Box
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
import dev.lc120.diag.theme.Tokens
import java.util.Locale

/**
 * Draws the A/C screen: a title row with the compressor state, on/off lanes (compressor first, then the
 * status bits that changed), then rpm, load and
 * battery as lines, all over the same moving 5-minute time axis (now at the right edge).
 */
class AcRenderer(
    textFace: Typeface = Typeface.DEFAULT,
    monoFace: Typeface = Typeface.MONOSPACE,
    private val windowMs: Long = 5 * 60_000L,
) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = textFace }
    private val mono = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = monoFace }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()
    private val path = Path()

    private var lanes: List<Lane> = emptyList()
    private var lanesAt = 0L

    private class Chart(val pid: Pid, val label: String, val format: String, val min: Double?, val max: Double?)

    private val charts = listOf(
        Chart(Pids.RPM, "RPM", "%.0f", null, null),
        Chart(Pids.LOAD, "LOAD %", "%.0f", 0.0, 100.0),
        Chart(Pids.VOLTAGE, "BATTERY V", "%.1f", 11.5, 15.0),
    )

    fun draw(canvas: Canvas, area: Box, history: AcHistory, nowMs: Long, connected: Boolean) {
        // Over the background (CarSurface): darken a photo further, the dense lines need a calm ground.
        canvas.drawColor(BackgroundPainter.withAlpha(Tokens.SURFACE, 0.5f))
        val w = area.width
        val h = area.height
        fun x(f: Float) = area.left + f * w
        fun y(f: Float) = area.top + f * h

        val since = nowMs - windowMs
        // Lanes cost a pass over the history: twice a second is enough, the scrolling uses nowMs.
        if (nowMs - lanesAt > 500) {
            lanes = history.lanes(since, nowMs)
            lanesAt = nowMs
        }

        // Title row; the right end stays free for the back button.
        text.textAlign = Paint.Align.LEFT
        text.color = Tokens.TEXT
        text.textSize = h * 0.075f
        canvas.drawText("A/C", x(0.03f), y(0.10f), text)
        val titleEnd = x(0.03f) + text.measureText("A/C ")
        text.textSize = h * 0.042f
        val compressor = lanes.firstOrNull { it.name == AcHistory.COMPRESSOR }?.onNow
        val sub = when {
            !connected -> "Not connected"
            compressor == true -> "compressor ON"
            compressor == false -> "compressor off"
            else -> "waiting for the A/C signal…"
        }
        text.color = if (connected && compressor == true) Tokens.ORANGE_TEXT else Tokens.SUBTLE
        canvas.drawText(ellipsize(sub, x(0.86f) - titleEnd), titleEnd + h * 0.02f, y(0.10f), text)

        val labelLeft = x(0.03f)
        val plotLeft = x(0.20f)
        val plotRight = x(0.97f)
        fun tx(t: Long) = plotRight - (nowMs - t).toFloat() / windowMs * (plotRight - plotLeft)

        // Grid: one faint line per minute, labels at the bottom.
        val gridTop = y(0.17f)
        val gridBottom = y(0.93f)
        fill.color = Tokens.HAIRLINE
        mono.textSize = h * 0.035f
        mono.color = Tokens.SUBTLE
        mono.textAlign = Paint.Align.CENTER
        val minutes = (windowMs / 60_000).toInt()
        for (m in 0..minutes) {
            val gx = plotRight - m.toFloat() / minutes * (plotRight - plotLeft)
            canvas.drawRect(gx - 0.5f, gridTop, gx + 0.5f, gridBottom, fill)
            canvas.drawText(if (m == 0) "now" else "−$m min", gx, y(0.985f), mono)
        }

        // Bit lanes.
        val laneTop = y(0.19f)
        val laneBottom = y(0.52f)
        val maxLanes = 6
        if (lanes.isEmpty()) {
            text.color = Tokens.MUTED
            text.textSize = h * 0.045f
            text.textAlign = Paint.Align.LEFT
            val msg = if (connected) "Waiting for the status blocks…"
            else "Connect the dongle to see the status bits."
            canvas.drawText(ellipsize(msg, plotRight - labelLeft), labelLeft, (laneTop + laneBottom) / 2, text)
        } else {
            val shown = lanes.take(maxLanes)
            val laneH = minOf((laneBottom - laneTop) / shown.size, (laneBottom - laneTop) / 3)
            shown.forEachIndexed { i, lane ->
                val top = laneTop + i * laneH
                val mid = top + laneH / 2
                mono.textAlign = Paint.Align.LEFT
                mono.textSize = laneH * 0.5f
                mono.color = if (lane.onNow == true) Tokens.ORANGE_TEXT else Tokens.MUTED
                canvas.drawText(ellipsize(lane.label, plotLeft - labelLeft - h * 0.02f, mono), labelLeft, mid + laneH * 0.18f, mono)
                for (s in lane.segments) {
                    val l = maxOf(plotLeft, tx(s.startMs))
                    val r = minOf(plotRight, tx(s.endMs))
                    if (r <= l) continue
                    if (s.on) {
                        val bh = laneH * 0.56f
                        rect.set(l, mid - bh / 2, r, mid + bh / 2)
                        fill.color = Tokens.ORANGE
                        canvas.drawRoundRect(rect, bh * 0.2f, bh * 0.2f, fill)
                    } else {
                        fill.color = Tokens.SUBTLE
                        canvas.drawRect(l, mid - 1f, r, mid + 1f, fill)
                    }
                }
            }
            if (lanes.size > maxLanes) {
                mono.textAlign = Paint.Align.RIGHT
                mono.color = Tokens.SUBTLE
                mono.textSize = h * 0.035f
                canvas.drawText("+${lanes.size - maxLanes} more", plotRight, laneBottom + h * 0.01f, mono)
            }
        }

        // Value charts.
        val chartTop = y(0.56f)
        val chartH = (gridBottom - chartTop) / charts.size
        for ((i, c) in charts.withIndex()) {
            val top = chartTop + i * chartH
            val bottom = top + chartH * 0.86f
            val pts = history.points(c.pid, since)
            val values = pts.mapNotNull { it.value }
            val current = pts.lastOrNull()?.value

            text.textAlign = Paint.Align.LEFT
            text.color = Tokens.SUBTLE
            text.textSize = chartH * 0.30f
            canvas.drawText(c.label, labelLeft, top + chartH * 0.32f, text)
            mono.textAlign = Paint.Align.LEFT
            mono.color = if (current == null) Tokens.SUBTLE else Tokens.TEXT
            mono.textSize = chartH * 0.46f
            canvas.drawText(current?.let { String.format(Locale.US, c.format, it) } ?: "—", labelLeft, top + chartH * 0.80f, mono)

            fill.color = Tokens.HAIRLINE
            canvas.drawRect(plotLeft, bottom - 0.5f, plotRight, bottom + 0.5f, fill)
            if (values.size < 2) continue
            var lo = c.min ?: values.min()
            var hi = c.max ?: values.max()
            if (c.min == null) {
                // Auto range with some room, at least 400 rpm tall so idle noise stays flat.
                val pad = maxOf(200.0, (hi - lo) * 0.1)
                lo -= pad
                hi += pad
            }
            fun vy(v: Double) = (bottom - ((v.coerceIn(lo, hi) - lo) / (hi - lo)).toFloat() * (bottom - top - chartH * 0.06f))

            path.reset()
            var penDown = false
            for (p in pts) {
                val v = p.value
                val px = tx(p.tMs)
                if (v == null || px < plotLeft) {
                    penDown = false
                    continue
                }
                if (penDown) path.lineTo(px, vy(v)) else path.moveTo(px, vy(v))
                penDown = true
            }
            line.color = Tokens.ORANGE
            line.strokeWidth = maxOf(2f, h * 0.006f)
            canvas.drawPath(path, line)
        }
    }

    private fun ellipsize(s: String, maxW: Float, paint: Paint = text): String {
        if (paint.measureText(s) <= maxW) return s
        val n = paint.breakText(s, true, maxW - paint.measureText("…"), null)
        return s.take(maxOf(0, n)) + "…"
    }
}
