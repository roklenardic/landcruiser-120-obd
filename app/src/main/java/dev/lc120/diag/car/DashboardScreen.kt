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
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.lc120.diag.R
import dev.lc120.diag.ac.AcHistory
import dev.lc120.diag.dashboard.Box
import dev.lc120.diag.dashboard.DashboardModel
import dev.lc120.diag.dashboard.Gear
import dev.lc120.diag.dashboard.GearHold
import dev.lc120.diag.dashboard.DashboardRenderer
import dev.lc120.diag.dashboard.Smoother
import dev.lc120.diag.record.RecState
import dev.lc120.diag.record.Recorder
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.Session
import dev.lc120.diag.theme.Tokens

/**
 * The main car screen: layout A drawn on the navigation surface, with one ⋮ button that opens
 * [MenuScreen] (Connect/Disconnect, Rec/Stop rec, Mark, A/C, Details). Never starts navigation, so Maps
 * guidance is untouched.
 */
class DashboardScreen(
    carContext: CarContext,
    private val session: Session,
    private val recorder: Recorder,
    private val surface: CarSurface,
    private val ac: AcHistory,
) : Screen(carContext) {

    private val renderer = DashboardRenderer(
        textFace = carFont(carContext, R.font.inter_regular, Typeface.DEFAULT),
        monoFace = carFont(carContext, R.font.jetbrains_mono_regular, Typeface.MONOSPACE),
        monoBoldFace = carFont(carContext, R.font.jetbrains_mono_bold, Typeface.DEFAULT_BOLD),
    )
    private val smoother = Smoother()
    private val shown = mutableMapOf<String, Double>()
    private val painter = CarSurface.Painter(::drawFrame)

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (session.link.value is LinkState.Ready) session.startPolling(PollMode.DASH)
                surface.painter = painter
            }

            override fun onStop(owner: LifecycleOwner) {
                if (surface.painter === painter) surface.painter = null
            }
        })
    }

    override fun onGetTemplate(): Template {
        // One ⋮ button instead of four text buttons, so the strip covers only the top-right corner.
        val menu = Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_more_vert)).build())
            .setOnClickListener { screenManager.push(MenuScreen(carContext, session, recorder, surface, ac)) }
            .build()
        return NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(menu).build())
            .build()
    }

    private val gearHold = GearHold()

    private fun drawFrame(canvas: Canvas, area: Box, dtMs: Double) {
        val now = System.currentTimeMillis()
        val built = DashboardModel.build(session.readings.value, now)
        val standing = (built.speedKmh ?: 0.0) < Gear.MIN_SPEED_KMH
        val dash = built.copy(gear = gearHold.step(built.gear, standing, now))
        for (g in dash.all) {
            val target = if (g.value == null) 0.0 else g.fraction.toDouble()
            shown[g.label] = smoother.step(shown[g.label] ?: target, target, dtMs)
        }
        val (status, color) = statusLine(session.link.value)
        val rec = (recorder.state.value as? RecState.Recording)?.let { CarText.elapsed(System.currentTimeMillis() - it.startMs) }
        renderer.draw(canvas, area, dash, shown, status, color, rec)
    }

    private fun statusLine(link: LinkState): Pair<String, Int> {
        val reconnecting = recorder.state.value is RecState.Recording && link is LinkState.Failed
        return CarText.status(link, reconnecting) to (if (reconnecting) Tokens.WARN_FG else CarPalette.status(link))
    }
}

/** A bundled font, or [fallback] when it cannot be loaded. */
fun carFont(context: CarContext, id: Int, fallback: Typeface): Typeface =
    runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: fallback
