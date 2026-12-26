package app.carlauncher.core.data.backup

import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.data.prefs.AutoStartPreferences
import app.carlauncher.core.data.prefs.DashboardPreferences
import app.carlauncher.core.data.prefs.LauncherPreferences
import app.carlauncher.core.data.prefs.LocationPreferences
import app.carlauncher.core.data.prefs.MediaPreferences
import app.carlauncher.core.data.prefs.RoutingPreferences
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
        private val launcher: LauncherPreferences,
        private val location: LocationPreferences,
        private val media: MediaPreferences,
        private val wallpaper: WallpaperPreferences,
        private val routing: RoutingPreferences,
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
                        .put("mapHeadingFollow", appearance.mapHeadingFollow.first())
                        .put("mapAutoRecenter", appearance.mapAutoRecenter.first())
                        .put("accentArgb", appearance.accentArgb.first() ?: JSONObject.NULL)
                        .put("fontScale", appearance.fontScale.first().toDouble())
                        .put("iconSize", appearance.iconSize.first().name),
                ).put("wallpaper", JSONObject().put("dim", wallpaper.dim.first().toDouble()))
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
                ).put(
                    "media",
                    JSONObject()
                        .put("btAutoPlay", media.btAutoPlay.first())
                        .put("audioBindingEnabled", media.audioBindingEnabled.first()),
                ).put(
                    "routing",
                    routing.options.first().let { options ->
                        JSONObject().put("avoidTolls", options.avoidTolls).put("avoidUnpaved", options.avoidUnpaved)
                    },
                ).put("launcher", JSONObject().put("sortMode", launcher.sortMode.first().name))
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
                if (a.optBoolean("mapTimeOfDayTheme", false)) {
                    // Backup legado: a toggle "por horario" ligada
                    // sobrepujava o modo — migra para o modo TIME_OF_DAY
                    // do seletor (a chave foi aposentada do formato).
                    appearance.setMapTheme(MapThemeMode.TIME_OF_DAY)
                } else {
                    a
                        .optString("mapTheme")
                        .takeIf { it.isNotEmpty() }
                        ?.let { runCatching { MapThemeMode.valueOf(it) }.getOrNull() }
                        ?.let { appearance.setMapTheme(it) }
                }
                if (a.has("mapHeadingFollow")) {
                    appearance.setMapHeadingFollow(a.getBoolean("mapHeadingFollow"))
                }
                if (a.has("mapAutoRecenter")) {
                    appearance.setMapAutoRecenter(a.getBoolean("mapAutoRecenter"))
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
            root.optJSONObject("wallpaper")?.let {
                it
                    .optDouble("dim", Double.NaN)
                    .takeIf { d -> !d.isNaN() }
                    ?.let { d -> wallpaper.setDim(d.toFloat()) }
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
                // Ausente em backups antigos: default ligado se mantem —
                // a chave so existe depois que o usuario mexe no toggle.
                if (m.has("audioBindingEnabled")) {
                    media.setAudioBindingEnabled(m.getBoolean("audioBindingEnabled"))
                }
                // passiveMediaMode/mediaShieldEnabled de backups antigos
                // sao ignorados: experimento aposentado e escudo agora
                // e comportamento permanente (ADR 0010 emenda 18/12).
            }
            root.optJSONObject("routing")?.let { r ->
                routing.update(
                    avoidTolls = r.optBoolean("avoidTolls", false),
                    avoidUnpaved = r.optBoolean("avoidUnpaved", false),
                )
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
