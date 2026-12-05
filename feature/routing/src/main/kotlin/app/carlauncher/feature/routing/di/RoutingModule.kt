package app.carlauncher.feature.routing.di

import app.carlauncher.core.model.RoutingEngine
import app.carlauncher.feature.routing.ValhallaRoutingEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RoutingModule {
    @Binds
    @Singleton
    abstract fun bindRoutingEngine(impl: ValhallaRoutingEngine): RoutingEngine
}
