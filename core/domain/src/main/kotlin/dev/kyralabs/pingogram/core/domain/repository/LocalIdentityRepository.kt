package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stage 9.6 (owner entertainment feature): a purely local override of how another user looks on this
 * device — display name, avatar picture and bio. It never reaches the server and the other person
 * never sees it; the real identity (id, username, phone) is untouched. Blank fields keep the real
 * value. [avatarUri] is a persistable content URI picked from the album.
 */
data class LocalIdentityOverride(
    val name: String = "",
    val bio: String = "",
    val avatarUri: String = "",
) {
    val isEmpty: Boolean get() = name.isBlank() && bio.isBlank() && avatarUri.isBlank()

    override fun toString() = "LocalIdentityOverride(…)"
}

/**
 * The local identity overrides of one account slot, by user id. Kept per slot so another account on
 * the device has its own set, like the music favourites.
 */
interface LocalIdentityRepository {
    /** Account [accountSlot]'s overrides by user id, then every change. */
    fun overrides(accountSlot: Int): Flow<Map<Long, LocalIdentityOverride>>

    /** Saves [override] for [userId] under [accountSlot]; an empty override clears the entry. */
    suspend fun save(
        accountSlot: Int,
        userId: Long,
        override: LocalIdentityOverride,
    ): Outcome<Unit>

    /** Restores [userId] to their real identity under [accountSlot]. */
    suspend fun clear(
        accountSlot: Int,
        userId: Long,
    ): Outcome<Unit>
}

/**
 * The active account's overrides as the UI reads them synchronously (avatars are drawn by id in many
 * places that never see a [dev.kyralabs.pingogram.core.domain.model.User]). The user repository of
 * the active account keeps this current; saving through the editor updates it at once too.
 */
object LocalIdentityState {
    private val mutable = MutableStateFlow<Map<Long, LocalIdentityOverride>>(emptyMap())

    val overrides: StateFlow<Map<Long, LocalIdentityOverride>> = mutable.asStateFlow()

    fun update(overrides: Map<Long, LocalIdentityOverride>) {
        mutable.value = overrides
    }

    fun overrideOf(userId: Long): LocalIdentityOverride? = mutable.value[userId]
}
