package dev.lc120.diag.car

import android.graphics.Canvas
import android.graphics.Rect
import android.view.Surface
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import dev.lc120.diag.DiagApp
import dev.lc120.diag.background.BackgroundPainter
import dev.lc120.diag.dashboard.Box
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The navigation surface of one car session, shared by the screens that draw on it (dashboard, A/C).
 * The screen in front sets [painter] when it starts; the surface calls it about 30 times a second,
 * after clearing the frame to the background (the dark colour, or the user's photo, dimmed).
 */
class CarSurface(carContext: CarContext) {

    /** Draws one frame into the given area; gets the milliseconds since the previous frame. */
    fun interface Painter {
        fun paint(canvas: Canvas, area: Box, dtMs: Double)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var surface: Surface? = null
    private var area: Box? = null
    private var width = 0f
    private var height = 0f
    private val store = (carContext.applicationContext as DiagApp).background
    private val background = BackgroundPainter(store)
    private var drawJob: Job? = null

    var painter: Painter? = null
        set(value) {
            field = value
            if (value == null) stop() else start()
        }

    private val callback = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            surface = container.surface
            width = container.width.toFloat()
            height = container.height.toFloat()
            // Remember the car screen, so the phone can say which photo size fits it.
            store.noteCarScreen(container.width, container.height)
            if (area == null) area = Box(0f, 0f, container.width.toFloat(), container.height.toFloat())
            start()
        }

        override fun onVisibleAreaChanged(visibleArea: Rect) {
            // The host takes a whole top band away for the action strip, but the strip is only one button
            // in the top-right corner. Draw from the top: the painters keep the top-right corner free.
            area = Box(visibleArea.left.toFloat(), 0f, visibleArea.right.toFloat(), visibleArea.bottom.toFloat())
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) {
            stop()
            surface = null
        }
    }

    init {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(callback)
    }

    private fun start() {
        if (drawJob?.isActive == true || surface == null || painter == null) return
        drawJob = scope.launch {
            var last = System.nanoTime()
            while (isActive) {
                val now = System.nanoTime()
                frame((now - last) / 1e6)
                last = now
                delay(FRAME_MS)
            }
        }
    }

    private fun stop() {
        drawJob?.cancel()
        drawJob = null
    }

    private fun frame(dtMs: Double) {
        val s = surface ?: return
        val a = area ?: return
        val p = painter ?: return
        if (!s.isValid) return
        val canvas = try {
            s.lockHardwareCanvas()
        } catch (_: Exception) {
            return
        }
        try {
            background.draw(canvas, width, height)
            p.paint(canvas, a, dtMs)
        } finally {
            s.unlockCanvasAndPost(canvas)
        }
    }

    fun close() {
        painter = null
        scope.cancel()
    }

    private companion object {
        const val FRAME_MS = 33L
    }
}
