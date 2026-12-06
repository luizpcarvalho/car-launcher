package app.carlauncher.feature.map.style

import android.content.Context
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val FONT_ASSETS_DIR = "map-fonts"

/**
 * Monta o JSON de estilo do MapLibre a partir de `light.json`/`dark.json`
 * do pacote offline (Etapa 7, tarefa 7.2), trocando os placeholders por
 * URLs `file://`/`mbtiles://` — nada e buscado na rede.
 *
 * O vetor e servido como MBTiles (`mbtiles://`): o leitor abre o SQLite
 * direto e faz suas proprias leituras randemicas. O `pmtiles://file://`
 * nao funciona no Android — o provedor local nao honra Range requests e o
 * cabecalho do PMTiles falha (maplibre-native#3304). A conversao e feita
 * por `tools/data-pipeline/scripts/pmtiles_to_mbtiles.py`.
 *
 * Os glyphs do pacote ficam em `fonts/Noto Sans <estilo>/`; como o
 * MapLibre nao codifica espacos no `{fontstack}`, as fontes sao copiadas
 * uma vez para `filesDir/map-fonts/` com nomes sem espaco
 * (`NotoSansRegular` etc.) — as camadas usam esses nomes em `text-font`.
 */
@Singleton
class MapStyleProvider
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val mapPackRepository: MapPackRepository,
    ) {
        private val packDir: File get() = mapPackRepository.packDir

        // A copia dos glyphs (~300 arquivos .pbf) e a parte mais lenta da
        // primeira renderizacao — feita em background na criacao do
        // provider para o primeiro mapa/mini-mapa ja abrir rapido.
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        // O estilo renderizado e deterministico enquanto o pacote nao
        // muda: sem cache, cada setStyle relia o template de ~270 KB e
        // fazia I/O na main thread (StrictMode + travamento do mini-mapa).
        private val styleCache = java.util.concurrent.ConcurrentHashMap<Boolean, String?>()

        init {
            scope.launch { ensureFontsDir() }
        }

        /** Estilo pronto para `MapLibreMap.setStyle`, ou null se faltar arquivo. */
        fun styleJson(dark: Boolean): String? {
            styleCache[dark]?.let { return it }
            // null nao e cacheado (ConcurrentHashMap nao aceita): pacote
            // incompleto continua recomputando ate ficar pronto.
            return renderStyle(dark)?.also { styleCache[dark] = it }
        }

        private fun renderStyle(dark: Boolean): String? {
            val variant = if (dark) "dark" else "light"
            val template =
                packDir
                    .resolve("$variant.json")
                    .takeIf { it.isFile }
                    ?.readText()
            val mbtiles =
                packDir.resolve("brasil.mbtiles").takeIf { it.isFile }
            val spriteDir = packDir.resolve("sprites")
            return if (template == null || mbtiles == null) {
                null
            } else {
                StyleTemplate
                    .render(
                        template = template,
                        pmtilesUrl = "mbtiles://${mbtiles.absolutePath}",
                        glyphsUrl = "file://${ensureFontsDir().absolutePath}",
                        // O template ja sufixa /light ou /dark: "{{SPRITE_URL}}/light".
                        spriteUrl = "file://${spriteDir.absolutePath}",
                    ).renameFontStacks()
            }
        }

        /**
         * Diretorio de glyphs com nomes de font-stack sem espaco.
         * Copia `pack/fonts/` para `filesDir/map-fonts/` na primeira vez.
         */
        fun ensureFontsDir(): File {
            val target = File(context.filesDir, FONT_ASSETS_DIR)
            val marker = File(target, ".done")
            val source = packDir.resolve("fonts")
            if (marker.isFile || !source.isDirectory) return target
            source.listFiles()?.filter { it.isDirectory }?.forEach { stack ->
                val dest = File(target, stack.name.replace(" ", ""))
                dest.mkdirs()
                stack
                    .listFiles { f -> f.extension == "pbf" }
                    ?.forEach { it.copyTo(File(dest, it.name), overwrite = true) }
            }
            marker.writeText("ok")
            return target
        }

        fun packState(): MapPackState = mapPackRepository.state.value
    }

private val FONTSTACK_RENAMES =
    mapOf(
        "Noto Sans Regular" to "NotoSansRegular",
        "Noto Sans Medium" to "NotoSansMedium",
        "Noto Sans Italic" to "NotoSansItalic",
    )

/**
 * `ensureFontsDir` copia os fontstacks sem espaco (`NotoSansRegular`); o
 * MapLibre nao codifica espaco no `{fontstack}` da URL de glyphs, entao os
 * nomes nas camadas `text-font` precisam seguir o mesmo padrao.
 */
private fun String.renameFontStacks(): String =
    FONTSTACK_RENAMES.entries.fold(this) { acc, (from, to) -> acc.replace(from, to) }
