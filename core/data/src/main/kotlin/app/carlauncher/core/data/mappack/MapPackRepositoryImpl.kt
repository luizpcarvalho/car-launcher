package app.carlauncher.core.data.mappack

import android.content.Context
import app.carlauncher.core.model.BBox
import app.carlauncher.core.model.MapPackFile
import app.carlauncher.core.model.MapPackManifest
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

private const val PACK_DIR_NAME = "maps/brasil"
private const val MANIFEST_NAME = "manifest.json"
private const val HASH_CHUNK = 1 shl 20
private const val PROGRESS_STEP_BYTES = 64L shl 20
private const val HEALTH_CHECK_FIRST_DELAY_MS = 60_000L
private const val HEALTH_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1_000
private const val SPACE_MARGIN_NUM = 6L
private const val SPACE_MARGIN_DEN = 5L
private const val VERIFIED_MARKER_NAME = "map-pack-verified"

/**
 * Repositorio do pacote de mapas offline (Etapa 7, tarefa 7.1): le
 * `manifest.json` de `getExternalFilesDir(null)/maps/brasil/`, valida
 * SHA-256 em segundo plano com progresso e expoe [MapPackState].
 *
 * O manifest e o JSON gerado por `tools/data-pipeline/scripts/
 * make_manifest.py` (schema em docs/data-pipeline.md).
 */
@Singleton
class MapPackRepositoryImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : MapPackRepository {
        override val packDir: File =
            File(context.getExternalFilesDir(null), PACK_DIR_NAME)

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val verifyMutex = Mutex()

        private val _state = MutableStateFlow<MapPackState>(MapPackState.Missing)
        override val state: StateFlow<MapPackState> = _state.asStateFlow()

        init {
            scope.launch { bootCheck() }
            // Etapa 12 (12.4): checagem leve periodica de integridade —
            // existencia + tamanho de cada arquivo (sem hash), detecta
            // pack truncado/corrompido por midia removida.
            scope.launch { scheduleHealthChecks() }
        }

        /**
         * Checagem de inicializacao: o pack ja esta no disco, entao o estado
         * vai direto para [MapPackState.Ready] — o mapa nao pode ficar
         * "indisponivel" enquanto hashes de GB rodam (pior caso: ~1 min de
         * SHA-256 a cada boot na head unit).
         *
         * O SHA-256 completo so roda quando o manifest muda (arquivo de
         * marca com o hash do manifest) ou nunca rodou; falhas rebaixam o
         * estado para [MapPackState.Corrupt]. A verificacao com progresso
         * ([MapPackState.Verifying]) fica reservada a importacao/tela de
         * mapas.
         */
        private suspend fun bootCheck() {
            val manifest = readManifest()
            if (manifest == null) {
                refreshFromDisk()
                return
            }
            _state.value = MapPackState.Ready(manifest)
            val manifestHash = sha256(packDir.resolve(MANIFEST_NAME)) {}
            val marker = File(context.filesDir, VERIFIED_MARKER_NAME)
            if (marker.isFile && marker.readText().trim() == manifestHash) return
            if (verifyInternal(reportProgress = false) is MapPackState.Ready) {
                runCatching { marker.writeText(manifestHash) }
            }
        }

        private suspend fun scheduleHealthChecks() {
            kotlinx.coroutines.delay(HEALTH_CHECK_FIRST_DELAY_MS)
            while (true) {
                val manifest = readManifest() ?: break
                val missing =
                    manifest.files.firstOrNull { entry ->
                        val file = packDir.resolve(entry.path)
                        !file.isFile || file.length() != entry.sizeBytes
                    }
                if (missing != null) {
                    _state.value =
                        MapPackState.Corrupt("arquivo ausente: ${missing.path}")
                }
                kotlinx.coroutines.delay(HEALTH_CHECK_INTERVAL_MS)
            }
        }

        private suspend fun refreshFromDisk() {
            val manifest = readManifest()
            _state.value =
                when {
                    manifest != null -> MapPackState.Ready(manifest)
                    packDir.resolve(MANIFEST_NAME).exists() ->
                        MapPackState.Corrupt("manifest.json ilegivel")
                    else -> MapPackState.Missing
                }
        }

        private fun readManifest(): MapPackManifest? {
            val file = packDir.resolve(MANIFEST_NAME)
            if (!file.isFile) return null
            return runCatching {
                val json = JSONObject(file.readText())
                val bboxJson = json.getJSONObject("bbox")
                MapPackManifest(
                    regionName = json.getString("region"),
                    osmExtractDate = json.optString("osm_extract"),
                    valhallaVersion = json.optString("valhalla_version"),
                    searchIndexVersion = json.optInt("index_schema_version"),
                    bbox =
                        BBox(
                            minLat = bboxJson.getDouble("lat_min"),
                            minLon = bboxJson.getDouble("lon_min"),
                            maxLat = bboxJson.getDouble("lat_max"),
                            maxLon = bboxJson.getDouble("lon_max"),
                        ),
                    files =
                        json.getJSONArray("files").let { arr ->
                            (0 until arr.length()).map { i ->
                                val f = arr.getJSONObject(i)
                                MapPackFile(
                                    path = f.getString("path"),
                                    sizeBytes = f.getLong("size"),
                                    sha256 = f.getString("sha256"),
                                )
                            }
                        },
                )
            }.getOrNull()
        }

        override suspend fun verify(): MapPackState =
            verifyMutex.withLock {
                withContext(Dispatchers.IO) {
                    verifyInternal(reportProgress = true)
                }
            }

        /**
         * Verificacao SHA-256 completa. Com [reportProgress] o estado emite
         * [MapPackState.Verifying] (importacao/tela de mapas); sem ele —
         * checagem silenciosa do boot — o estado so muda em caso de falha.
         */
        private suspend fun verifyInternal(reportProgress: Boolean): MapPackState =
            verifyMutex.withLock {
                withContext(Dispatchers.IO) {
                    val manifest = readManifest()
                    val result =
                        if (manifest == null) {
                            MapPackState.Missing
                        } else {
                            verifyFiles(manifest, reportProgress)
                        }
                    _state.value = result
                    result
                }
            }

        private suspend fun verifyFiles(
            manifest: MapPackManifest,
            reportProgress: Boolean,
        ): MapPackState {
            val totalBytes = manifest.files.sumOf { it.sizeBytes }.coerceAtLeast(1)
            var doneBytes = 0L
            var lastReport = -PROGRESS_STEP_BYTES
            for (entry in manifest.files) {
                val failure =
                    verifyEntry(entry) { hashed ->
                        if (!reportProgress) return@verifyEntry
                        val now = doneBytes + hashed
                        if (now - lastReport >= PROGRESS_STEP_BYTES || now >= totalBytes) {
                            lastReport = now
                            _state.value =
                                MapPackState.Verifying((now.toFloat() / totalBytes).coerceIn(0f, 1f))
                        }
                    }
                if (failure != null) return MapPackState.Corrupt(failure)
                doneBytes += entry.sizeBytes
            }
            return MapPackState.Ready(manifest)
        }

        /** Retorna o motivo da falha ou null se o arquivo confere. */
        private fun verifyEntry(
            entry: MapPackFile,
            onHashed: (Long) -> Unit,
        ): String? {
            val file = packDir.resolve(entry.path)
            if (!file.isFile || file.length() != entry.sizeBytes) {
                return "arquivo ausente ou tamanho divergente: ${entry.path}"
            }
            val digest = sha256(file, onHashed)
            return if (digest.equals(entry.sha256, ignoreCase = true)) {
                null
            } else {
                "sha256 divergente: ${entry.path}"
            }
        }

        override suspend fun importFromDirectory(sourceDir: File): MapPackState =
            withContext(Dispatchers.IO) {
                verifyMutex.withLock {
                    if (!sourceDir.isDirectory) {
                        return@withContext MapPackState.Corrupt("pasta de origem inexistente")
                    }
                    // Etapa 12 (12.4): recusa importacao se nao houver espaco
                    // para o pacote + folga (evita pack meio-copiado).
                    val needed =
                        sourceDir
                            .walkTopDown()
                            .filter { it.isFile }
                            .sumOf { it.length() }
                    val usable = packDir.usableSpace.takeIf { it > 0 } ?: Long.MAX_VALUE
                    if (needed * SPACE_MARGIN_NUM / SPACE_MARGIN_DEN > usable) {
                        return@withContext MapPackState.Corrupt(
                            "espaco insuficiente no armazenamento (necessario ~" +
                                "${needed / (1 shl 20)} MB)",
                        )
                    }
                    packDir.mkdirs()
                    // Recursivo: o pacote tem subdiretorios (fonts/, sprites/)
                    // listados no manifest — copia preservando o caminho relativo.
                    val files =
                        sourceDir
                            .walkTopDown()
                            .filter { it.isFile }
                            .toList()
                    val total = files.sumOf { it.length() }.coerceAtLeast(1)
                    var done = 0L
                    for (file in files) {
                        val size = file.length()
                        val relative = file.relativeTo(sourceDir).path
                        val target = packDir.resolve(relative)
                        target.parentFile?.mkdirs()
                        target.delete()
                        if (!file.renameTo(target)) {
                            file.copyTo(target, overwrite = true)
                            file.delete()
                        }
                        done += size
                        _state.value =
                            MapPackState.Importing((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
                verify()
            }

        private fun sha256(
            file: File,
            onProgress: (Long) -> Unit,
        ): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(HASH_CHUNK)
                var read: Int
                var hashed = 0L
                while (input.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                    hashed += read
                    onProgress(hashed)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
