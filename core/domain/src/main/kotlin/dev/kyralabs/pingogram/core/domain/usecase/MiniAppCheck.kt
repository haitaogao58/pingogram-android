package dev.kyralabs.pingogram.core.domain.usecase

import dev.kyralabs.pingogram.core.common.result.DomainError

/** What a tap on a bot's Mini App leads to ([CheckMiniApp]): its screen ([Open]), or why not ([Refusal]). */
sealed interface MiniAppCheck {
    /** The Mini App opens, its screen titled with the bot's name, [botName]. */
    data class Open(
        val botName: String,
    ) : MiniAppCheck

    /** Why it does not open, which a snackbar says; nothing opens. */
    sealed interface Refusal : MiniAppCheck

    /** Settings' "Mini Apps" was turned off (on by default since Stage 7.3). */
    data object MiniAppsOff : Refusal

    /** Android System WebView is too old to run Mini Apps (`docs/adr/0044-mini-apps.md` point 5). */
    data object NeedsWebView : Refusal

    /** The bot is restricted for the user, for Telegram's [reason]. */
    data class Restricted(
        val reason: String,
    ) : Refusal

    /** The bot could not be read, as without a network: [error]. */
    data class Failed(
        val error: DomainError,
    ) : Refusal
}
