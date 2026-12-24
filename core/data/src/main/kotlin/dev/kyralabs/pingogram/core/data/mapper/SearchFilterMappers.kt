package dev.kyralabs.pingogram.core.data.mapper

import dev.kyralabs.pingogram.core.domain.model.ChatSearchFilter
import dev.kyralabs.pingogram.core.domain.model.MessageSearchFilter
import org.drinkless.tdlib.TdApi

/** TDLib's filter for [this]; none for every message. */
internal fun MessageSearchFilter.toTdApi(): TdApi.SearchMessagesFilter? =
    when (this) {
        MessageSearchFilter.All -> null
        MessageSearchFilter.PhotoAndVideo -> TdApi.SearchMessagesFilterPhotoAndVideo()
        MessageSearchFilter.Video -> TdApi.SearchMessagesFilterVideo()
        MessageSearchFilter.Url -> TdApi.SearchMessagesFilterUrl()
    }

/** TDLib's filter for [this]; none for chats of every kind. */
internal fun ChatSearchFilter.toTdApi(): TdApi.SearchChatTypeFilter? =
    when (this) {
        ChatSearchFilter.All -> null
        ChatSearchFilter.Channels -> TdApi.SearchChatTypeFilterChannel()
        ChatSearchFilter.Bots -> TdApi.SearchChatTypeFilterBot()
    }
