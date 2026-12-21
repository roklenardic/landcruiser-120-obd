package dev.lc120.diag.demo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.lc120.diag.DiagApp
import dev.lc120.diag.session.PrefsLastDeviceStore

/**
 * Debug build only. Connects the app to a simulated adapter (scripted demo drive) instead of Bluetooth:
 * `adb shell am broadcast -p si.indigo.automotive.lc120.debug -a dev.lc120.diag.DEMO_CONNECT`
 */
class DemoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as DiagApp
        val address = PrefsLastDeviceStore(app).address ?: "00:00:00:00:00:00"
        app.session.connect(SimulatedTarget(address))
    }
}
