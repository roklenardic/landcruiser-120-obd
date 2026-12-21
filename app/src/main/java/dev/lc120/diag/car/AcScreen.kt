package dev.lc120.diag.car

import android.graphics.Canvas
import android.graphics.Typeface
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.lc120.diag.R
import dev.lc120.diag.ac.AcHistory
import dev.lc120.diag.ac.AcRenderer
import dev.lc120.diag.dashboard.Box
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.Session

/**
 * A/C screen: the last 5 minutes as moving graphs, one on/off lane per status bit that changed
 * (the compressor bit is not identified yet) and rpm, load and battery voltage below.
 */
class AcScreen(
    carContext: CarContext,
    private val session: Session,
    private val surface: CarSurface,
    private val ac: AcHistory,
) : Screen(carContext) {

    private val renderer = AcRenderer(
        textFace = carFont(carContext, R.font.inter_regular, Typeface.DEFAULT),
        monoFace = carFont(carContext, R.font.jetbrains_mono_regular, Typeface.MONOSPACE),
    )
    private val painter = CarSurface.Painter { canvas: Canvas, area: Box, _ ->
        renderer.draw(canvas, area, ac, System.currentTimeMillis(), session.link.value is LinkState.Ready)
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (session.link.value is LinkState.Ready) session.startPolling(PollMode.AC)
                surface.painter = painter
            }

            override fun onStop(owner: LifecycleOwner) {
                if (surface.painter === painter) surface.painter = null
            }
        })
    }

    override fun onGetTemplate(): Template {
        val back = Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_arrow_back)).build())
            .setOnClickListener { screenManager.pop() }
            .build()
        return NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(back).build())
            .build()
    }
}
