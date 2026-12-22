package dev.kyralabs.pingogram.core.domain.model

import kotlinx.collections.immutable.ImmutableList

/**
 * A media message the user favorited from the viewer (Stage 7.0): the message itself ([messageId] of [chatId]) and
 * the copies of it that favoriting forwarded into Saved Messages ([savedMessageIds] of [savedChatId]), so the star
 * can show its state after a restart and tapping it again can delete exactly those copies. An album favorites as a
 * whole: every message of the album gets an entry naming the same copies, so any of its pages shows the star lit
 * and unfavoriting from any of them removes the whole group.
 */
data class MediaFavorite(
    val chatId: Long,
    val messageId: Long,
    /** The Saved Messages chat the copies live in. */
    val savedChatId: Long,
    /** The forwarded copies, in the order they were forwarded; more than one only for an album. */
    val savedMessageIds: ImmutableList<Long>,
) {
    override fun toString() = "MediaFavorite(chatId=$chatId, messageId=$messageId, copies=${savedMessageIds.size})"
}
