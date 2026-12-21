package dev.lc120.diag.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import dev.lc120.diag.DiagApp
import dev.lc120.diag.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import dev.lc120.diag.record.RecState

/**
 * Keeps the process alive while the dongle link is up (phone screen off, app in background),
 * with a notification that shows the link status and offers Disconnect.
 *
 * The service watches the link itself and stops itself, always after startForeground(): stopping it
 * from outside before it reached startForeground() would crash the app on Android 12+.
 */
class LinkService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as DiagApp
        val session = app.session
        val recorder = app.recorder
        startForeground(
            NOTIFICATION_ID,
            notification(session.link.value, recorder.state.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        if (intent?.action == ACTION_DISCONNECT) session.disconnect()
        if (!watching) {
            watching = true
            scope.launch {
                combine(session.link, recorder.state) { link, rec -> link to rec }.collect { (link, rec) ->
                    if (shouldRun(link, rec)) {
                        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(link, rec))
                    } else {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun statusText(link: LinkState) = when (link) {
        is LinkState.Ready -> "Connected: ${link.device}"
        is LinkState.Busy -> link.step
        is LinkState.Failed -> "Dongle lost, reconnecting…"
        LinkState.Disconnected -> "Disconnecting…"
    }

    private fun notification(link: LinkState, rec: RecState): Notification {
        val text = statusText(link)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Dongle link", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnect = PendingIntent.getService(
            this, 1, Intent(this, LinkService::class.java).setAction(ACTION_DISCONNECT), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(this, CHANNEL)
        if (rec is RecState.Recording) {
            // The platform chronometer shows the elapsed time without a notification update every second.
            builder.setContentTitle("Recording").setUsesChronometer(true).setWhen(rec.startMs).setShowWhen(true)
        } else {
            builder.setContentTitle("LC120 Diag")
        }
        return builder
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Disconnect", disconnect).build())
            .build()
    }

    companion object {
        private const val TAG = "LinkService"
        private const val CHANNEL = "link"
        private const val NOTIFICATION_ID = 1
        const val ACTION_DISCONNECT = "dev.lc120.diag.DISCONNECT"

        /** Runs while the dongle link is up or a drive is being recorded (also during a dropout). */
        fun shouldRun(link: LinkState, rec: RecState): Boolean =
            link is LinkState.Busy || link is LinkState.Ready || rec is RecState.Recording

        /** Start the service when a link or a recording starts; it stops itself when both have ended. */
        fun startIfNeeded(context: Context, link: LinkState, rec: RecState) {
            if (!shouldRun(link, rec)) return
            try {
                context.startForegroundService(Intent(context, LinkService::class.java))
            } catch (e: Exception) {
                // Android may refuse a start from the background; the link still works while
                // the car screen or the phone app keeps the process alive.
                Log.w(TAG, "could not start foreground service", e)
            }
        }
    }
}
