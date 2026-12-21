package dev.lc120.diag.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.Session
import dev.lc120.diag.toyota.Pids
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Test screen in the car: every live value with its raw bytes, refreshed once a second. */
class DetailsScreen(carContext: CarContext, private val session: Session) : Screen(carContext) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var refresh: Job? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (session.link.value is LinkState.Ready) session.startPolling(PollMode.DETAILS)
                refresh = scope.launch {
                    while (isActive) {
                        delay(1_000)
                        invalidate()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                refresh?.cancel()
                if (session.link.value is LinkState.Ready) session.startPolling(PollMode.DASH)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val readings = session.readings.value
        val now = System.currentTimeMillis()
        val items = ItemList.Builder()
        for (pid in Pids.LIVE) {
            val line = CarText.detail(pid, readings[pid.id], now)
            items.addItem(
                Row.Builder()
                    .setTitle(pid.name + if (pid.verified) "" else " ❓")
                    .addText(line)
                    .build(),
            )
        }
        return ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle("Details").setStartHeaderAction(Action.BACK).build())
            .setSingleList(items.build())
            .build()
    }
}
