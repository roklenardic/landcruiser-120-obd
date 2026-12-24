package dev.lc120.diag.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import dev.lc120.diag.R
import dev.lc120.diag.dashboard.DashboardModel
import androidx.lifecycle.LifecycleOwner
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.PollPlans
import dev.lc120.diag.session.Session
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
import dev.lc120.diag.toyota.ValueHelp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Every live value with its raw bytes, refreshed once a second. Tap a row (ⓘ) for what the value means and its
 * normal readings.
 */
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

    private val info = CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_info)).build()

    override fun onGetTemplate(): Template {
        val readings = session.readings.value
        val now = System.currentTimeMillis()
        val items = ItemList.Builder()
        for (pid in Pids.LIVE) {
            val line = CarText.detail(pid, readings[pid.id], now, staleMs(pid))
            val row = Row.Builder()
                .setTitle(pid.name + if (pid.verified) "" else " ❓")
                .addText(line)
            ValueHelp.forPid(pid)?.let { help ->
                row.setImage(info, Row.IMAGE_TYPE_ICON)
                row.setOnClickListener { screenManager.push(HelpScreen(carContext, pid, help)) }
            }
            items.addItem(row.build())
        }
        return ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle("Details").setStartHeaderAction(Action.BACK).build())
            .setSingleList(items.build())
            .build()
    }

    companion object {
        /**
         * How old a value may be before its row shows "—": the slow values take turns, so each comes round only
         * every few seconds. Twice its expected period, at least the dashboard's limit.
         */
        fun staleMs(pid: Pid): Long {
            val period = PollPlans.DETAILS.periodSeconds(pid) ?: return DashboardModel.STALE_MS
            return maxOf(DashboardModel.STALE_MS, (2 * period * 1000).toLong())
        }
    }
}
