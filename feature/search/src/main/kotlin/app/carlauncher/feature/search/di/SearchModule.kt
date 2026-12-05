package app.carlauncher.feature.search.di

import app.carlauncher.core.model.PlaceSearch
import app.carlauncher.feature.search.FtsPlaceSearch
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SearchModule {
    @Binds
    @Singleton
    abstract fun bindPlaceSearch(impl: FtsPlaceSearch): PlaceSearch
}
