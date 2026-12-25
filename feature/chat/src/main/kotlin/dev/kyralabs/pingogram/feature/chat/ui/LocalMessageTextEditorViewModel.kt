package dev.kyralabs.pingogram.feature.chat.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageKey
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageTextRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalMessageTextState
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
 * Stage 9.7: the local message-text editor's state — the rewrite kept for the message being edited
 * under the active account slot, and saving or restoring it. Local only; nothing reaches the server.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LocalMessageTextEditorViewModel
    @Inject
    constructor(
        private val localMessageText: LocalMessageTextRepository,
        private val graphs: AccountGraphs,
    ) : ViewModel() {
        private val key = MutableStateFlow<LocalMessageKey?>(null)

        /** The rewrite of the message [open]ed; null without one. */
        val override: StateFlow<String?> =
            graphs.activeSlot
                .flatMapLatest { slot -> localMessageText.overrides(slot) }
                .flatMapLatest { all -> key.map { opened -> opened?.let(all::get) } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        fun open(
            chatId: Long,
            messageId: Long,
        ) {
            key.value = LocalMessageKey(chatId, messageId)
        }

        fun save(text: String) {
            val opened = key.value ?: return
            // Show it at once; the DataStore flow confirms the same value right after.
            LocalMessageTextState.update(
                if (text.isBlank()) {
                    LocalMessageTextState.overrides.value - opened
                } else {
                    LocalMessageTextState.overrides.value + (opened to text)
                },
            )
            viewModelScope.launch { localMessageText.save(graphs.activeSlot.value, opened, text) }
        }

        fun restore() = save("")
    }
