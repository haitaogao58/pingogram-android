package dev.kyralabs.pingogram.background

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.domain.repository.KeepConnectedRepository
import dev.kyralabs.pingogram.core.notifications.NotificationIntents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.notifications.R as NotificationsR

/**
 * "Keep connected" (`foss`, `docs/adr/0003-keep-connected-foreground-service.md`): a foreground service that does
 * nothing but keep Pingogram's process running, so TDLib's connection stays open and its notification engine
 * (`NotificationRenderer`) shows new messages at once while the app is in the background. TDLib itself starts with the
 * process, in `PingogramApplication`.
 *
 * - Type `specialUse` (Android 14+), with its subtype explained in the manifest: none of the other types covers a
 *   persistent messaging connection, and `dataSync` is limited to 6 hours a day from Android 15.
 * - Its ongoing notification sits in the low-importance "Connection" channel (Android raises a foreground service's
 *   minimum-importance notification to low anyway): silent, no badge. Tapping it opens the app; "Turn off" turns the
 *   setting off ([ACTION_TURN_OFF]), which stops the service.
 * - Sticky: Android starts it again after killing the process for memory. If Android 12+ then refuses the foreground
 *   start (`ForegroundServiceStartNotAllowedException`), it stops, and starts again the next time the app is in the
 *   foreground ([KeepConnectedController]) or at the next wake-up ([KeepConnectedWorker]).
 * - Swiping the task away ([onTaskRemoved]) does not stop it (`android:stopWithTask="false"`): where the maker kills
 *   the process anyway, a restart alarm and an expedited wake-up raise the process again, and TDLib syncs and
 *   notifies from there. A force-stop still ends everything until the user opens the app; no app can outlive that,
 *   and the battery/autostart guidance in Settings is what keeps a swipe from becoming one.
 * - One process only, deliberately (stage 7.4 audit): a `:sync` process would run `PingogramApplication` again —
 *   there is no process guard — starting a second TDLib client on the same database directory, a second
 *   notification renderer and a second (non-multi-process) settings DataStore. That risks a locked or corrupted
 *   message database for no gain, so the connection, the database and the notifications all stay in the app's one
 *   process, kept alive by this service and the wake-ups under it.
 */
class KeepConnectedService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_TURN_OFF) {
            turnOff()
            return START_NOT_STICKY
        }
        return try {
            startInForeground()
            stopIfTurnedOff(startId)
            START_STICKY
        } catch (refused: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (Android 12+): started from the background without exemption.
            Log.w(TAG, "Keep connected refused in the foreground: ${refused.javaClass.simpleName}")
            stopSelf(startId)
            START_NOT_STICKY
        }
    }

    /**
     * The task was swiped away. The service keeps running where Android lets it; where the maker kills the process
     * with the task, the alarm asks for the service again in [RESTART_DELAY_MILLIS] and the expedited wake-up
     * ([KeepConnectedWorkControl.scheduleAfterTaskRemoved]) starts the process for a catch-up sync. Both are
     * no-ops in effect if the process survived: the service is already in the foreground. Only a running service
     * gets this call, and a running service means the setting is on, so a user who turned it off is never
     * resurrected; [stopIfTurnedOff] covers turning it off in the seconds before the alarm fires.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        scheduleRestart()
        entryPoint().keepConnectedWork().scheduleAfterTaskRemoved()
    }

    private fun scheduleRestart() {
        val restart =
            PendingIntent.getForegroundService(
                this,
                RESTART_REQUEST_CODE,
                Intent(this, KeepConnectedService::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + RESTART_DELAY_MILLIS,
            restart,
        )
    }

    /**
     * A restart (sticky, alarm, boot) that lands after the user turned the setting off stops again at once instead
     * of running until the controller's next decision. Checked after [startInForeground], which Android wants
     * within seconds of a foreground start, on the application scope.
     */
    private fun stopIfTurnedOff(startId: Int) {
        val entryPoint = entryPoint()
        entryPoint.applicationScope().launch {
            if (!entryPoint.keepConnectedRepository().keepConnected.first()) stopSelf(startId)
        }
    }

    private fun entryPoint(): KeepConnectedEntryPoint =
        EntryPointAccessors.fromApplication(applicationContext, KeepConnectedEntryPoint::class.java)

    private fun startInForeground() {
        createChannel(this)
        val notification = notification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            // Before Android 14 the type comes from the manifest.
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /** Saves the setting as off, on the application scope; the controller then stops the service, and so does this. */
    private fun turnOff() {
        val entryPoint = entryPoint()
        entryPoint.applicationScope().launch { entryPoint.keepConnectedRepository().setKeepConnected(false) }
        stopSelf()
    }

    /** What the service takes from the app's graph; it is no Hilt entry point itself, so tests can start it bare. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface KeepConnectedEntryPoint {
        fun keepConnectedRepository(): KeepConnectedRepository

        fun keepConnectedWork(): AndroidKeepConnectedWorkControl

        @ApplicationScope
        fun applicationScope(): CoroutineScope
    }

    internal companion object {
        /** The id of the service's notification; TDLib's notification groups use tags of their own. */
        const val NOTIFICATION_ID = 1

        /** The "Connection" channel's id; kept forever, as Android keeps a channel's settings by id. */
        const val CHANNEL_ID = "connection"

        /** The notification's "Turn off". */
        const val ACTION_TURN_OFF = "dev.kyralabs.pingogram.action.KEEP_CONNECTED_OFF"

        private const val TAG = "KeepConnected"

        /** How long after a swipe from Recents the restart alarm asks for the service again. */
        private const val RESTART_DELAY_MILLIS = 2_000L

        /** The restart alarm's pending intent, apart from the notification's "Turn off" (request code 0). */
        private const val RESTART_REQUEST_CODE = 1

        /** Creates the "Connection" channel, or renames it after a language change; never changes what the user set. */
        fun createChannel(context: Context) {
            val channel =
                NotificationChannelCompat
                    .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(context.getString(R.string.keep_connected_channel))
                    .setDescription(context.getString(R.string.keep_connected_channel_description))
                    .setShowBadge(false)
                    .build()
            NotificationManagerCompat.from(context).createNotificationChannel(channel)
        }

        fun notification(context: Context): Notification {
            val turnOff =
                PendingIntent.getService(
                    context,
                    0,
                    Intent(context, KeepConnectedService::class.java).setAction(ACTION_TURN_OFF),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            return NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(NotificationsR.drawable.ic_notification)
                .setColor(ContextCompat.getColor(context, NotificationsR.color.notification_accent))
                .setContentTitle(context.getString(R.string.keep_connected_notification_title))
                .setContentText(context.getString(R.string.keep_connected_notification_text))
                .setContentIntent(NotificationIntents.openAppPendingIntent(context))
                .addAction(0, context.getString(R.string.keep_connected_turn_off), turnOff)
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }
    }
}
