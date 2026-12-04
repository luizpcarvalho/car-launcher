package app.carlauncher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Viagem gravada (Etapa 5, tarefa 5.4). */
@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val pointCount: Int,
    val distanceM: Double,
)
