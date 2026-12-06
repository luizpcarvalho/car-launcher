package app.carlauncher.feature.navigation.di

import app.carlauncher.core.common.navigation.NavigationGateway
import app.carlauncher.feature.navigation.NavigationController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class NavigationModule {
    @Binds
    @Singleton
    abstract fun bindNavigationGateway(impl: NavigationController): NavigationGateway
}
