package dev.lc120.diag.session

import android.content.Context

/** The dongle the user last connected to successfully, so the car screen can reconnect to it. */
interface LastDeviceStore {
    var address: String?
}

class PrefsLastDeviceStore(context: Context) : LastDeviceStore {
    private val prefs = context.getSharedPreferences("link", Context.MODE_PRIVATE)

    override var address: String?
        get() = prefs.getString(KEY, null)
        set(value) = prefs.edit().putString(KEY, value).apply()

    private companion object {
        const val KEY = "last_address"
    }
}
