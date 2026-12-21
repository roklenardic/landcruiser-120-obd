package dev.lc120.diag

import android.app.Application
import dev.lc120.diag.record.DriveStore
import dev.lc120.diag.record.PrefsRecordSettings
import dev.lc120.diag.record.Recorder
import dev.lc120.diag.session.LinkService
import dev.lc120.diag.session.PrefsLastDeviceStore
import dev.lc120.diag.session.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import dev.lc120.diag.dashboard.DashboardModel
import dev.lc120.diag.dashboard.TrendHistory
import dev.lc120.diag.ac.AcHistory
import dev.lc120.diag.background.BackgroundStore
import dev.lc120.diag.dtc.Dtc
import dev.lc120.diag.dtc.DtcDescriptions
import java.io.File

class DiagApp : Application() {
    lateinit var session: Session
        private set
    lateinit var recorder: Recorder
        private set
    lateinit var recordSettings: PrefsRecordSettings
        private set

    /** The last minute of each dashboard value, for the phone's trend lines. */
    val trends = TrendHistory()

    /** Trouble-code descriptions (empty when the build has no description list). */
    val dtcDescriptions by lazy { DtcDescriptions.load(this) }

    /** The last trouble-code read, shared by the phone tab and the car screen. */
    @Volatile var lastDtcReport: Dtc.Report? = null

    /** The car-screen background photo and its settings. */
    val background by lazy { BackgroundStore(this) }
    val carPrefs by lazy { dev.lc120.diag.car.CarPrefs(this) }

    /** The last 10 minutes of the status blocks and A/C-related values, for the car's A/C screen. */
    val ac = AcHistory()

    override fun onCreate() {
        super.onCreate()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        session = Session(scope, File(filesDir, "logs"), PrefsLastDeviceStore(this))
        recordSettings = PrefsRecordSettings(this)
        recorder = Recorder(scope, session, DriveStore(File(filesDir, "recordings")), recordSettings)
        scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val d = DashboardModel.build(session.readings.value, now)
                for (g in d.all) {
                    trends.add(g.label, if (g.stale) null else g.value, now)
                }
                ac.sample(session.readings.value, now)
                delay(500)
            }
        }
        scope.launch {
            // Only on a change of kind (Disconnected → Busy), not on every init step.
            combine(session.link, recorder.state) { link, rec -> link::class to rec::class }
                .distinctUntilChanged()
                .collect { LinkService.startIfNeeded(this@DiagApp, session.link.value, recorder.state.value) }
        }
    }
}
