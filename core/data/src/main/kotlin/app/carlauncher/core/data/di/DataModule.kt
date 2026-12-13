package app.carlauncher.core.data.di

import android.content.Context
import app.carlauncher.core.data.CarDatabase
import app.carlauncher.core.data.dao.AppUsageDao
import app.carlauncher.core.data.dao.FavoriteAppDao
import app.carlauncher.core.data.dao.HiddenAppDao
import app.carlauncher.core.data.dao.TripDao
import app.carlauncher.core.data.location.LastLocationStore
import app.carlauncher.core.data.location.LocationFixSource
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
    @Singleton
    fun provideLocationFixSource(store: LastLocationStore): LocationFixSource = store
}
