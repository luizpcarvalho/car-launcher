package app.carlauncher.core.data.backup

import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.data.prefs.AutoStartPreferences
import app.carlauncher.core.data.prefs.DashboardPreferences
import app.carlauncher.core.data.prefs.DistanceUnit
import app.carlauncher.core.data.prefs.IconPackPreferences
import app.carlauncher.core.data.prefs.LauncherPreferences
import app.carlauncher.core.data.prefs.LocationPreferences
import app.carlauncher.core.data.prefs.NavigationPreferences
import app.carlauncher.core.data.prefs.RoutingPreferences
import app.carlauncher.core.data.prefs.SearchPreferences
import app.carlauncher.core.data.prefs.SpeedUnit
import app.carlauncher.core.data.prefs.UnitsPreferences
import app.carlauncher.core.data.prefs.WallpaperPreferences
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.AppThemeMode
import app.carlauncher.core.model.LocationSourceMode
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
    // 11 DataStores de preferencias — agrupar em holder nao agregaria.
    @Suppress("LongParameterList")
    constructor(
        private val appearance: AppearancePreferences,
        private val autoStart: AutoStartPreferences,
        private val dashboard: DashboardPreferences,
        private val iconPack: IconPackPreferences,
        private val launcher: LauncherPreferences,
        private val location: LocationPreferences,
        private val navigation: NavigationPreferences,
        private val routing: RoutingPreferences,
        private val search: SearchPreferences,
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
                        .put("packageName", autoStart.packageName.first()),
                ).put(
                    "dashboard",
                    JSONObject()
                        .put("cardOrder", cardOrder)
                        .put("disabledCards", disabled),
                ).put("launcher", JSONObject().put("sortMode", launcher.sortMode.first().name))
                .put(
                    "location",
                    JSONObject()
                        .put("sourceMode", location.sourceMode.first().name)
                        .put("replayGpxPath", location.replayGpxPath.first() ?: JSONObject.NULL)
                        .put("replaySpeedMultiplier", location.replaySpeedMultiplier.first().toDouble())
                        .put("simulatedSpeedMps", location.simulatedSpeedMps.first().toDouble()),
                ).put(
                    "navigation",
                    JSONObject()
                        .put("voiceEnabled", navigation.voiceEnabled.first())
                        .put("speedWarningEnabled", navigation.speedWarningEnabled.first())
                        .put("voiceVolumePercent", navigation.voiceVolumePercent.first())
                        .put("resumeWindowSeconds", navigation.resumeWindowSeconds.first())
                        .put("simulationWarpFactor", navigation.simulationWarpFactor.first()),
                ).put(
                    "routing",
                    JSONObject()
                        .put("avoidTolls", routing.avoidTolls.first())
                        .put("avoidUnpaved", routing.avoidUnpaved.first()),
                ).put("search", JSONObject().put("passengerMode", search.passengerMode.first()))
                .toString(2)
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
            }
            root.optJSONObject("dashboard")?.let { d ->
                dashboard.restoreState(d.optString("cardOrder"), d.optString("disabledCards"))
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
            root.optJSONObject("navigation")?.let { n ->
                navigation.setVoiceEnabled(n.optBoolean("voiceEnabled", true))
                navigation.setSpeedWarningEnabled(n.optBoolean("speedWarningEnabled", true))
                n
                    .optInt("voiceVolumePercent", NavigationPreferences.DEFAULT_VOICE_VOLUME)
                    .let { navigation.setVoiceVolumePercent(it) }
                navigation.setResumeWindowSeconds(n.optInt("resumeWindowSeconds", 12 * 3600))
                navigation.setSimulationWarpFactor(n.optInt("simulationWarpFactor", 1))
            }
            root.optJSONObject("routing")?.let { r ->
                routing.setAvoidTolls(r.optBoolean("avoidTolls", false))
                routing.setAvoidUnpaved(r.optBoolean("avoidUnpaved", false))
            }
            root.optJSONObject("search")?.let {
                search.setPassengerMode(it.optBoolean("passengerMode", false))
            }
        }

        companion object {
            const val FORMAT = "car-launcher-settings"
            const val MIME_TYPE = "application/json"
        }
    }
