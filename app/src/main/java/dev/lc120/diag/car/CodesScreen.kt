package dev.lc120.diag.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.lc120.diag.DiagApp
import dev.lc120.diag.dtc.CodeText
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Car screen: the engine ECU's trouble codes, read when the screen opens; "Read again" repeats it. Read-only. */
class CodesScreen(carContext: CarContext, private val session: Session) : Screen(carContext) {

    private val app = carContext.applicationContext as DiagApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var reading = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (app.lastDtcReport == null) read()
            }

            override fun onStop(owner: LifecycleOwner) {
                if (session.link.value is LinkState.Ready) session.startPolling(PollMode.DASH)
            }

            override fun onDestroy(owner: LifecycleOwner) = scope.cancel()
        })
    }

    private fun read() {
        if (reading || session.link.value !is LinkState.Ready) return
        reading = true
        invalidate()
        scope.launch {
            // Pause polling so the questions go straight through.
            session.stopPolling()
            session.readTroubleCodes()?.let { app.lastDtcReport = it }
            reading = false
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val header = Header.Builder().setTitle("Trouble codes").setStartHeaderAction(Action.BACK).build()
        val builder = ListTemplate.Builder().setHeader(header)
        if (reading) return builder.setLoading(true).build()

        val again = Action.Builder().setTitle("Read again").setOnClickListener { read() }.build()
        builder.setActionStrip(ActionStrip.Builder().addAction(again).build())

        val items = ItemList.Builder()
        val report = app.lastDtcReport
        val connected = session.link.value is LinkState.Ready
        val lines = CodeText.lines(report, connected, app.dtcDescriptions)
        lines.forEach { (title, text) ->
            val row = Row.Builder().setTitle(title)
            if (text.isNotEmpty()) row.addText(text)
            items.addItem(row.build())
        }
        return builder.setSingleList(items.build()).build()
    }
}
