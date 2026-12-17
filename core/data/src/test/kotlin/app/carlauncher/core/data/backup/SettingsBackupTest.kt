package app.carlauncher.core.data.backup

import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.data.prefs.AutoStartPreferences
import app.carlauncher.core.data.prefs.DashboardPreferences
import app.carlauncher.core.data.prefs.IconSize
import app.carlauncher.core.data.prefs.LauncherPreferences
import app.carlauncher.core.data.prefs.LocationPreferences
import app.carlauncher.core.data.prefs.MediaPreferences
import app.carlauncher.core.data.prefs.RoutingOptionsState
import app.carlauncher.core.data.prefs.RoutingPreferences
import app.carlauncher.core.data.prefs.WallpaperPreferences
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppThemeMode
import app.carlauncher.core.model.LocationSourceMode
import app.carlauncher.core.model.MapThemeMode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {
    @Test
    fun exportsRoutingAndOmitsRemovedSettingsAndImportsLegacyFields() =
        runBlocking {
            val appearance = mockk<AppearancePreferences>()
            every { appearance.themeMode } returns flowOf(AppThemeMode.SYSTEM)
            every { appearance.mapTheme } returns flowOf(MapThemeMode.AUTO)
            every { appearance.mapTimeOfDayTheme } returns flowOf(false)
            every { appearance.mapHeadingFollow } returns flowOf(true)
            every { appearance.accentArgb } returns flowOf(null)
            every { appearance.fontScale } returns flowOf(1f)
            every { appearance.iconSize } returns flowOf(IconSize.NORMAL)

            val autoStart = mockk<AutoStartPreferences>()
            every { autoStart.enabled } returns flowOf(false)
            every { autoStart.delaySeconds } returns flowOf(15)
            every { autoStart.packageName } returns flowOf("")
            every { autoStart.returnToHomeEnabled } returns flowOf(false)
            every { autoStart.returnDelaySeconds } returns flowOf(30)

            val dashboard = mockk<DashboardPreferences>()
            coEvery { dashboard.exportState() } returns ("" to "")
            val launcher = mockk<LauncherPreferences>()
            every { launcher.sortMode } returns flowOf(AppSortMode.ALPHABETICAL)
            val location = mockk<LocationPreferences>()
            every { location.sourceMode } returns flowOf(LocationSourceMode.SYSTEM)
            every { location.replayGpxPath } returns flowOf(null)
            every { location.replaySpeedMultiplier } returns flowOf(1f)
            every { location.simulatedSpeedMps } returns flowOf(10f)
            val media = mockk<MediaPreferences>()
            every { media.btAutoPlay } returns flowOf(false)
            every { media.passiveMediaMode } returns flowOf(false)
            every { media.mediaShieldEnabled } returns flowOf(false)
            val wallpaper = mockk<WallpaperPreferences>()
            every { wallpaper.dim } returns flowOf(0.35f)
            val routing = mockk<RoutingPreferences>()
            every { routing.options } returns flowOf(RoutingOptionsState(avoidTolls = true, avoidUnpaved = true))

            val backup = SettingsBackup(appearance, autoStart, dashboard, launcher, location, media, wallpaper, routing)
            val exported = JSONObject(backup.exportJson())
            assertTrue(exported.getJSONObject("routing").getBoolean("avoidTolls"))
            assertTrue(exported.getJSONObject("routing").getBoolean("avoidUnpaved"))
            assertFalse(exported.has("units"))
            assertFalse(exported.has("iconPack"))

            backup.importJson("""{"format":"${SettingsBackup.FORMAT}","version":1,"units":{},"iconPack":{}}""")
        }
}
