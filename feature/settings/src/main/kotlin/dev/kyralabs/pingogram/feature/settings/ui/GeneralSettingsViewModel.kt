package dev.kyralabs.pingogram.feature.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.repository.MiniAppSettingsRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * General settings' "Mini Apps" switch (Stage 7.3), the same setting as Chats' ([MiniAppSettingsRepository], on by
 * default since Stage 7.3): null until read, then the setting; a change that cannot be saved is an error.
 */
@HiltViewModel
class GeneralSettingsViewModel
    @Inject
    constructor(
        private val miniApps: MiniAppSettingsRepository,
    ) : ViewModel() {
        val miniAppsEnabled: StateFlow<Boolean?> =
            miniApps.enabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

        private val errorChannel = Channel<DomainError>(Channel.BUFFERED)
        val errors: Flow<DomainError> = errorChannel.receiveAsFlow()

        fun onMiniAppsChange(enabled: Boolean) {
            viewModelScope.launch { miniApps.setEnabled(enabled).onFailure { errorChannel.trySend(it) } }
        }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }
