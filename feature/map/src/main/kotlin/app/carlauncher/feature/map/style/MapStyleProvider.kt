package app.carlauncher.feature.map.style

import android.content.Context
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val FONT_ASSETS_DIR = "map-fonts"

/**
 * Monta o JSON de estilo do MapLibre a partir de `light.json`/`dark.json`
 * do pacote offline (Etapa 7, tarefa 7.2), trocando os placeholders por
 * URLs `file://`/`pmtiles://file://` — nada e buscado na rede.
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

        /** Estilo pronto para `MapLibreMap.setStyle`, ou null se faltar arquivo. */
        fun styleJson(dark: Boolean): String? {
            val variant = if (dark) "dark" else "light"
            val template =
                packDir
                    .resolve("$variant.json")
                    .takeIf { it.isFile }
                    ?.readText()
            val pmtiles =
                packDir.resolve("brasil.pmtiles").takeIf { it.isFile }
            val spriteDir = packDir.resolve("sprites")
            return if (template == null || pmtiles == null) {
                null
            } else {
                StyleTemplate.render(
                    template = template,
                    pmtilesUrl = "pmtiles://file://${pmtiles.absolutePath}",
                    glyphsUrl = "file://${ensureFontsDir().absolutePath}",
                    // O template ja sufixa /light ou /dark: "{{SPRITE_URL}}/light".
                    spriteUrl = "file://${spriteDir.absolutePath}",
                )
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
