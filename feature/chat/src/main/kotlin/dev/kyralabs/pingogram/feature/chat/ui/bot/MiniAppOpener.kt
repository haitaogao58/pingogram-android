package dev.kyralabs.pingogram.feature.chat.ui.bot

import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.usecase.CheckMiniApp
import dev.kyralabs.pingogram.core.domain.usecase.MiniAppCheck
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import kotlinx.coroutines.flow.first

/**
 * What a bot's Mini App button in chat [chatId] does (`docs/adr/0044-mini-apps.md` point 2): never in a secret chat
 * ([ChatEffect.MiniAppsUnsupported]); elsewhere what the shared [check] answers, as every entry point does: the Mini
 * App screen, titled with the bot's name ([ChatEffect.OpenMiniApp]), which asks before the first open; or a snackbar
 * that Mini Apps are off, with "Settings" ([ChatEffect.MiniAppsOff]), that WebView is too old to run them
 * ([ChatEffect.MiniAppsNeedWebView]), Telegram's reason for a restricted bot ([ChatEffect.MiniAppRestricted]), or the
 * error that kept the bot from being read ([ChatEffect.ShowError]).
 */
internal class MiniAppOpener(
    private val chatId: Long,
    private val check: CheckMiniApp,
    private val chats: ChatRepository,
) {
    /** Bot [botUserId]'s Mini App at [url], opened the way [source] names (`MiniAppRoute.SOURCE_…`). */
    suspend fun open(
        botUserId: Long,
        source: String,
        url: String,
        buttonText: String = "",
    ): ChatEffect {
        if (chats.chat(chatId).first()?.type is ChatType.Secret) return ChatEffect.MiniAppsUnsupported
        return when (val answer = check.check(botUserId)) {
            is MiniAppCheck.Open -> {
                ChatEffect.OpenMiniApp(
                    MiniAppRoute(
                        botUserId = botUserId,
                        chatId = chatId,
                        source = source,
                        url = url,
                        buttonText = buttonText,
                        botName = answer.botName,
                    ),
                )
            }

            MiniAppCheck.MiniAppsOff -> {
                ChatEffect.MiniAppsOff
            }

            MiniAppCheck.NeedsWebView -> {
                ChatEffect.MiniAppsNeedWebView
            }

            is MiniAppCheck.Restricted -> {
                ChatEffect.MiniAppRestricted(answer.reason)
            }

            is MiniAppCheck.Failed -> {
                ChatEffect.ShowError(answer.error, source = "user:mini-app-open")
            }
        }
    }
}
