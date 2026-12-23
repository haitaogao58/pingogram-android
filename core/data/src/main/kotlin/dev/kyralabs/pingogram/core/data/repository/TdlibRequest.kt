package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.error.toOutcome
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How long a request may wait for TDLib, which queues requests while offline (`docs/PERFORMANCE.md` §3). */
internal val REQUEST_TIMEOUT = 30.seconds

/**
 * How long an authentication request may wait. TDLib gives queries up to 60 seconds (`total_timeout_limit`,
 * td/telegram/net/NetQueryCreator.cpp), waiting out short `FLOOD_WAIT`s and resending by itself before it answers.
 * Giving up earlier would report "no connection" for a request still running, and a retry would send another code
 * (or be refused while the first one runs).
 */
internal val AUTH_REQUEST_TIMEOUT = 90.seconds

/** Sends [function] and maps the answer; no answer within [timeout] fails with [DomainError.Network]. */
internal suspend fun <T : TdApi.Object> TdlibClient.request(
    function: TdApi.Function<T>,
    timeout: Duration = REQUEST_TIMEOUT,
): Outcome<T> = withTimeoutOrNull(timeout) { send(function).toOutcome() } ?: Outcome.Failure(DomainError.Network)

/**
 * Sends [function] once TDLib has opened its database, if the account is signed in; otherwise sends nothing and fails
 * with [DomainError.Unauthorized]. For the main screens' first requests, which compose before TDLib has opened when the
 * app starts from the last known sign-in state (`docs/adr/0050-start-from-the-last-known-sign-in-state.md`): TDLib
 * refuses a request that comes before its parameters. Opening the database is local disk work: this waits for it,
 * never for the connection or the server, so a cold start renders local history while sync runs behind it
 * (stage 7.3). The wait itself is bounded by [timeout] too, so a database that never opens ends in a failure the
 * screen can retry instead of a spinner without a terminal state; [timeout] then counts again from the send.
 */
internal suspend fun <T : TdApi.Object> TdlibClient.requestWhenReady(
    function: TdApi.Function<T>,
    timeout: Duration = REQUEST_TIMEOUT,
): Outcome<T> =
    if (withTimeoutOrNull(timeout) { awaitReady() } == true) {
        request(function, timeout)
    } else {
        Outcome.Failure(DomainError.Unauthorized)
    }

/**
 * Whether this client's account is signed in, as `AuthRepository.awaitLoggedIn` answers for the app. Once TDLib has
 * opened its database the answer comes at once, without suspending; before, it waits for the first step after the
 * opening, for as long as its caller's scope lasts, with no timeout of its own.
 */
internal suspend fun TdlibClient.awaitReady(): Boolean {
    val state = authState.value
    if (!state.isOpening) return state == AuthState.Ready
    return authState.first { !it.isOpening } == AuthState.Ready
}

/** TDLib is starting or opening its database, which it does while it still reports [AuthState.WaitTdlibParameters]. */
private val AuthState.isOpening: Boolean
    get() = this == AuthState.Initializing || this == AuthState.WaitTdlibParameters
