package dev.kyralabs.pingogram.feature.settings.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.navigation.AppearanceRoute
import dev.kyralabs.pingogram.core.navigation.DataStorageRoute
import dev.kyralabs.pingogram.core.navigation.LanguageRoute
import dev.kyralabs.pingogram.core.navigation.NotificationSettingsRoute
import dev.kyralabs.pingogram.core.navigation.PowerSavingRoute
import dev.kyralabs.pingogram.core.navigation.SettingsChatsRoute
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.feature.settings.R
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * General settings (Stage 7.3): one clear entry for the everyday settings users look for under that name. It invents
 * nothing: each row opens the existing page that already holds the setting (Chats, Notifications, Data and storage
 * with automatic download, Language, Appearance, Power saving) through [onOpen], and the bots' "Mini Apps" switch
 * is the same setting as Chats', here where it is found. Rows are the settings rows every page uses, so they carry
 * the same liquid glass. [onBack] leaves the page.
 */
@Composable
internal fun GeneralSettingsRoute(
    onOpen: (route: Any) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GeneralSettingsViewModel = hiltViewModel(),
) {
    val miniAppsEnabled by viewModel.miniAppsEnabled.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    LaunchedEffect(viewModel) {
        viewModel.errors.collect { error ->
            launch { snackbarHostState.showSnackbar(errorMessage(resources, error, showErrorDetails)) }
        }
    }
    SettingsPageScaffold(
        title = stringResource(R.string.settings_general),
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) {
        SettingsGroup(title = stringResource(R.string.settings_general)) {
            item { shapes ->
                GeneralRow(
                    R.string.settings_chats,
                    R.string.settings_chats_summary,
                    UiR.drawable.ic_chat_filled,
                    shapes,
                ) { onOpen(SettingsChatsRoute) }
            }
            item { shapes ->
                GeneralRow(
                    R.string.settings_notifications,
                    R.string.settings_notifications_summary,
                    UiR.drawable.ic_notifications_filled,
                    shapes,
                ) { onOpen(NotificationSettingsRoute) }
            }
            item { shapes ->
                GeneralRow(
                    R.string.settings_data_storage,
                    R.string.settings_data_storage_summary,
                    R.drawable.ic_storage,
                    shapes,
                ) { onOpen(DataStorageRoute) }
            }
            item { shapes ->
                GeneralRow(
                    R.string.settings_language,
                    R.string.settings_language_summary,
                    R.drawable.ic_language,
                    shapes,
                ) { onOpen(LanguageRoute) }
            }
            item { shapes ->
                GeneralRow(
                    R.string.settings_appearance,
                    R.string.settings_appearance_summary,
                    UiR.drawable.ic_palette_filled,
                    shapes,
                ) { onOpen(AppearanceRoute) }
            }
            item { shapes ->
                GeneralRow(
                    R.string.settings_power_saving,
                    R.string.settings_power_saving_summary,
                    R.drawable.ic_energy_savings_leaf_filled,
                    shapes,
                ) { onOpen(PowerSavingRoute) }
            }
        }
        SettingsGroup(title = stringResource(R.string.settings_general_section_bots)) {
            item { shapes ->
                SwitchItem(
                    title = stringResource(R.string.settings_mini_apps),
                    summary = stringResource(R.string.settings_mini_apps_summary),
                    checked = miniAppsEnabled == true,
                    shapes = shapes,
                    icon = UiR.drawable.ic_bot_app,
                    onCheckedChange = viewModel::onMiniAppsChange,
                )
            }
        }
    }
}

/** A row of General settings opening an existing page: its [title] over its [summary], after its [icon]. */
@Composable
private fun GeneralRow(
    @StringRes title: Int,
    @StringRes summary: Int,
    @DrawableRes icon: Int,
    shapes: ListItemShapes,
    onClick: () -> Unit,
) {
    SettingsRow(
        title = stringResource(title),
        shapes = shapes,
        icon = icon,
        supportingContent = { Text(stringResource(summary)) },
        onClick = onClick,
    )
}
