package app.carlauncher.feature.search

import app.carlauncher.core.data.dao.RecentPlaceDao
import app.carlauncher.core.data.dao.SavedPlaceDao
import app.carlauncher.core.model.PlaceSearch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fontes de dados da busca (Etapa 9): motor FTS5 + DAOs de favoritos e
 * recentes — agrupados para manter a injecao do ViewModel enxuta.
 */
@Singleton
class SearchDataSource
    @Inject
    constructor(
        val placeSearch: PlaceSearch,
        val savedPlaceDao: SavedPlaceDao,
        val recentPlaceDao: RecentPlaceDao,
    )
