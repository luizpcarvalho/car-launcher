package app.carlauncher.feature.map.tomtom

import com.tomtom.sdk.common.Result
import com.tomtom.sdk.datamanagement.nds.region.Region
import com.tomtom.sdk.datamanagement.nds.region.RegionInfoUpdateListener
import com.tomtom.sdk.datamanagement.nds.region.RegionInstallState
import com.tomtom.sdk.datamanagement.nds.region.RegionOperation
import com.tomtom.sdk.datamanagement.nds.region.RegionOperationStatus
import com.tomtom.sdk.datamanagement.nds.region.RegionState
import com.tomtom.sdk.datamanagement.nds.region.RegionStateInfo
import com.tomtom.sdk.datamanagement.nds.region.RegionStructure
import com.tomtom.sdk.datamanagement.nds.region.RegionUpdater
import com.tomtom.sdk.datamanagement.nds.update.MapUpdateError
import com.tomtom.sdk.init.TomTomSdk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/**
 * Gerenciador das regioes de mapas onboard do TomTom SDK (Sprint 1,
 * task 1.1): expoe a arvore de regioes, estados de instalacao e as
 * operacoes de download/remocao para a tela "Mapas".
 *
 * Requer [TomTomInitializer] READY — chamar [start] apos o init; ele e
 * idempotente. O RegionUpdater do SDK e obtido uma unica vez e os
 * callbacks sao convertidos em [StateFlow] (modelos de UI, sem tipos do
 * SDK na camada de apresentacao).
 */
object OnboardMapManager {
    /** No da arvore de regioes (modelo de UI). */
    data class RegionNode(
        val id: Region.Id,
        val name: String,
        val leaf: Boolean,
        val installState: RegionInstallState,
        val sizeLabel: String?,
        val children: List<RegionNode>,
    )

    /** Operacao de download/remocao em andamento por regiao. */
    data class Operation(
        val downloading: Boolean,
        val progressPct: Int?,
        val failed: Boolean,
    )

    data class State(
        val ready: Boolean = false,
        val roots: List<RegionNode> = emptyList(),
        val error: String? = null,
        val operations: Map<Region.Id, Operation> = emptyMap(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var updater: RegionUpdater? = null
    private var roots: List<Region> = emptyList()
    private var regionStates: Map<Region.Id, RegionState> = emptyMap()
    private val operations = mutableMapOf<Region.Id, Operation>()

    /** Idempotente: so conecta depois do [TomTomInitializer] READY. */
    @Synchronized
    fun start() {
        if (updater != null || !TomTomInitializer.initialized) return
        runCatching {
            val store = TomTomSdk.getOfflineRegionStore()
            // O NdsStore nasce com updates desabilitadas — sem isso nenhuma
            // regiao baixa (nem os metadados iniciais do mapa).
            store.setUpdatesEnabled(true)
            val u = store.obtainRegionUpdater()
            u.addRegionInfoUpdateListener(listener)
            updater = u
        }.onFailure {
            _state.value = _state.value.copy(error = it.message)
            Timber.e(it, "OnboardMapManager: falha ao obter RegionUpdater")
        }
    }

    fun download(regionIds: List<Region.Id>) {
        val result = runCatching { updater?.download(regionIds) }
        result.exceptionOrNull()?.let {
            Timber.w(it, "OnboardMapManager: download falhou")
            _state.value = _state.value.copy(error = it.message)
        }
    }

    fun delete(regionIds: List<Region.Id>) {
        val result = runCatching { updater?.delete(regionIds) }
        result.exceptionOrNull()?.let {
            Timber.w(it, "OnboardMapManager: remocao falhou")
            _state.value = _state.value.copy(error = it.message)
        }
    }

    /** Ids de todas as regioes-folha abaixo de [node] (para "baixar tudo"). */
    fun leafIds(node: RegionNode): List<Region.Id> =
        if (node.leaf) {
            listOf(node.id)
        } else {
            node.children.flatMap(::leafIds)
        }

    private fun rebuild() {
        _state.value =
            _state.value.copy(
                ready = true,
                error = null,
                roots = roots.map(::toNode),
                operations = operations.toMap(),
            )
    }

    private fun publishOperations() {
        _state.value = _state.value.copy(operations = operations.toMap())
    }

    private fun toNode(region: Region): RegionNode {
        val s = regionStates[region.id]
        return RegionNode(
            id = region.id,
            name = region.name,
            leaf = region.isUpdatable,
            installState = s?.installState ?: RegionInstallState.NotInstalled,
            sizeLabel =
                s
                    ?.let { it.updateState?.downloadSize ?: it.dataInfo?.dataSize }
                    ?.toString(),
            children = region.children.map(::toNode).sortedBy { it.name },
        )
    }

    private val listener =
        object : RegionInfoUpdateListener {
            override fun onStructureChanged(structureResult: Result<RegionStructure, MapUpdateError>) {
                if (structureResult.isSuccess()) {
                    val structure = structureResult.value()
                    roots = structure.roots.toList()
                    regionStates = structure.regionStates
                    rebuild()
                } else {
                    _state.value =
                        _state.value.copy(error = structureResult.failure().toString())
                }
            }

            override fun onStatesChanged(stateInfo: RegionStateInfo) {
                regionStates = regionStates + stateInfo.regionStates
                rebuild()
            }

            override fun onOperationStatusesChanged(statuses: Set<RegionOperationStatus>) {
                statuses.forEach { status ->
                    val id = status.operation.regionId
                    when (status) {
                        is RegionOperationStatus.Progress ->
                            operations[id] =
                                Operation(
                                    downloading =
                                        status.operation.type ==
                                            RegionOperation.Type.Download,
                                    progressPct = status.progress.toInt(),
                                    failed = false,
                                )
                        is RegionOperationStatus.Completed ->
                            if (status.error == null) {
                                operations.remove(id)
                            } else {
                                Timber.w("OnboardMapManager: operacao falhou em $id: ${status.error}")
                                operations[id] =
                                    Operation(
                                        downloading = false,
                                        progressPct = null,
                                        failed = true,
                                    )
                            }
                        else -> Unit
                    }
                }
                publishOperations()
            }
        }
}
