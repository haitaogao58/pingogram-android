package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import kotlinx.coroutines.flow.Flow

/**
 * Whether bots' Mini Apps open (Settings → General settings / Chats → "Mini Apps", `REQUIREMENTS.md` FR-X30,
 * `docs/adr/0044-mini-apps.md`). Kept on this device, on by default since Stage 7.3 (a Mini App is the bot's own
 * website, so the first open of each bot is still asked); only an explicit off stays off.
 */
interface MiniAppSettingsRepository {
    /** Whether it is on, then every change. Never fails: unreadable settings read as on. */
    val enabled: Flow<Boolean>

    /** Saves it; fails with `DomainError.Unknown` if it cannot be written (a full disk). */
    suspend fun setEnabled(enabled: Boolean): Outcome<Unit>
}
