package dev.lc120.diag.background

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Size and crop rules for the car-screen background photo. Plain maths, no Android types. */
object BackgroundFit {

    /** What to suggest before the app has seen a car screen. */
    const val DEFAULT_W = 1920
    const val DEFAULT_H = 1080

    /** Dimming of the photo, as the opacity of the dark layer over it. */
    const val DIM_MIN = 0.40f
    const val DIM_MAX = 0.85f
    const val DIM_DEFAULT = 0.70f

    /** "5:3" for small whole ratios, otherwise "2.35:1". */
    fun ratio(w: Int, h: Int): String {
        if (w <= 0 || h <= 0) return "?"
        val g = gcd(w, h)
        val a = w / g
        val b = h / g
        return if (a <= 21 && b <= 21) "$a:$b" else String.format(Locale.US, "%.2f:1", w.toFloat() / h)
    }

    /** The part of a [imgW]×[imgH] photo that fills a [dstW]×[dstH] screen: centred, no stretching. */
    fun crop(imgW: Int, imgH: Int, dstW: Float, dstH: Float): IntArray {
        if (imgW <= 0 || imgH <= 0 || dstW <= 0f || dstH <= 0f) return intArrayOf(0, 0, imgW, imgH)
        val dst = dstW / dstH
        val img = imgW.toFloat() / imgH
        return if (img > dst) {
            val w = (imgH * dst).roundToInt().coerceIn(1, imgW)
            val left = (imgW - w) / 2
            intArrayOf(left, 0, left + w, imgH)
        } else {
            val h = (imgW / dst).roundToInt().coerceIn(1, imgH)
            val top = (imgH - h) / 2
            intArrayOf(0, top, imgW, top + h)
        }
    }

    /** How far to shrink a photo before storing it: it must still cover [minW]×[minH]. Never enlarges. */
    fun storeScale(imgW: Int, imgH: Int, minW: Int, minH: Int): Float {
        if (imgW <= 0 || imgH <= 0) return 1f
        return maxOf(minW.toFloat() / imgW, minH.toFloat() / imgH).coerceAtMost(1f)
    }

    enum class Issue { TOO_SMALL, CROPPED }

    /**
     * Problems of a [imgW]×[imgH] photo on a [carW]×[carH] screen: blurry when it must be enlarged by more
     * than a quarter; [Issue.CROPPED] when more than a third of the photo is cut off.
     */
    fun issues(imgW: Int, imgH: Int, carW: Int, carH: Int): Set<Issue> {
        if (imgW <= 0 || imgH <= 0 || carW <= 0 || carH <= 0) return emptySet()
        val out = mutableSetOf<Issue>()
        val c = crop(imgW, imgH, carW.toFloat(), carH.toFloat())
        val cropW = c[2] - c[0]
        if (carW.toFloat() / cropW > 1.25f) out += Issue.TOO_SMALL
        val kept = (cropW.toFloat() * (c[3] - c[1])) / (imgW.toFloat() * imgH)
        if (kept < 0.67f) out += Issue.CROPPED
        return out
    }

    /** The advice line for the phone: the car screen's size and shape, or a default before the first drive. */
    fun advice(carW: Int, carH: Int): String =
        if (carW > 0 && carH > 0) {
            "Your car screen is $carW × $carH px (${ratio(carW, carH)}). " +
                "Best: a landscape photo of at least $carW × $carH in the same ${ratio(carW, carH)} shape. " +
                "Bigger is fine, it is scaled down."
        } else {
            "Open the app in Android Auto once and its screen size will show here. " +
                "Until then: a landscape photo of at least $DEFAULT_W × $DEFAULT_H."
        }

    fun issueText(issues: Set<Issue>, imgW: Int, imgH: Int): String? {
        if (issues.isEmpty()) return null
        val parts = mutableListOf<String>()
        if (Issue.TOO_SMALL in issues) parts += "it is small ($imgW × $imgH) and will look soft"
        if (Issue.CROPPED in issues) parts += "its shape (${ratio(imgW, imgH)}) differs, so the edges are cut off"
        return "This photo works, but " + parts.joinToString(" and ") + "."
    }

    fun dimOk(dim: Float): Float = if (dim.isNaN()) DIM_DEFAULT else dim.coerceIn(DIM_MIN, DIM_MAX)

    private fun gcd(a: Int, b: Int): Int = if (b == 0) abs(a) else gcd(b, a % b)
}
