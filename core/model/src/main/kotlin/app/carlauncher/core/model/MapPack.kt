package app.carlauncher.core.model

import kotlinx.coroutines.flow.StateFlow

/** Estado do pacote de mapas offline instalado (pmtiles + tiles Valhalla + places.db). */
sealed interface MapPackState {
    data object Missing : MapPackState

    data class Importing(
        val progress: Float,
    ) : MapPackState

    /** Checksums SHA-256 sendo conferidos em segundo plano. */
    data class Verifying(
        val progress: Float,
    ) : MapPackState

    data class Ready(
        val manifest: MapPackManifest,
    ) : MapPackState

    data class Corrupt(
        val reason: String,
    ) : MapPackState
}

data class MapPackManifest(
    val regionName: String,
    val osmExtractDate: String,
    val valhallaVersion: String,
    val searchIndexVersion: Int,
    val bbox: BBox,
    val files: List<MapPackFile>,
)

data class BBox(
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
)

data class MapPackFile(
    val path: String,
    val sizeBytes: Long,
    val sha256: String,
)

/**
 * Repositorio do pacote de mapas offline (Etapa 7).
 * Implementacao concreta em :core:data.
 */
interface MapPackRepository {
    val state: StateFlow<MapPackState>

    /** Diretorio do pacote (`getExternalFilesDir(null)/maps/brasil`); pode nao existir. */
    val packDir: java.io.File

    suspend fun verify(): MapPackState

    /**
     * Move o conteudo de [sourceDir] (ex.: `brasil.pmtiles`, `places.db`,
     * `manifest.json`...) para [packDir] e verifica os checksums.
     */
    suspend fun importFromDirectory(sourceDir: java.io.File): MapPackState
}
