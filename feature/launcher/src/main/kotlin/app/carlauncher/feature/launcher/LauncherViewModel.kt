package app.carlauncher.feature.launcher

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.core.common.launcher.AppListSorter
import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.data.prefs.IconSize
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppUsage
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.feature.launcher.data.LauncherRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Estado da tela do launcher (grade + dock + busca + ordenacao). */
data class LauncherUiState(
    val isLoading: Boolean = true,
    val query: String = "",
    val sortMode: AppSortMode = AppSortMode.ALPHABETICAL,
    /** Apps visiveis na grade (ja sem ocultos, filtrados e ordenados). */
    val visibleApps: List<LauncherApp> = emptyList(),
    /** Favoritos do dock, resolvidos e na ordem de posicao. */
    val dockApps: List<LauncherApp> = emptyList(),
    val allLaunchableApps: List<LauncherApp> = emptyList(),
    val canAddMoreFavorites: Boolean = true,
    val favoriteKeys: Set<String> = emptySet(),
    val hiddenKeys: Set<String> = emptySet(),
    /** Tamanho dos icones (Etapa 13, 13.4). */
    val iconSize: IconSize = IconSize.NORMAL,
)

@HiltViewModel
@Suppress("TooManyFunctions")
class LauncherViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val repository: LauncherRepository,
        appearancePreferences: AppearancePreferences,
    ) : ViewModel() {
        private val allApps = MutableStateFlow<List<LauncherApp>>(emptyList())
        private val isLoading = MutableStateFlow(true)
        private val query =
            MutableStateFlow(savedStateHandle.get<String>(QUERY_KEY) ?: "")

        private val appsAndLoading = combine(allApps, isLoading) { apps, loading -> apps to loading }

        private val sortModeAndQuery = combine(repository.sortMode, query) { mode, q -> mode to q }

        private val baseState =
            combine(
                appsAndLoading,
                repository.favorites,
                repository.hiddenApps,
                repository.appUsages,
                sortModeAndQuery,
            ) { (apps, loading), favorites, hidden, usages, (mode, q) ->
                val usageMap =
                    usages.associate {
                        it.packageName to
                            AppUsage(it.packageName, it.launchCount, it.lastLaunchedAtMs)
                    }
                val hiddenKeys = hidden.map { it.appKey }.toSet()
                val favoriteKeys = favorites.map { it.appKey }.toSet()
                val byKey = apps.associateBy { it.key }
                LauncherUiState(
                    isLoading = loading,
                    query = q,
                    sortMode = mode,
                    visibleApps =
                        AppListSorter.sortAndFilter(
                            apps = apps.filter { !hiddenKeys.contains(it.key) },
                            usages = usageMap,
                            sortMode = mode,
                            query = q,
                        ),
                    dockApps =
                        favorites
                            .mapNotNull { byKey[it.appKey] }
                            .filter { !hiddenKeys.contains(it.key) },
                    allLaunchableApps = apps.filter { !hiddenKeys.contains(it.key) },
                    canAddMoreFavorites = favorites.size < 4,
                    favoriteKeys = favoriteKeys,
                    hiddenKeys = hiddenKeys,
                )
            }

        val uiState: StateFlow<LauncherUiState> =
            combine(baseState, appearancePreferences.iconSize) { state, size ->
                state.copy(iconSize = size)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = LauncherUiState(isLoading = true),
            )

        private var stopObservingPackages: () -> Unit = {}

        init {
            // Persiste a busca para restaurar apos morte de processo (tarefa 2.9).
            viewModelScope.launch {
                query.collect { savedStateHandle[QUERY_KEY] = it }
            }
            viewModelScope.launch {
                repository.packageChanges.collect { reloadApps() }
            }
            stopObservingPackages = repository.observePackageChanges()
            reloadApps()
        }

        override fun onCleared() {
            stopObservingPackages()
            super.onCleared()
        }

        fun onQueryChange(value: String) {
            query.value = value
        }

        fun onSortModeChange(mode: AppSortMode) {
            viewModelScope.launch { repository.setSortMode(mode) }
        }

        /** Icone do app (cache LRU no repositorio, I/O fora da main thread). */
        suspend fun iconFor(app: LauncherApp) = repository.iconFor(app)

        fun launch(app: LauncherApp) {
            viewModelScope.launch { repository.launch(app) }
        }

        fun toggleFavorite(app: LauncherApp) {
            viewModelScope.launch { repository.toggleFavorite(app) }
        }

        fun addFavorite(app: LauncherApp) {
            viewModelScope.launch { repository.addFavorite(app) }
        }

        fun removeFavorite(appKey: String) {
            viewModelScope.launch { repository.removeFavorite(appKey) }
        }

        fun moveFavorite(
            appKey: String,
            up: Boolean,
        ) {
            viewModelScope.launch { repository.moveFavorite(appKey, up) }
        }

        fun setHidden(
            app: LauncherApp,
            hidden: Boolean,
        ) {
            viewModelScope.launch { repository.setHidden(app, hidden) }
        }

        private fun reloadApps() {
            viewModelScope.launch {
                allApps.value = repository.loadApps()
                isLoading.value = false
            }
        }

        private companion object {
            const val QUERY_KEY = "launcher_query"
        }
    }
