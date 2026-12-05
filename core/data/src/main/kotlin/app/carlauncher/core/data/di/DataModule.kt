package app.carlauncher.core.data.di

import android.content.Context
import app.carlauncher.core.data.CarDatabase
import app.carlauncher.core.data.dao.AppUsageDao
import app.carlauncher.core.data.dao.FavoriteAppDao
import app.carlauncher.core.data.dao.HiddenAppDao
import app.carlauncher.core.data.dao.RecentPlaceDao
import app.carlauncher.core.data.dao.SavedPlaceDao
import app.carlauncher.core.data.dao.TripDao
import app.carlauncher.core.data.mappack.MapPackRepositoryImpl
import app.carlauncher.core.model.MapPackRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): CarDatabase = CarDatabase.get(context)

    @Provides
    fun provideFavoriteAppDao(database: CarDatabase): FavoriteAppDao = database.favoriteAppDao()

    @Provides
    fun provideHiddenAppDao(database: CarDatabase): HiddenAppDao = database.hiddenAppDao()

    @Provides
    fun provideAppUsageDao(database: CarDatabase): AppUsageDao = database.appUsageDao()

    @Provides
    fun provideTripDao(database: CarDatabase): TripDao = database.tripDao()

    @Provides
    fun provideSavedPlaceDao(database: CarDatabase): SavedPlaceDao = database.savedPlaceDao()

    @Provides
    fun provideRecentPlaceDao(database: CarDatabase): RecentPlaceDao = database.recentPlaceDao()

    @Provides
    @Singleton
    fun provideMapPackRepository(impl: MapPackRepositoryImpl): MapPackRepository = impl
}
