package dev.kyralabs.pingogram.core.datastore.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.datastore.DataStoreMediaStyleRepository
import dev.kyralabs.pingogram.core.domain.repository.MediaStyleRepository

/** The media viewer's chrome preference ([DataStoreMediaStyleRepository], Stage 7.0) in the settings file. */
@Module
@InstallIn(SingletonComponent::class)
interface MediaStyleModule {
    @Binds
    fun mediaStyleRepository(repository: DataStoreMediaStyleRepository): MediaStyleRepository
}
