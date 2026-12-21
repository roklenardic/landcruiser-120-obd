package dev.lc120.diag.car

import android.content.Context

/** Car-screen behaviour set on the phone (Car tab). */
class CarPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("car", Context.MODE_PRIVATE)

    /** Connect to the last used adapter as soon as the app opens in Android Auto. On by default. */
    var autoConnect: Boolean
        get() = prefs.getBoolean("auto_connect", true)
        set(value) = prefs.edit().putBoolean("auto_connect", value).apply()
}
