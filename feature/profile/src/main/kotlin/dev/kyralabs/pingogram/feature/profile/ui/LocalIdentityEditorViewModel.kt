package dev.kyralabs.pingogram.feature.profile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityOverride
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Stage 9.6: the local identity editor's state — the override kept for the user being edited under
 * the active account slot, and saving or restoring it. Local only; nothing reaches the server.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LocalIdentityEditorViewModel
    @Inject
    constructor(
        private val localIdentity: LocalIdentityRepository,
        private val graphs: AccountGraphs,
    ) : ViewModel() {
        private val userId = MutableStateFlow<Long?>(null)

        /** The override of the user [open]ed, empty without one. */
        val override: StateFlow<LocalIdentityOverride> =
            graphs.activeSlot
                .flatMapLatest { slot -> localIdentity.overrides(slot) }
                .flatMapLatest { all -> userId.map { id -> id?.let(all::get) ?: LocalIdentityOverride() } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalIdentityOverride())

        fun open(userId: Long) {
            this.userId.value = userId
        }

        fun save(override: LocalIdentityOverride) {
            val id = userId.value ?: return
            // Show it at once; the DataStore flow confirms the same value right after.
            LocalIdentityState.update(
                if (override.isEmpty) {
                    LocalIdentityState.overrides.value - id
                } else {
                    LocalIdentityState.overrides.value + (id to override)
                },
            )
            viewModelScope.launch { localIdentity.save(graphs.activeSlot.value, id, override) }
        }

        fun restore() = save(LocalIdentityOverride())
    }
