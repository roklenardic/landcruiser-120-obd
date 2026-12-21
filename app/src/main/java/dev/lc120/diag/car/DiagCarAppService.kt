package dev.lc120.diag.car

import android.bluetooth.BluetoothManager
import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.SessionInfo
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.lc120.diag.DiagApp
import androidx.car.app.Session as CarSession

/** Entry point for Android Auto. Declared as a navigation app to get a drawing surface. */
class DiagCarAppService : CarAppService() {

    // Personal, sideloaded app: accept any Android Auto host (DHU, phone projection).
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(sessionInfo: SessionInfo): CarSession = DiagCarSession()
}

class DiagCarSession : CarSession() {
    override fun onCreateScreen(intent: Intent): Screen {
        val app = carContext.applicationContext as DiagApp
        val session = app.session
        val recorder = app.recorder
        val surface = CarSurface(carContext)
        recorder.onCarSessionStarted()
        // Connect to the last used adapter without a tap (phone Car tab: "Connect automatically").
        if (app.carPrefs.autoConnect && session.hasLastDevice) {
            val adapter = carContext.getSystemService(BluetoothManager::class.java)?.adapter
            session.autoConnect { session.connectLast(adapter) }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                surface.close()
                // Ignition off or cable out: first end a recording this car session saw ("Car disconnected"),
                // then a link that the car started.
                recorder.onCarSessionEnded()
                session.onCarSessionEnded()
            }
        })
        return DashboardScreen(carContext, session, recorder, surface, app.ac)
    }
}
