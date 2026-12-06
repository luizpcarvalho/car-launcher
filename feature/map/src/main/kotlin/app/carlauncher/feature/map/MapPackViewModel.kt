package app.carlauncher.feature.map

import app.carlauncher.feature.map.tomtom.OnboardMapManager
import app.carlauncher.feature.map.tomtom.TomTomInitializer
import com.tomtom.sdk.datamanagement.nds.region.Region
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Estado da tela "Mapas" — navegador de regioes onboard do TomTom. */
data class MapPackUiState(
    /** SDK pronto e arvore de regioes carregada. */
    val ready: Boolean = false,
    val roots: List<OnboardMapManager.RegionNode> = emptyList(),
    /** Pilha de navegacao: ultimo elemento e a pasta atual. */
    val path: List<OnboardMapManager.RegionNode> = emptyList(),
    val operations: Map<Region.Id, OnboardMapManager.Operation> = emptyMap(),
    val error: String? = null,
)

@HiltViewModel
class MapPackViewModel
    @Inject
    constructor() : androidx.lifecycle.ViewModel() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        private val _uiState = MutableStateFlow(MapPackUiState())
        val uiState: StateFlow<MapPackUiState> = _uiState.asStateFlow()

        init {
            // O init do SDK roda no appScope (background); aqui aguardamos
            // ficar READY e entao conectamos o RegionUpdater (idempotente).
            scope.launch {
                while (!TomTomInitializer.initialized) delay(500)
                OnboardMapManager.start()
            }
            scope.launch {
                OnboardMapManager.state.collect { s ->
                    _uiState.value =
                        _uiState.value.copy(
                            ready = s.ready,
                            roots = s.roots,
                            operations = s.operations,
                            error = s.error,
                        )
                }
            }
        }

        /** Nos filhos da pasta atual (ou raizes no nivel inicial). */
        fun currentChildren(): List<OnboardMapManager.RegionNode> =
            _uiState.value.path
                .lastOrNull()
                ?.children ?: _uiState.value.roots

        fun currentPath(): List<OnboardMapManager.RegionNode> = _uiState.value.path

        fun open(node: OnboardMapManager.RegionNode) {
            if (node.children.isEmpty()) return
            _uiState.value = _uiState.value.copy(path = _uiState.value.path + node)
        }

        fun navigateUp() {
            _uiState.value =
                _uiState.value.copy(path = _uiState.value.path.dropLast(1))
        }

        fun download(node: OnboardMapManager.RegionNode) {
            OnboardMapManager.download(OnboardMapManager.leafIds(node))
        }

        fun delete(node: OnboardMapManager.RegionNode) {
            OnboardMapManager.delete(OnboardMapManager.leafIds(node))
        }

        /** Baixa/remove todas as folhas da pasta atual. */
        fun downloadCurrent() = downloadAll(currentChildren())

        fun deleteCurrent() = deleteAll(currentChildren())

        private fun downloadAll(nodes: List<OnboardMapManager.RegionNode>) {
            OnboardMapManager.download(nodes.flatMap(OnboardMapManager::leafIds))
        }

        private fun deleteAll(nodes: List<OnboardMapManager.RegionNode>) {
            OnboardMapManager.delete(nodes.flatMap(OnboardMapManager::leafIds))
        }
    }
