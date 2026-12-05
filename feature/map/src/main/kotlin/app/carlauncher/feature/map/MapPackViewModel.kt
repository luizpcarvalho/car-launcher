package app.carlauncher.feature.map

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

private const val IMPORT_DIR = "map-pack-import"

/** Estado da tela "Mapas" (Etapa 7, tarefa 7.1c). */
data class MapPackUiState(
    val packState: MapPackState = MapPackState.Missing,
    /** Copia SAF -> cacheDir em andamento (antes do import do repositorio). */
    val copying: Boolean = false,
    val copyProgress: Float = 0f,
    val error: String? = null,
)

@HiltViewModel
class MapPackViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val mapPackRepository: MapPackRepository,
    ) : androidx.lifecycle.ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        private val _uiState = MutableStateFlow(MapPackUiState())
        val uiState: StateFlow<MapPackUiState> = _uiState.asStateFlow()

        private val importDir = File(context.cacheDir, IMPORT_DIR)

        init {
            scope.launch {
                mapPackRepository.state.collect { pack ->
                    _uiState.value = _uiState.value.copy(packState = pack)
                }
            }
        }

        /** Uri retornada pelo `OpenDocumentTree`; null se o usuario cancelou. */
        fun onTreePicked(treeUri: Uri?) {
            if (treeUri == null) return
            scope.launch {
                runCatching { importFromTree(treeUri) }
                    .onFailure { e ->
                        _uiState.value =
                            _uiState.value.copy(
                                copying = false,
                                error = e.message ?: "falha na importacao",
                            )
                    }
            }
        }

        private suspend fun importFromTree(treeUri: Uri) {
            _uiState.value = _uiState.value.copy(copying = true, error = null)
            val tree = DocumentFile.fromTreeUri(context, treeUri) ?: error("pasta invalida")
            // Permissao persistida para releituras futuras.
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            copyTree(tree, importDir)
            _uiState.value = _uiState.value.copy(copying = false)
            mapPackRepository.importFromDirectory(importDir)
            // Limpa o staging: o repositorio ja moveu os arquivos.
            importDir.deleteRecursively()
        }

        private suspend fun copyTree(
            source: DocumentFile,
            targetDir: File,
        ) {
            withContext(Dispatchers.IO) {
                val files = collectFiles(source)
                val total = files.sumOf { it.length() }.coerceAtLeast(1)
                var done = 0L
                var lastReport = -PROGRESS_STEP
                files.forEach { file ->
                    val out = File(targetDir, file.name ?: return@forEach)
                    out.parentFile?.mkdirs()
                    context.contentResolver.openInputStream(file.uri)?.use { input ->
                        out.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("nao foi possivel ler ${file.name}")
                    done += file.length()
                    if (done - lastReport >= PROGRESS_STEP) {
                        lastReport = done
                        _uiState.value =
                            _uiState.value.copy(copyProgress = done.toFloat() / total)
                    }
                }
            }
        }

        private fun collectFiles(dir: DocumentFile): List<DocumentFile> =
            buildList {
                dir.listFiles().forEach { child ->
                    if (child.isDirectory) addAll(collectFiles(child)) else add(child)
                }
            }

        fun verify() {
            scope.launch { mapPackRepository.verify() }
        }

        private companion object {
            const val PROGRESS_STEP = 64L shl 20
        }
    }
