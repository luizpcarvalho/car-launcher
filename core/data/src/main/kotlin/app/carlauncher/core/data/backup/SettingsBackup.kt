package app.carlauncher.core.data.backup

import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.data.prefs.AutoStartPreferences
import app.carlauncher.core.data.prefs.DashboardPreferences
import app.carlauncher.core.data.prefs.DistanceUnit
import app.carlauncher.core.data.prefs.IconPackPreferences
import app.carlauncher.core.data.prefs.LauncherPreferences
import app.carlauncher.core.data.prefs.LocationPreferences
import app.carlauncher.core.data.prefs.MediaPreferences
import app.carlauncher.core.data.prefs.SpeedUnit
import app.carlauncher.core.data.prefs.UnitsPreferences
import app.carlauncher.core.data.prefs.WallpaperPreferences
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppThemeMode
import app.carlauncher.core.model.LocationSourceMode
import app.carlauncher.core.model.MapThemeMode
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backup/restauracao das configuracoes em JSON (Etapa 13, tarefa 13.6):
 * exporta todas as preferencias (DataStore) para um arquivo escolhido
 * via SAF e reimporta depois. Dados de uso (apps ocultos, favoritos,
 * viagens, locais salvos) ficam no Room e NAO entram no backup —
 * documentado em docs/manual-do-dono.md.
 */
@Singleton
class SettingsBackup
    @Inject
    // DataStores de preferencias — agrupar em holder nao agregaria.
    @Suppress("LongParameterList")
    constructor(
        private val appearance: AppearancePreferences,
        private val autoStart: AutoStartPreferences,
        private val dashboard: DashboardPreferences,
        private val iconPack: IconPackPreferences,
        private val launcher: LauncherPreferences,
        private val location: LocationPreferences,
        private val media: MediaPreferences,
        private val units: UnitsPreferences,
        private val wallpaper: WallpaperPreferences,
    ) {
        suspend fun exportJson(): String {
            val (cardOrder, disabled) = dashboard.exportState()
            return JSONObject()
                .put("format", FORMAT)
                .put("version", 1)
                .put(
                    "appearance",
                    JSONObject()
                        .put("themeMode", appearance.themeMode.first().name)
                        .put("mapTheme", appearance.mapTheme.first().name)
                        .put("mapTimeOfDayTheme", appearance.mapTimeOfDayTheme.first())
                        .put("mapHeadingFollow", appearance.mapHeadingFollow.first())
                        .put("accentArgb", appearance.accentArgb.first() ?: JSONObject.NULL)
                        .put("fontScale", appearance.fontScale.first().toDouble())
                        .put("iconSize", appearance.iconSize.first().name),
                ).put(
                    "units",
                    JSONObject()
                        .put("speedUnit", units.speedUnit.first().name)
                        .put("distanceUnit", units.distanceUnit.first().name),
                ).put("wallpaper", JSONObject().put("dim", wallpaper.dim.first().toDouble()))
                .put("iconPack", JSONObject().put("package", iconPack.selectedPackage.first()))
                .put(
                    "autoStart",
                    JSONObject()
                        .put("enabled", autoStart.enabled.first())
                        .put("delaySeconds", autoStart.delaySeconds.first())
                        .put("packageName", autoStart.packageName.first())
                        .put("returnToHome", autoStart.returnToHomeEnabled.first())
                        .put("returnDelaySeconds", autoStart.returnDelaySeconds.first()),
                ).put(
                    "dashboard",
                    JSONObject()
                        .put("cardOrder", cardOrder)
                        .put("disabledCards", disabled),
                ).put("media", JSONObject().put("btAutoPlay", media.btAutoPlay.first()))
                .put("launcher", JSONObject().put("sortMode", launcher.sortMode.first().name))
                .put(
                    "location",
                    JSONObject()
                        .put("sourceMode", location.sourceMode.first().name)
                        .put("replayGpxPath", location.replayGpxPath.first() ?: JSONObject.NULL)
                        .put("replaySpeedMultiplier", location.replaySpeedMultiplier.first().toDouble())
                        .put("simulatedSpeedMps", location.simulatedSpeedMps.first().toDouble()),
                ).toString(2)
        }

        /**
         * Importa o JSON; lanca IllegalArgumentException se o formato
         * for invalido. Parser declarativo por secao — a complexidade e
         * inerente ao formato.
         */
        @Suppress("LongMethod", "CyclomaticComplexMethod")
        suspend fun importJson(json: String) {
            val root = JSONObject(json)
            require(root.optString("format") == FORMAT) { "arquivo de backup invalido" }

            root.optJSONObject("appearance")?.let { a ->
                a
                    .optString("themeMode")
                    .takeIf { it.isNotEmpty() }
                    ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                    ?.let { appearance.setThemeMode(it) }
                a
                    .optString("mapTheme")
                    .takeIf { it.isNotEmpty() }
                    ?.let { runCatching { MapThemeMode.valueOf(it) }.getOrNull() }
                    ?.let { appearance.setMapTheme(it) }
                if (a.has("mapTimeOfDayTheme")) {
                    appearance.setMapTimeOfDayTheme(a.getBoolean("mapTimeOfDayTheme"))
                }
                if (a.has("mapHeadingFollow")) {
                    appearance.setMapHeadingFollow(a.getBoolean("mapHeadingFollow"))
                }
                if (a.has("accentArgb") && !a.isNull("accentArgb")) {
                    appearance.setAccentArgb(a.getInt("accentArgb"))
                } else if (a.has("accentArgb")) {
                    appearance.setAccentArgb(null)
                }
                a
                    .optDouble("fontScale", Double.NaN)
                    .takeIf { !it.isNaN() }
                    ?.let { appearance.setFontScale(it.toFloat()) }
                a
                    .optString("iconSize")
                    .takeIf { it.isNotEmpty() }
                    ?.let {
                        runCatching {
                            app.carlauncher.core.data.prefs.IconSize
                                .valueOf(it)
                        }.getOrNull()
                    }?.let { appearance.setIconSize(it) }
            }
            root.optJSONObject("units")?.let { u ->
                runCatching {
                    SpeedUnit.valueOf(u.optString("speedUnit"))
                }.getOrNull()?.let { units.setSpeedUnit(it) }
                runCatching {
                    DistanceUnit.valueOf(u.optString("distanceUnit"))
                }.getOrNull()?.let { units.setDistanceUnit(it) }
            }
            root.optJSONObject("wallpaper")?.let {
                it
                    .optDouble("dim", Double.NaN)
                    .takeIf { d -> !d.isNaN() }
                    ?.let { d -> wallpaper.setDim(d.toFloat()) }
            }
            root.optJSONObject("iconPack")?.let {
                iconPack.setSelectedPackage(it.optString("package"))
            }
            root.optJSONObject("autoStart")?.let { a ->
                a.optBoolean("enabled", false).let { autoStart.setEnabled(it) }
                autoStart.setDelaySeconds(a.optInt("delaySeconds", AutoStartPreferences.DEFAULT_DELAY_SECONDS))
                autoStart.setPackageName(a.optString("packageName"))
                a.optBoolean("returnToHome", false).let { autoStart.setReturnToHomeEnabled(it) }
                autoStart.setReturnDelaySeconds(
                    a.optInt("returnDelaySeconds", AutoStartPreferences.DEFAULT_RETURN_DELAY_SECONDS),
                )
            }
            root.optJSONObject("dashboard")?.let { d ->
                dashboard.restoreState(d.optString("cardOrder"), d.optString("disabledCards"))
            }
            root.optJSONObject("media")?.let { m ->
                if (m.has("btAutoPlay")) {
                    media.setBtAutoPlay(m.getBoolean("btAutoPlay"))
                }
            }
            root.optJSONObject("launcher")?.let { l ->
                runCatching { AppSortMode.valueOf(l.optString("sortMode")) }
                    .getOrNull()
                    ?.let { launcher.setSortMode(it) }
            }
            root.optJSONObject("location")?.let { l ->
                runCatching { LocationSourceMode.valueOf(l.optString("sourceMode")) }
                    .getOrNull()
                    ?.let { location.setSourceMode(it) }
                if (l.has("replayGpxPath")) {
                    location.setReplayGpxPath(if (l.isNull("replayGpxPath")) null else l.getString("replayGpxPath"))
                }
                l
                    .optDouble("replaySpeedMultiplier", Double.NaN)
                    .takeIf { !it.isNaN() }
                    ?.let { location.setReplaySpeedMultiplier(it.toFloat()) }
                l
                    .optDouble("simulatedSpeedMps", Double.NaN)
                    .takeIf { !it.isNaN() }
                    ?.let { location.setSimulatedSpeedMps(it.toFloat()) }
            }
        }

        companion object {
            const val FORMAT = "car-launcher-settings"
            const val MIME_TYPE = "application/json"
        }
    }
