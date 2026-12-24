package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.VideoFeedMode
import dev.kyralabs.pingogram.core.domain.repository.MediaStyleRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MediaStyleRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]). A file that cannot
 * be read and a missing key read as the Douyin-style chrome, the default (Stage 7.0).
 */
@Singleton
class DataStoreMediaStyleRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : MediaStyleRepository {
        override val douyinStyle: Flow<Boolean> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { it[DOUYIN_STYLE] ?: true }
                .distinctUntilChanged()

        override suspend fun setDouyinStyle(enabled: Boolean): Outcome<Unit> = save(DOUYIN_STYLE, enabled)

        override val videoFeedMode: Flow<VideoFeedMode> =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .map { preferences ->
                    when (preferences[VIDEO_FEED_MODE]) {
                        VIDEO_FEED_MODE_REVERSE -> VideoFeedMode.Reverse
                        VIDEO_FEED_MODE_RANDOM -> VideoFeedMode.Random
                        VIDEO_FEED_MODE_FORWARD -> VideoFeedMode.Forward
                        // Stage 7.8 saved only random-or-sequential; keep that choice until a mode is picked.
                        else -> if (preferences[VIDEO_FEED_RANDOM] == true) {
                            VideoFeedMode.Random
                        } else {
                            VideoFeedMode.Forward
                        }
                    }
                }.distinctUntilChanged()

        override suspend fun setVideoFeedMode(mode: VideoFeedMode): Outcome<Unit> =
            try {
                dataStore.edit { preferences ->
                    preferences[VIDEO_FEED_MODE] = when (mode) {
                        VideoFeedMode.Forward -> VIDEO_FEED_MODE_FORWARD
                        VideoFeedMode.Reverse -> VIDEO_FEED_MODE_REVERSE
                        VideoFeedMode.Random -> VIDEO_FEED_MODE_RANDOM
                    }
                    // Kept in step for builds that still read the Stage 7.8 boolean.
                    preferences[VIDEO_FEED_RANDOM] = mode == VideoFeedMode.Random
                }
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }

        private suspend fun save(
            key: Preferences.Key<Boolean>,
            value: Boolean,
        ): Outcome<Unit> =
            try {
                dataStore.edit { it[key] = value }
                Outcome.Success(Unit)
            } catch (error: IOException) {
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

// The key in the settings file; renaming it loses what users saved under it.
private val DOUYIN_STYLE = booleanPreferencesKey("media.douyin_style")

// Stage 7.8: the video feed shuffles (true) or goes newest first (false, the default). Read only as the
// fallback for installs that have not picked a Stage 8.4 mode yet, and kept in step when one is picked.
private val VIDEO_FEED_RANDOM = booleanPreferencesKey("media.video_feed_random")

// Stage 8.4: forward, reverse or random. The stored strings are part of the settings file; do not rename them.
private val VIDEO_FEED_MODE = stringPreferencesKey("media.video_feed_mode")
private const val VIDEO_FEED_MODE_FORWARD = "forward"
private const val VIDEO_FEED_MODE_REVERSE = "reverse"
private const val VIDEO_FEED_MODE_RANDOM = "random"
