package app.carlauncher.feature.search

import android.content.Context
import app.carlauncher.core.common.search.QueryNormalizer
import app.carlauncher.core.common.search.SearchCandidate
import app.carlauncher.core.common.search.SearchRanker
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.Place
import app.carlauncher.core.model.PlaceKind
import app.carlauncher.core.model.PlaceSearch
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.sqlcipher.database.SQLiteDatabase
import timber.log.Timber
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Busca offline sobre `places.db` (Etapa 9, tarefas 9.1/9.5): abre o
 * SQLite **somente leitura** a partir do pacote de mapas, consulta a
 * tabela FTS5 com prefixos (`tok* AND tok*`) e reordena com
 * [SearchRanker] (texto + proximidade + importancia + tipo).
 *
 * O indice foi gerado com a mesma normalizacao de [QueryNormalizer] —
 * acentos e abreviaturas batem dos dois lados.
 */
@Singleton
class FtsPlaceSearch
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val mapPackRepository: MapPackRepository,
    ) : PlaceSearch {
        private val dbFile: File
            get() = File(mapPackRepository.packDir, DB_NAME)

        private val db: SQLiteDatabase? by lazy {
            val file = dbFile
            if (!file.exists()) {
                Timber.w("places.db ausente em %s", file.absolutePath)
                return@lazy null
            }
            runCatching {
                // O SQLite do sistema nao tem FTS5 em varios alvos
                // (API 29 do emulador); o SQLCipher traz um build
                // completo. loadLibs e idempotente.
                SQLiteDatabase.loadLibs(context)
                // passphrase null = banco sem criptografia (places.db e
                // so um SQLite comum; o SQLCipher entra pelo FTS5).
                SQLiteDatabase.openDatabase(
                    file.path,
                    null as String?,
                    null,
                    SQLiteDatabase.OPEN_READONLY,
                )
            }.onFailure { Timber.e(it, "falha ao abrir places.db") }.getOrNull()
        }

        override suspend fun search(
            query: String,
            near: LatLon?,
            limit: Int,
        ): List<Place> =
            withContext(Dispatchers.IO) {
                val parsed = QueryNormalizer.parse(query)
                if (parsed.tokens.isEmpty()) return@withContext emptyList()
                val database = db ?: return@withContext emptyList()

                var candidates = queryCandidates(database, parsed.ftsTerms, SEARCH_FETCH_LIMIT)
                var usedStreetFallback = false
                if (candidates.isEmpty() && parsed.houseNumber != null) {
                    // 9.4: numero nao existe no OSM -> resolve para a rua
                    // e marca como posicao aproximada.
                    candidates =
                        queryCandidates(database, parsed.ftsTermsWithoutNumber, SEARCH_FETCH_LIMIT)
                    usedStreetFallback = candidates.isNotEmpty()
                }
                if (candidates.isEmpty()) return@withContext emptyList()

                val ranked = SearchRanker.rank(candidates, near, limit)
                ranked.map { it.toPlace(approximate = usedStreetFallback) }
            }

        override suspend fun reverse(point: LatLon): Place? =
            withContext(Dispatchers.IO) {
                val database = db ?: return@withContext null
                for (boxDeg in REVERSE_BOXES_DEG) {
                    val candidates = queryBox(database, point, boxDeg, REVERSE_FETCH_LIMIT)
                    val best = pickNearest(candidates, point)
                    if (best != null) return@withContext best.toPlace(approximate = false)
                }
                null
            }

        // ---- SQL ----

        /** Mesma ordenacao de referencia do `verify_pack.py`:
         *  `place/` primeiro, depois bm25, importancia como desempate.
         *  `terms` ja chega com prefixo (`tok*`); junta com AND para o MATCH. */
        private fun queryCandidates(
            database: SQLiteDatabase,
            terms: List<String>,
            fetchLimit: Int,
        ): List<SearchCandidate> {
            if (terms.isEmpty()) return emptyList()
            val expression = terms.joinToString(" AND ")
            return runCatching {
                database
                    .rawQuery(
                        "SELECT kind, name, addr, lat, lon, importance, rank " +
                            "FROM places WHERE places MATCH ? " +
                            "ORDER BY CASE WHEN kind LIKE 'place/%' THEN 0 ELSE 1 END, " +
                            "rank, importance DESC LIMIT ?",
                        arrayOf(expression, fetchLimit.toString()),
                    ).use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(
                                    SearchCandidate(
                                        kind = cursor.getString(0),
                                        name = cursor.getString(1),
                                        addr = cursor.getString(2) ?: "",
                                        lat = cursor.getDouble(3),
                                        lon = cursor.getDouble(4),
                                        importance = cursor.getDouble(5),
                                        rank = cursor.getDouble(6),
                                    ),
                                )
                            }
                        }
                    }
            }.onFailure { Timber.w(it, "consulta FTS falhou: %s", expression) }
                .getOrDefault(emptyList())
        }

        private fun queryBox(
            database: SQLiteDatabase,
            center: LatLon,
            boxDeg: Double,
            fetchLimit: Int,
        ): List<SearchCandidate> =
            runCatching {
                database
                    .rawQuery(
                        "SELECT kind, name, addr, lat, lon, importance, 0.0 " +
                            "FROM places WHERE lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? " +
                            "LIMIT ?",
                        arrayOf(
                            (center.lat - boxDeg).toString(),
                            (center.lat + boxDeg).toString(),
                            (center.lon - boxDeg).toString(),
                            (center.lon + boxDeg).toString(),
                            fetchLimit.toString(),
                        ),
                    ).use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) {
                                add(
                                    SearchCandidate(
                                        kind = cursor.getString(0),
                                        name = cursor.getString(1),
                                        addr = cursor.getString(2) ?: "",
                                        lat = cursor.getDouble(3),
                                        lon = cursor.getDouble(4),
                                        importance = cursor.getDouble(5),
                                        rank = 0.0,
                                    ),
                                )
                            }
                        }
                    }
            }.getOrDefault(emptyList())

        // ---- selecao ----

        /**
         * Melhor candidato da caixa para geocodificacao reversa: prefere
         * endereco > rua > lugar > poi (contexto de navegacao), e dentro do
         * melhor tipo disponivel o mais proximo do ponto.
         */
        private fun pickNearest(
            candidates: List<SearchCandidate>,
            point: LatLon,
        ): SearchCandidate? {
            val tiered =
                candidates
                    .groupBy { kindTier(it.kind) }
                    .toSortedMap()
            for ((_, group) in tiered) {
                return group.minByOrNull {
                    SearchRanker.distanceKm(point.lat, point.lon, it.lat, it.lon)
                }
            }
            return null
        }

        private fun kindTier(kind: String): Int =
            when {
                kind == "address" -> 0
                kind.startsWith("road/") -> 1
                kind.startsWith("place/") -> 2
                kind.startsWith("poi/") -> 3
                else -> 4
            }

        private fun SearchCandidate.toPlace(approximate: Boolean): Place =
            Place(
                id = stableId(name, lat, lon),
                name = name,
                context = placeContext(kind, addr),
                position = position,
                kind = kind.toPlaceKind(),
                importance = importance,
                isApproximate = approximate,
            )

        companion object {
            private const val DB_NAME = "places.db"
            private const val SEARCH_FETCH_LIMIT = 80
            private const val REVERSE_FETCH_LIMIT = 3_000

            /** Caixas progressivas para `reverse`: ~2 km, ~15 km, ~100 km. */
            private val REVERSE_BOXES_DEG = doubleArrayOf(0.02, 0.15, 1.0)

            /** Id estavel do lugar: `nome|lat|lon` — casa favoritos/recents. */
            fun stableId(
                name: String,
                lat: Double,
                lon: Double,
            ): String = String.format(Locale.US, "%s|%.4f|%.4f", name, lat, lon)
        }
    }

private fun String.toPlaceKind(): PlaceKind =
    when {
        this == "address" -> PlaceKind.Address
        startsWith("place/city") -> PlaceKind.City
        startsWith("place/town") -> PlaceKind.Town
        startsWith("place/") -> PlaceKind.Neighborhood
        startsWith("road/motorway") || startsWith("road/trunk") -> PlaceKind.Highway
        startsWith("road/") -> PlaceKind.Street
        startsWith("poi/") -> PlaceKind.Poi
        else -> PlaceKind.Other
    }

private fun placeContext(
    kind: String,
    addr: String,
): String {
    val label =
        when {
            kind.startsWith("place/city") -> "Cidade"
            kind.startsWith("place/") -> "Localidade"
            kind.startsWith("road/") -> "Via"
            kind.startsWith("poi/") -> "Lugar"
            kind == "address" -> "Endereço"
            else -> "Lugar"
        }
    return if (addr.isNotEmpty()) "$label · $addr" else label
}
