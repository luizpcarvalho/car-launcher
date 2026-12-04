package app.carlauncher.core.location.di

import app.carlauncher.core.location.RoutedLocationSource
import app.carlauncher.core.model.GnssLocationSource
import app.carlauncher.core.model.LocationSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LocationModule {
    @Provides
    @Singleton
    fun provideLocationSource(routed: RoutedLocationSource): LocationSource = routed

    @Provides
    @Singleton
    fun provideGnssLocationSource(routed: RoutedLocationSource): GnssLocationSource = routed
}
