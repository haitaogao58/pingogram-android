package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier

/**
 * What the Chats tab's header gets from the app shell (`docs/DESIGN_SYSTEM.md` §6 "Chat list top bar"; owner decision
 * 2026-11-06), beside the title:
 *
 * - **Search**: the search button opens global search ([openSearch]) and grows into it with [search]'s container
 *   transform; it is away while search shows ([isSearchOpen]).
 * - **Account**: the signed-in user's avatar opens the Settings tab ([openAccount]); [accountMenu] wraps it with the
 *   Settings tab's account menu, which a long press opens (`docs/adr/0031-multiple-accounts.md`), given the modifier
 *   to put on the avatar. Without several accounts it hands the avatar no modifier.
 * - **Catch-up**: the status line's chip opens Catch-up ([openCatchUp], owner decision 2026-11-15).
 * - **Mentions & replies**: its button opens the page of messages that mention the user or reply to them
 *   ([openMentions], `REQUIREMENTS.md` FR-X1).
 * - **Drafts**: its button, while a chat has a draft, opens the page of unsent messages ([openDrafts],
 *   `REQUIREMENTS.md` FR-X16).
 * - **Unanswered**: its button, while a private chat waits for an answer, opens their page ([openUnanswered],
 *   `REQUIREMENTS.md` FR-X22).
 * - **Downloads**: its button, while a download the user started runs and briefly after, opens the Downloads page
 *   ([openDownloads], `REQUIREMENTS.md` "Downloads").
 * - **Focus**: the Focus switcher's "Manage" opens Settings → Focus ([openFocus], board 31).
 * - **Restore**: the restore card above the list opens Backup & restore restoring a backup ([openBackup], by its
 *   document URI; `docs/adr/0039-local-backup-and-restore.md`).
 * - **Video feed**: its button opens the video feed ([openVideoFeed], Stage 7.8 刷视频), always there.
 */
@Stable
class ChatListHeaderActions(
    val search: GlobalSearchState,
    private val searchOpen: State<Boolean>,
    val openSearch: () -> Unit,
    val openAccount: () -> Unit,
    /** "New chat" from the header's pencil button (stage 1: merged into the header row). */
    val openNewChat: () -> Unit = {},
    val accountMenu: @Composable (content: @Composable (Modifier) -> Unit) -> Unit = { content -> content(Modifier) },
    val openCatchUp: () -> Unit = {},
    val openMentions: () -> Unit = {},
    val openDrafts: () -> Unit = {},
    val openUnanswered: () -> Unit = {},
    val openDownloads: () -> Unit = {},
    val openFocus: () -> Unit = {},
    val openBackup: (document: String) -> Unit = {},
    /** "刷视频" from the header's play button (Stage 7.8): the video feed of every joined chat. */
    val openVideoFeed: () -> Unit = {},
) {
    /** Search shows, docked or as its own destination: the search button is away. */
    val isSearchOpen: Boolean get() = searchOpen.value
}
