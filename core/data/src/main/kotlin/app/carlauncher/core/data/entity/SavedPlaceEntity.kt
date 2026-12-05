package app.carlauncher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Lugar salvo como favorito (Etapa 9, tarefa 9.6): Casa, Trabalho ou
 * qualquer ponto nomeado pelo usuario. [id] e a chave estavel do lugar
 * (`nome|lat|lon` com 4 casas) — casa com [Place.id] gerado na busca.
 */
@Entity(tableName = "saved_places")
data class SavedPlaceEntity(
    @PrimaryKey val id: String,
    val label: String,
    val name: String,
    val context: String,
    val lat: Double,
    val lon: Double,
    val kind: String,
    val createdAtMs: Long,
)

/**
 * Lugar usado recentemente como destino (Etapa 9, tarefa 9.6).
 * Upsert por [id] atualiza [usedAtMs] — a lista mostra os mais recentes.
 */
@Entity(tableName = "recent_places")
data class RecentPlaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val context: String,
    val lat: Double,
    val lon: Double,
    val kind: String,
    val usedAtMs: Long,
)
