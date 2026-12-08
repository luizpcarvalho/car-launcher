package app.carlauncher.feature.map.organicmaps

import android.annotation.SuppressLint
import android.content.Context
import app.carlauncher.core.location.ui.hasLocationPermission
import app.organicmaps.sdk.Framework
import app.organicmaps.sdk.downloader.CountryItem
import app.organicmaps.sdk.downloader.MapManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Gerenciador process-wide de regiaoes offline do Organic Maps.
 *
 * `MapManager` e estatico do SDK: um unico [MapManager.StorageCallback]
 * e registrado no primeiro [attach] e traduz os eventos nativos em
 * [StateFlow]s. A lista exibida e sempre a dos filhos do no atual da
 * arvore de catalogo ([open]/[up]) — `null` no topo lista os pais de
 * primeiro nivel (paises/regioes do catalogo pinado).
 *
 * ATENCAO: `MapManager.startDownload` nao valida o id — ids invalidos
 * derrubam o processo nativo (`CHECK(!nodes.empty())`). Somente ids
 * vindos de [nativeListItems][MapManager.nativeListItems] sao usados.
 */
@Suppress("TooManyFunctions") // gerente unico do catalogo/download OM
object OrganicMapsRegions {
    /** Status de uma regiao, mapeado de `CountryItem.status`. */
    enum class RegionStatus { AVAILABLE, DOWNLOADING, DOWNLOADED, UPDATABLE, FAILED }

    /** Regiao do catalogo OM pronta para exibicao/acao na UI. */
    data class RegionItem(
        val id: String,
        val name: String,
        val parentName: String,
        val description: String,
        val sizeBytes: Long,
        val status: RegionStatus,
        val progressPct: Int,
        val expandable: Boolean,
        /** `CountryItem.CATEGORY_*`: perto de voce / baixadas / disponiveis. */
        val category: Int,
    )

    /** No da arvore aberto na tela (breadcrumb). */
    data class Node(
        val id: String,
        val name: String,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val mutableItems = MutableStateFlow<List<RegionItem>>(emptyList())

    /** Filhos do no atual, ja ordenados (perto de voce -> baixados -> resto). */
    val items: StateFlow<List<RegionItem>> = mutableItems.asStateFlow()

    private val mutablePath = MutableStateFlow<List<Node>>(emptyList())

    /** Pilha de nos abertos; vazio = primeiro nivel do catalogo. */
    val path: StateFlow<List<Node>> = mutablePath.asStateFlow()

    private val mutableDataVersion = MutableStateFlow<String?>(null)

    /** Versao dos dados de mapa do SDK (ex.: "14/07/2026"); null ate o engine subir. */
    val dataVersion: StateFlow<String?> = mutableDataVersion.asStateFlow()

    /** Codigo yyMMdd da versao corrente (ex.: 260714); preenchido com o engine. */
    @Volatile
    private var dataVersionCode: Long? = null

    @Volatile
    private var attached = false

    @Volatile
    private var appContext: Context? = null

    // Pilha de nos abertos; vazio = primeiro nivel do catalogo. So e
    // tocada na main thread (open/up); refresh le so o id corrente.
    private val stack = ArrayDeque<Node>()

    @Volatile
    private var currentParentId: String? = null

    // Permissao verificada em runtime via hasLocationPermission.
    @SuppressLint("MissingPermission")
    @Synchronized
    fun attach(context: Context) {
        if (attached) return
        attached = true
        appContext = context.applicationContext
        // LocationHelper ativo para a secao "Perto de voce" e para a
        // ordenacao por proximidade do catalogo.
        runCatching {
            if (hasLocationPermission(context)) {
                OrganicMapsRuntime.get(context).locationHelper.start()
            }
        }
        MapManager.nativeSubscribe(storageCallback)
        scope.launch { refresh() }
        // A versao so existe depois do engine subir; quando chegar,
        // recalcula a lista de instaladas restrita ao dir da versao.
        scope.launch {
            OrganicMapsRuntime.ready.first { it }
            runCatching {
                val date = Framework.getDataVersion()
                dataVersionCode =
                    SimpleDateFormat("yyMMdd", Locale.US).format(date).toLongOrNull()
                mutableDataVersion.value =
                    SimpleDateFormat("dd/MM/yyyy", Locale.US).format(date)
            }.onFailure { Timber.w(it, "OM regions: data version indisponivel") }
            refresh()
        }
        Timber.d("OM regions manager attached")
    }

    /** Abre os filhos de [item] (no da arvore). No-op para folhas. */
    @Synchronized
    fun open(item: RegionItem) {
        if (!item.expandable) return
        stack.addLast(Node(item.id, item.name))
        currentParentId = item.id
        mutablePath.value = stack.toList()
        scope.launch { refresh() }
    }

    /** Volta um nivel na arvore; `false` quando ja esta no primeiro nivel. */
    @Synchronized
    fun up(): Boolean {
        if (stack.isEmpty()) return false
        stack.removeLast()
        currentParentId = stack.lastOrNull()?.id
        mutablePath.value = stack.toList()
        scope.launch { refresh() }
        return true
    }

    /**
     * Acao principal do item: baixa se disponivel, atualiza se houver
     * versao nova, tenta de novo se falhou. No-op nos demais status.
     */
    fun enqueue(item: RegionItem) {
        Timber.d("OM regions: enqueue ${item.id} (${item.status})")
        when (item.status) {
            RegionStatus.AVAILABLE -> MapManager.startDownload(item.id)
            RegionStatus.UPDATABLE -> MapManager.startUpdate(item.id)
            RegionStatus.FAILED -> MapManager.retryDownload(item.id)
            else -> Unit
        }
    }

    fun cancel(item: RegionItem) {
        Timber.d("OM regions: cancel ${item.id}")
        MapManager.nativeCancel(item.id)
    }

    fun delete(item: RegionItem) {
        Timber.d("OM regions: delete ${item.id}")
        MapManager.nativeDelete(item.id)
    }

    /** Enfileira a atualizacao de todo o catalogo (no raiz + filhos). */
    fun updateAll() {
        Timber.d("OM regions: updateAll")
        runCatching {
            MapManager.nativeGetRoot()?.let { MapManager.startUpdate(it) }
        }.onFailure { Timber.w(it, "OM regions: updateAll falhou") }
    }

    /** Recarrega a lista do no atual (apos mudancas externas de estado). */
    fun refresh() {
        val ctx = appContext ?: return
        val loc =
            runCatching {
                OrganicMapsRuntime.get(ctx).locationHelper.savedLocation
            }.getOrNull()
        val hasLocation = loc != null
        val lat = loc?.latitude ?: 0.0
        val lon = loc?.longitude ?: 0.0
        // MapManager exige a thread original do storage (CHECK nativo) —
        // todas as chamadas ficam na main, como no app oficial.
        scope.launch {
            // null = lista so os itens baixados; o root do catalogo lista o
            // primeiro nivel (paises/regioes) com categorias near-me/etc.
            val parentId =
                currentParentId
                    ?: runCatching { MapManager.nativeGetRoot() }.getOrNull()
            val raw = mutableListOf<CountryItem>()
            runCatching {
                MapManager.nativeListItems(parentId, lat, lon, hasLocation, false, raw)
            }.onFailure { Timber.w(it, "OM regions: nativeListItems falhou") }
            // Regioes instaladas nao aparecem na listagem do catalogo
            // (e root=null retorna o catalogo inteiro, nao so baixados).
            // Descobrimos pelos .mwm no dir da versao corrente — o nome do
            // arquivo e o countryId do catalogo. So no primeiro nivel.
            // Varredura restrita a <filesDir>/<dataVersion>: .mwm de
            // versoes antigas nao sao usados pelo engine e virariam
            // regioes fantasma na lista.
            val catalogItems = raw.map { it.toRegionItem() }
            val installed =
                if (currentParentId == null) {
                    installedItems(ctx, currentVersionDir())
                } else {
                    emptyList()
                }
            Timber.d("OM regions: catalogo=${catalogItems.size} instaladas=${installed.size}")
            val items =
                if (currentParentId == null) {
                    (installed + catalogItems)
                        .distinctBy { it.id }
                        .sortedWith(compareBy({ it.category }, { it.name }))
                } else {
                    catalogItems
                }
            mutableItems.value = items
        }
    }

    /**
     * Diretorio de dados da versao corrente do catalogo
     * (`<filesDir>/<yyMMdd>`). Chamado na main thread (regra do
     * MapManager); null enquanto a versao nao foi lida do engine.
     */
    private fun currentVersionDir(): File? {
        val code = dataVersionCode ?: return null
        return runCatching {
            File(MapManager.nativeGetLocalMapsDirectory(code))
        }.getOrNull()
    }

    /** Regioes ja baixadas, montadas a partir dos .mwm no dir da versao. */
    private suspend fun installedItems(
        ctx: Context,
        versionDir: File?,
    ): List<RegionItem> {
        // Varredura de arquivos fora da main; nativeGetName exige a
        // thread original do storage, entao roda depois, na main.
        // Sem a versao ainda (engine subindo), cai na varredura total.
        val dir = versionDir ?: ctx.getExternalFilesDir(null)
        val files =
            withContext(Dispatchers.IO) {
                val walk = dir?.walkTopDown() ?: emptySequence<File>()
                walk.filter { it.isFile && it.extension == "mwm" }.toList()
            }
        return files.map { file ->
            val id = file.nameWithoutExtension
            RegionItem(
                id = id,
                name =
                    runCatching { MapManager.nativeGetName(id) }
                        .getOrNull()
                        ?.ifEmpty { null }
                        ?: id,
                parentName = "",
                description = "",
                sizeBytes = file.length(),
                status = RegionStatus.DOWNLOADED,
                progressPct = 0,
                expandable = false,
                category = CountryItem.CATEGORY_DOWNLOADED,
            )
        }
    }

    // ------------------------------------------------------------------

    private fun CountryItem.toRegionItem() =
        RegionItem(
            id = id,
            name = name.orEmpty(),
            parentName = directParentName.orEmpty(),
            description = description.orEmpty(),
            sizeBytes = size,
            status = status.toRegionStatus(),
            progressPct = progress.toInt().coerceIn(0, 100),
            expandable = isExpandable(),
            // Garante a secao "Baixadas" mesmo quando o item veio da
            // consulta root=null (que nao preenche a categoria).
            category =
                if (status == CountryItem.STATUS_DONE) {
                    CountryItem.CATEGORY_DOWNLOADED
                } else {
                    category
                },
        )

    private fun Int.toRegionStatus() =
        when (this) {
            CountryItem.STATUS_DONE -> RegionStatus.DOWNLOADED
            CountryItem.STATUS_PROGRESS,
            CountryItem.STATUS_APPLYING,
            CountryItem.STATUS_ENQUEUED,
            -> RegionStatus.DOWNLOADING
            CountryItem.STATUS_UPDATABLE -> RegionStatus.UPDATABLE
            CountryItem.STATUS_FAILED -> RegionStatus.FAILED
            else -> RegionStatus.AVAILABLE
        }

    private val storageCallback =
        object : MapManager.StorageCallback {
            override fun onStatusChanged(data: List<MapManager.StorageCallbackData>) {
                Timber.d("OM regions: status changed ${data.size} itens")
                refresh()
            }

            override fun onProgress(
                countryId: String,
                localSize: Long,
                remoteSize: Long,
            ) {
                if (remoteSize <= 0) return
                val pct = (localSize * 100 / remoteSize).toInt().coerceIn(0, 100)
                mutableItems.value =
                    mutableItems.value.map { item ->
                        if (item.id == countryId && item.status == RegionStatus.DOWNLOADING) {
                            item.copy(progressPct = pct)
                        } else {
                            item
                        }
                    }
            }
        }
}
