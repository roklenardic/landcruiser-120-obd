package dev.lc120.diag.dashboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import dev.lc120.diag.background.BackgroundPainter
import dev.lc120.diag.car.CarPalette
import dev.lc120.diag.car.CarText
import dev.lc120.diag.theme.Tokens

/**
 * Draws layout A in the AdvTracker dark theme (direction A): orange arcs and bars, amber/coral with ⚠
 * for warnings, no fill when stale. [shown] holds the eased scale position (0..1) per gauge label;
 * the numbers are always the latest real values.
 */
class DashboardRenderer(
    textFace: Typeface = Typeface.DEFAULT,
    monoFace: Typeface = Typeface.MONOSPACE,
    monoBoldFace: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD),
) {

    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = textFace }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = textFace; letterSpacing = 0.1f }
    private val mono = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = monoFace }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = monoBoldFace }
    private val rect = RectF()

    fun draw(
        canvas: Canvas,
        area: Box,
        dash: Dashboard,
        shown: Map<String, Double>,
        status: String,
        statusColor: Int,
        rec: String? = null,
    ) {
        // The frame is already cleared to the background (CarSurface).
        val l = DashboardLayout.compute(area)

        text.color = statusColor
        text.textSize = l.status.height * 0.45f
        text.textAlign = Paint.Align.LEFT
        // Never run under the ⋮ button in the top-right corner: keep to the left 60 % (40 % with the REC chip), cut with an ellipsis.
        val maxW = l.status.width * (if (rec == null) 0.6f else 0.4f)
        val fit = text.breakText(status, true, maxW, null)
        val statusText = if (fit >= status.length) status else status.take(maxOf(0, fit - 1)) + "…"
        canvas.drawText(statusText, l.status.left, l.status.top + l.status.height * 0.7f, text)
        if (rec != null) recChip(canvas, l.status, l.status.left + text.measureText(statusText) + l.status.height * 0.4f, rec)

        dial(canvas, l.boost, dash.boost, shown)
        dial(canvas, l.rpm, dash.rpm, shown)
        gear(canvas, l.gear, dash.gear, dash.clutchIn)
        val bars = listOf(dash.coolant, dash.battery, dash.intake, dash.rail)
        barsPanel(canvas, l.bars)
        bars.forEachIndexed { i, g -> bar(canvas, l.bars[i], g, shown, if (g === dash.coolant && dash.warm == true) " · WARM" else "") }
    }

    /**
     * A see-through dark panel behind the bars, so a background photo does not fight their small labels.
     * Invisible without a photo: it is the surface colour on the surface colour.
     */
    private fun barsPanel(canvas: Canvas, bars: List<Box>) {
        val left = bars.minOf { it.left }
        val top = bars.minOf { it.top }
        val right = bars.maxOf { it.right }
        val bottom = bars.maxOf { it.bottom }
        val pad = (bottom - top) * 0.06f
        rect.set(left - pad * 2, top - pad, right + pad * 2, bottom + pad)
        fill.color = BackgroundPainter.withAlpha(Tokens.SURFACE, 0.55f)
        canvas.drawRoundRect(rect, pad * 2, pad * 2, fill)
    }

    /** Orange dot and elapsed time on the dark orange wash, like the AdvTracker REC chip. */
    private fun recChip(canvas: Canvas, strip: Box, left: Float, time: String) {
        val h = strip.height * 0.56f
        val top = strip.top + (strip.height - h) / 2
        mono.textSize = h * 0.62f
        mono.textAlign = Paint.Align.LEFT
        val dot = h * 0.16f
        val textLeft = left + h * 0.4f + dot * 2 + h * 0.25f
        rect.set(left, top, textLeft + mono.measureText(time) + h * 0.4f, top + h)
        fill.color = Tokens.REC_BG
        canvas.drawRoundRect(rect, h / 2, h / 2, fill)
        fill.color = Tokens.ORANGE
        canvas.drawCircle(left + h * 0.4f + dot, top + h / 2, dot, fill)
        mono.color = Tokens.ORANGE_TEXT
        canvas.drawText(time, textLeft, top + h * 0.7f, mono)
    }

    private fun dial(canvas: Canvas, d: Dial, g: Gauge, shown: Map<String, Double>) {
        val stroke = d.radius * 0.14f
        val r = d.radius - stroke / 2
        rect.set(d.cx - r, d.cy - r, d.cx + r, d.cy + r)
        arc.strokeWidth = stroke
        arc.color = Tokens.HAIRLINE
        canvas.drawArc(rect, 135f, 270f, false, arc)
        val f = (shown[g.label] ?: g.fraction.toDouble()).coerceIn(0.0, 1.0).toFloat()
        val color = CarPalette.fill(g.severity, g.stale)
        if (g.value != null && color != null && f > 0.002f) {
            arc.color = color
            canvas.drawArc(rect, 135f, 270f * f, false, arc)
        }
        number.color = CarPalette.valueText(g.severity, g.stale)
        number.textSize = d.radius * 0.45f
        number.textAlign = Paint.Align.CENTER
        canvas.drawText(g.text, d.cx, d.cy + d.radius * 0.12f, number)
        text.color = CarPalette.label(g.severity, g.stale)
        text.textSize = d.radius * 0.16f
        text.textAlign = Paint.Align.CENTER
        val caption = if (g.label == "BOOST") "bar boost" else g.unit
        val prefix = if (g.severity == Severity.NORMAL || g.stale) "" else "⚠ "
        canvas.drawText(prefix + caption, d.cx, d.cy + d.radius * 0.42f, text)
    }

    /** "GEAR" caption over a rounded tile with the gear number, "C" in orange while the clutch is down, or "—". */
    private fun gear(canvas: Canvas, b: Box, gear: Int?, clutchIn: Boolean) {
        val cap = b.height * 0.2f
        label.color = Tokens.SUBTLE
        label.textSize = cap * 0.8f
        label.textAlign = Paint.Align.CENTER
        val cx = (b.left + b.right) / 2
        canvas.drawText("GEAR", cx, b.top + cap * 0.8f, label)

        val tileTop = b.top + cap * 1.3f
        rect.set(b.left, tileTop, b.right, b.bottom)
        fill.color = Tokens.RAISED
        val corner = b.width * 0.16f
        canvas.drawRoundRect(rect, corner, corner, fill)

        number.color = when {
            clutchIn -> Tokens.ORANGE_TEXT
            gear == null -> Tokens.SUBTLE
            else -> Tokens.TEXT
        }
        number.textSize = minOf(rect.height() * 0.7f, rect.width() * 0.9f)
        number.textAlign = Paint.Align.CENTER
        val text = if (clutchIn) "C" else gear?.toString() ?: "—"
        canvas.drawText(text, cx, rect.centerY() - (number.descent() + number.ascent()) / 2, number)
    }

    private fun bar(canvas: Canvas, b: Box, g: Gauge, shown: Map<String, Double>, suffix: String = "") {
        label.color = CarPalette.label(g.severity, g.stale)
        label.textSize = b.height * 0.32f
        label.textAlign = Paint.Align.LEFT
        val sev = if (g.stale) Severity.NORMAL else g.severity
        canvas.drawText(CarText.gaugeLabel(g.label, sev) + suffix, b.left, b.top + b.height * 0.44f, label)

        number.color = CarPalette.valueText(g.severity, g.stale)
        number.textSize = b.height * 0.46f
        number.textAlign = Paint.Align.RIGHT
        val value = if (g.value == null) g.text else "${g.text} ${g.unit}"
        canvas.drawText(value, b.right, b.top + b.height * 0.48f, number)

        val barH = b.height * 0.13f
        val top = b.top + b.height * 0.64f
        rect.set(b.left, top, b.right, top + barH)
        fill.color = Tokens.HAIRLINE
        canvas.drawRoundRect(rect, barH / 2, barH / 2, fill)
        val f = (shown[g.label] ?: g.fraction.toDouble()).coerceIn(0.0, 1.0).toFloat()
        val color = CarPalette.fill(g.severity, g.stale)
        if (g.value != null && color != null && f > 0.002f) {
            rect.set(b.left, top, b.left + b.width * f, top + barH)
            fill.color = color
            canvas.drawRoundRect(rect, barH / 2, barH / 2, fill)
        }
    }
}
