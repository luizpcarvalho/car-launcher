package app.carlauncher.core.common.launcher

import app.carlauncher.core.common.text.TextNormalizer
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppUsage
import app.carlauncher.core.model.LauncherApp

/**
 * Ordenacao e filtro da grade de apps (Etapa 2, tarefa 2.3).
 * Logica pura: recebe os apps visiveis e o mapa de uso ja carregado.
 */
object AppListSorter {
    /**
     * Filtra por [query] (normalizada, sem acento) e ordena conforme [sortMode].
     * Apps ocultos e favoritos devem ser removidos da entrada por quem chama.
     */
    fun sortAndFilter(
        apps: List<LauncherApp>,
        usages: Map<String, AppUsage>,
        sortMode: AppSortMode,
        query: String,
    ): List<LauncherApp> {
        val normalizedQuery = TextNormalizer.normalize(query)
        val filtered =
            if (normalizedQuery.isEmpty()) {
                apps
            } else {
                apps.filter { TextNormalizer.normalize(it.label).contains(normalizedQuery) }
            }
        return when (sortMode) {
            AppSortMode.ALPHABETICAL -> filtered.sortedBy { TextNormalizer.normalize(it.label) }
            AppSortMode.MOST_USED ->
                filtered.sortedWith(
                    compareByDescending<LauncherApp> { usages[it.packageName]?.launchCount ?: 0 }
                        .thenBy { TextNormalizer.normalize(it.label) },
                )
            AppSortMode.RECENT ->
                filtered.sortedWith(
                    compareByDescending<LauncherApp> { usages[it.packageName]?.lastLaunchedAtMs ?: 0L }
                        .thenBy { TextNormalizer.normalize(it.label) },
                )
        }
    }
}
