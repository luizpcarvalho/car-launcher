package app.carlauncher.feature.launcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.graphics.drawable.Drawable
import app.carlauncher.core.common.launcher.AppFilterParser
import app.carlauncher.core.data.prefs.IconPackPreferences
import app.carlauncher.core.model.LauncherApp
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

/** Pacote de icones instalado detectado no sistema. */
data class IconPackInfo(
    val packageName: String,
    val label: String,
)

/**
 * Suporte a pacotes de icones ADW/Nova (Etapa 13, tarefa 13.3):
 * enumera apps que expoem `appfilter.xml` (em `res/xml` ou
 * `assets/`), parseia o mapa componente->drawable e resolve icones do
 * pacote selecionado. Sem mapeamento, o chamador usa o icone original.
 */
@Singleton
class IconPackManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: IconPackPreferences,
    ) {
        private val packageManager: PackageManager get() = context.packageManager
        private val parseMutex = Mutex()

        /** Pacotes de icones instalados (contem appfilter.xml legivel). */
        suspend fun candidates(): List<IconPackInfo> =
            withContext(Dispatchers.IO) {
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                packageManager
                    .queryIntentActivities(intent, 0)
                    .map { it.activityInfo.packageName }
                    .distinct()
                    .filter { it != context.packageName && appFilterXml(it) != null }
                    .mapNotNull { pkg ->
                        runCatching {
                            IconPackInfo(
                                packageName = pkg,
                                label =
                                    packageManager
                                        .getApplicationLabel(
                                            packageManager.getApplicationInfo(pkg, 0),
                                        ).toString(),
                            )
                        }.getOrNull()
                    }
            }

        /**
         * Icone do app no pacote selecionado; null se nao houver pacote
         * ativo, mapeamento ou drawable — o chamador faz fallback.
         */
        suspend fun iconFor(app: LauncherApp): Drawable? {
            val pack = preferences.selectedPackage.first()
            val map = if (pack.isEmpty()) null else parseMutex.withLock { loadMap(pack) }
            val drawableName = map?.let { resolveName(it, app) }
            if (drawableName == null) return null
            return withContext(Dispatchers.IO) {
                runCatching {
                    val resId =
                        packageManager
                            .getResourcesForApplication(pack)
                            .getIdentifier(drawableName, "drawable", pack)
                    if (resId == 0) {
                        packageManager
                            .getResourcesForApplication(pack)
                            .getIdentifier(drawableName, "mipmap", pack)
                    } else {
                        resId
                    }.takeIf { it != 0 }
                        ?.let { packageManager.getDrawable(pack, it, null) }
                }.onFailure { Timber.w(it, "icone do pack falhou: %s", app.packageName) }
                    .getOrNull()
            }
        }

        private fun resolveName(
            map: Map<String, String>,
            app: LauncherApp,
        ): String? {
            val pkg = app.packageName
            val cls = app.className
            if (cls != null) {
                val short = cls.substringAfterLast('.')
                listOf(
                    "$pkg/$cls",
                    "$pkg/.$short",
                    "$pkg/$pkg.$short",
                ).forEach { map[it]?.let { return it } }
            }
            return map["$PACKAGE_KEY_PREFIX$pkg"]
        }

        private var cachedPack: String? = null
        private var cachedMap: Map<String, String>? = null

        private fun loadMap(pack: String): Map<String, String>? {
            if (cachedPack == pack) return cachedMap
            val map = appFilterXml(pack)?.let { AppFilterParser.parse(it) }
            cachedPack = pack
            cachedMap = map
            return map
        }

        /** Le o appfilter.xml do pacote (res/xml primeiro, assets depois). */
        private fun appFilterXml(packageName: String): String? =
            runCatching {
                val resources = packageManager.getResourcesForApplication(packageName)
                val resId = resources.getIdentifier("appfilter", "xml", packageName)
                if (resId != 0) {
                    val parser = resources.getXml(resId)
                    try {
                        readParser(parser)
                    } finally {
                        parser.close()
                    }
                } else {
                    resources.assets.open("appfilter.xml").use { input ->
                        InputStreamReader(input, Charsets.UTF_8).readText()
                    }
                }
            }.getOrNull()

        private fun readParser(parser: XmlResourceParser): String {
            val sb = StringBuilder()
            var event = parser.eventType
            while (event != XmlResourceParser.END_DOCUMENT) {
                if (event == XmlResourceParser.TEXT) sb.append(parser.text)
                event = parser.next()
            }
            return sb.toString()
        }

        private companion object {
            const val PACKAGE_KEY_PREFIX = "[pkg]"
        }
    }
