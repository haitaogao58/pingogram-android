package dev.kyralabs.pingogram.background

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.data.di.Accounts
import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.repository.KeepConnectedRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs "Keep connected" (`foss`, `docs/adr/0003-keep-connected-foreground-service.md`): [KeepConnectedService] runs
 * while the setting is on and an account is logged in, so TDLib's connection stays open in the background. Any account
 * of the device counts (`docs/adr/0031-multiple-accounts.md`): the service keeps the process, in which every account's
 * client runs.
 *
 * - It is started only while the app is in the foreground ([foreground]): Android 12+ refuses to start foreground
 *   services from the background, except for the exemptions [KeepConnectedBootReceiver] uses after a reboot or an
 *   update. Once running, it stays when the app leaves the foreground; that is its purpose.
 * - It stops as soon as the setting is off or nobody is logged in (logging out, here or from another device); stopping
 *   is allowed at any time.
 * - The boot receiver is enabled exactly while the setting is on, so Pingogram starts after a reboot only for users who
 *   asked for it. The setting is on by default (stage 7.4); only an explicitly saved off disables any of this.
 * - The wake-up work ([KeepConnectedWorkControl]) is scheduled while the setting is on and an account may be logged
 *   in, so a process killed despite the service is raised again for a catch-up sync; it is cancelled with the
 *   setting or the last logout.
 *
 * Started once per process by `PingogramApplication`, on the application scope.
 */
@Singleton
class KeepConnectedController internal constructor(
    private val keepConnectedRepository: KeepConnectedRepository,
    /** The device's accounts' login steps together: signed in while one is. */
    private val authSteps: Flow<AuthStep>,
    private val foreground: Flow<Boolean>,
    private val service: KeepConnectedServiceControl,
    private val work: KeepConnectedWorkControl,
    private val scope: CoroutineScope,
) : BackgroundConnection {
    @Inject
    internal constructor(
        keepConnectedRepository: KeepConnectedRepository,
        accounts: Accounts,
        service: AndroidKeepConnectedServiceControl,
        work: AndroidKeepConnectedWorkControl,
        @ApplicationScope scope: CoroutineScope,
    ) : this(
        keepConnectedRepository,
        accounts.combinedAuthSteps(),
        ProcessLifecycleOwner
            .get()
            .lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) },
        service,
        work,
        scope,
    )

    /** Whether the wake-up work is scheduled, as last decided; null until the first decision. */
    private var wakesUp: Boolean? = null

    override fun start() {
        scope.launch {
            combine(
                keepConnectedRepository.keepConnected,
                authSteps.map { it.toSession() }.distinctUntilChanged(),
                foreground.distinctUntilChanged(),
            ) { enabled, session, inForeground -> decide(enabled, session, inForeground) }
                // Only a new decision acts: the app coming and going while it is off stops nothing again.
                .distinctUntilChanged()
                .collect { decision ->
                    service.setStartsAfterBoot(decision.startsAfterBoot)
                    // Only on a change: scheduling writes WorkManager's database, and the app coming and going
                    // makes new decisions with the same wake-up state.
                    if (decision.wakesUp != wakesUp) {
                        wakesUp = decision.wakesUp
                        if (decision.wakesUp) work.schedule() else work.cancel()
                    }
                    when (decision.action) {
                        Action.Stop -> service.stop()
                        Action.Start -> service.start()
                        Action.Keep -> Unit
                    }
                }
        }
    }

    private enum class Session { Unknown, LoggedIn, SignedOut }

    private enum class Action { Start, Stop, Keep }

    /** What the service, the boot receiver and the wake-up work should do now. */
    private data class Decision(
        val startsAfterBoot: Boolean,
        val wakesUp: Boolean,
        val action: Action,
    )

    private fun decide(
        enabled: Boolean,
        session: Session,
        inForeground: Boolean,
    ) = Decision(
        startsAfterBoot = enabled,
        wakesUp = enabled && session != Session.SignedOut,
        action =
            when {
                !enabled || session == Session.SignedOut -> Action.Stop

                session == Session.LoggedIn && inForeground -> Action.Start

                // In the background, or TDLib still starting: it keeps running if it runs, and starts later.
                else -> Action.Keep
            },
    )

    private fun AuthStep.toSession(): Session =
        when (this) {
            AuthStep.Initializing -> Session.Unknown
            AuthStep.Ready -> Session.LoggedIn
            else -> Session.SignedOut
        }
}
