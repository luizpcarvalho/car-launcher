package app.carlauncher.core.common.launcher

import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppUsage
import app.carlauncher.core.model.LauncherApp
import org.junit.Assert.assertEquals
import org.junit.Test

class AppListSorterTest {
    private fun app(
        pkg: String,
        label: String,
    ) = LauncherApp(packageName = pkg, label = label)

    private val apps =
        listOf(
            app("zeta", "Zeta App"),
            app("alfa", "Álbum Alfa"),
            app("meio", "Meio"),
        )

    @Test
    fun `alfabetica ignora acentos e caixa`() {
        val result = AppListSorter.sortAndFilter(apps, emptyMap(), AppSortMode.ALPHABETICAL, "")
        assertEquals(listOf("Álbum Alfa", "Meio", "Zeta App"), result.map { it.label })
    }

    @Test
    fun `busca normalizada encontra sem acento`() {
        val result = AppListSorter.sortAndFilter(apps, emptyMap(), AppSortMode.ALPHABETICAL, "album")
        assertEquals(listOf("alfa"), result.map { it.packageName })
    }

    @Test
    fun `busca sem resultado retorna lista vazia`() {
        val result = AppListSorter.sortAndFilter(apps, emptyMap(), AppSortMode.ALPHABETICAL, "zzz")
        assertEquals(emptyList<LauncherApp>(), result)
    }

    @Test
    fun `mais usados ordena por contagem`() {
        val usages =
            mapOf(
                "meio" to AppUsage("meio", launchCount = 10, lastLaunchedAtMs = 0),
                "zeta" to AppUsage("zeta", launchCount = 3, lastLaunchedAtMs = 0),
            )
        val result = AppListSorter.sortAndFilter(apps, usages, AppSortMode.MOST_USED, "")
        assertEquals(listOf("meio", "zeta", "alfa"), result.map { it.packageName })
    }

    @Test
    fun `recentes ordena por ultimo uso`() {
        val usages =
            mapOf(
                "zeta" to AppUsage("zeta", launchCount = 1, lastLaunchedAtMs = 100L),
                "alfa" to AppUsage("alfa", launchCount = 1, lastLaunchedAtMs = 300L),
            )
        val result = AppListSorter.sortAndFilter(apps, usages, AppSortMode.RECENT, "")
        assertEquals(listOf("alfa", "zeta", "meio"), result.map { it.packageName })
    }
}
