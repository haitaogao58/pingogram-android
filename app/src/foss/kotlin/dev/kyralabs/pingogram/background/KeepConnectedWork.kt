package dev.kyralabs.pingogram.background

import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.domain.repository.KeepConnectedRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import dev.kyralabs.pingogram.core.notifications.R as NotificationsR

/**
 * The safety net under "Keep connected" (stage 7.4): WorkManager work that wakes Pingogram's one process again if
 * Android or the maker's battery manager killed it anyway (a swipe from Recents on some makers kills even a
 * foreground service). Starting the process is the point: `PingogramApplication` starts TDLib and the notification
 * renderer with it, so the worker only has to hold the process open while TDLib catches up, then messages are in the
 * local database and notified as usual. It never runs a second TDLib: there is no second process (see
 * [KeepConnectedService]).
 *
 * - Periodic work (the platform's 15-minute minimum, only with a network) bounds how long a killed process stays
 *   dead while the setting is on. WorkManager keeps it across reboots and updates; a force-stop cancels it, as it
 *   cancels everything, until the user opens the app again.
 * - One expedited run right after the task is swiped away ([KeepConnectedService.onTaskRemoved]) covers the common
 *   case without waiting for the period.
 */
internal interface KeepConnectedWorkControl {
    /** Keeps the periodic wake-up scheduled; called while the setting is on and an account may be logged in. */
    fun schedule()

    /** Cancels every wake-up; called when the setting goes off or the last account signs out. */
    fun cancel()

    /** One wake-up as soon as the platform allows, after the task was swiped away. */
    fun scheduleAfterTaskRemoved()
}

/**
 * [KeepConnectedWorkControl] on WorkManager. Public, unlike the interface, because the service's Hilt entry point
 * ([KeepConnectedService.KeepConnectedEntryPoint]) hands it out.
 */
class AndroidKeepConnectedWorkControl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : KeepConnectedWorkControl {
        override fun schedule() {
            val request =
                PeriodicWorkRequestBuilder<KeepConnectedWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
                    .setInitialDelay(PERIOD_MINUTES, TimeUnit.MINUTES)
                    .setConstraints(networkConstraint())
                    .build()
            // UPDATE keeps the first enqueue's clock, so every app start does not push the wake-up 15 minutes out.
            workManager()?.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        override fun cancel() {
            workManager()?.let { manager ->
                manager.cancelUniqueWork(PERIODIC_WORK)
                manager.cancelUniqueWork(TASK_REMOVED_WORK)
            }
        }

        override fun scheduleAfterTaskRemoved() {
            val request =
                OneTimeWorkRequestBuilder<KeepConnectedWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setConstraints(networkConstraint())
                    .build()
            workManager()?.enqueueUniqueWork(TASK_REMOVED_WORK, ExistingWorkPolicy.KEEP, request)
        }

        private fun networkConstraint(): Constraints =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /**
         * WorkManager, or null where it is not initialized (a test application without the app's
         * `Configuration.Provider`): the wake-up is a safety net, never a reason to crash the process it protects.
         */
        private fun workManager(): WorkManager? =
            try {
                WorkManager.getInstance(context)
            } catch (notInitialized: IllegalStateException) {
                Log.w(TAG, "Keep connected wake-up not scheduled: ${notInitialized.javaClass.simpleName}")
                null
            }
    }

/**
 * One wake-up: if the setting is still on, tries to raise the foreground service again (Android 12+ may refuse from
 * the background; the refusal is logged, not fatal) and holds the process for [CATCH_UP_MILLIS] while TDLib, started
 * with the process, syncs and notifies. Always succeeds: a failure would retry with backoff and wake the phone for
 * nothing, and the periodic work is the retry.
 */
@HiltWorker
class KeepConnectedWorker
    @AssistedInject
    internal constructor(
        @Assisted context: Context,
        @Assisted parameters: WorkerParameters,
        private val keepConnectedRepository: KeepConnectedRepository,
    ) : CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result {
            if (!keepConnectedRepository.keepConnected.first()) return Result.success()
            startKeepConnectedService(applicationContext)
            delay(CATCH_UP_MILLIS)
            return Result.success()
        }

        /** Before Android 12 expedited work runs as a foreground service; its silent notice, apart from the
         * service's own. */
        override suspend fun getForegroundInfo(): ForegroundInfo {
            KeepConnectedService.createChannel(applicationContext)
            val notification =
                NotificationCompat
                    .Builder(applicationContext, KeepConnectedService.CHANNEL_ID)
                    .setSmallIcon(NotificationsR.drawable.ic_notification)
                    .setContentTitle(applicationContext.getString(R.string.keep_connected_notification_title))
                    .setSilent(true)
                    .build()
            return ForegroundInfo(FOREGROUND_ID, notification)
        }

        internal companion object {
            /** The id of the expedited run's notification; the service's is [KeepConnectedService.NOTIFICATION_ID]. */
            const val FOREGROUND_ID = 3

            /** How long one wake-up holds the process for TDLib to catch up. */
            const val CATCH_UP_MILLIS = 25_000L
        }
    }

private const val TAG = "KeepConnected"

/** The unique periodic wake-up's name. */
private const val PERIODIC_WORK = "keep_connected_periodic"

/** The unique wake-up after a swipe from Recents. */
private const val TASK_REMOVED_WORK = "keep_connected_task_removed"

/** WorkManager's shortest period; also the first run's delay, so a start does not wake itself at once. */
private const val PERIOD_MINUTES = 15L
