package dev.lc120.diag.background

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import dev.lc120.diag.theme.Tokens

/** Clears a car frame: the dark surface colour, or the photo, centre-cropped and dimmed. */
class BackgroundPainter(private val store: BackgroundStore) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = RectF()

    fun draw(canvas: Canvas, width: Float, height: Float) {
        canvas.drawColor(Tokens.SURFACE)
        val bitmap = store.bitmap() ?: return
        val c = BackgroundFit.crop(bitmap.width, bitmap.height, width, height)
        src.set(c[0], c[1], c[2], c[3])
        dst.set(0f, 0f, width, height)
        canvas.drawBitmap(bitmap, src, dst, paint)
        canvas.drawColor(withAlpha(Tokens.SURFACE, store.state.value.dim))
    }

    companion object {
        /** [color] with its alpha set to [opacity] (0..1). */
        fun withAlpha(color: Int, opacity: Float): Int =
            (color and 0x00FFFFFF) or ((opacity.coerceIn(0f, 1f) * 255).toInt() shl 24)
    }
}
