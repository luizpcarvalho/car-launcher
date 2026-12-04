package app.carlauncher.core.data.trips

import androidx.room.withTransaction
import app.carlauncher.core.common.geo.GeoMath
import app.carlauncher.core.data.CarDatabase
import app.carlauncher.core.data.entity.TrackPointEntity
import app.carlauncher.core.data.entity.TripEntity
import app.carlauncher.core.model.GeoFix
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistencia de viagens (Etapa 5, tarefa 5.4): pontos ja chegam
 * decimados pelo TripLogic; a insercao e em lote dentro de uma transacao.
 */
@Singleton
class TripRepository
    @Inject
    constructor(
        private val database: CarDatabase,
    ) {
        private val dao get() = database.tripDao()

        val trips: Flow<List<TripEntity>> = dao.observeTrips()

        /** Abre uma viagem e devolve o id gerado. */
        suspend fun startTrip(startTimeMs: Long): Long =
            dao.insertTrip(
                TripEntity(
                    startTimeMs = startTimeMs,
                    endTimeMs = startTimeMs,
                    pointCount = 0,
                    distanceM = 0.0,
                ),
            )

        /**
         * Grava um lote de pontos e atualiza contagem/distancia da viagem.
         * [lastRecordedFix] e o ultimo ponto ja persistido (para a
         * distancia do primeiro item do lote); null na primeira gravacao.
         */
        suspend fun recordPoints(
            tripId: Long,
            fixes: List<GeoFix>,
            lastRecordedFix: GeoFix?,
        ) {
            if (fixes.isEmpty()) return
            val baseSeq = dao.nextSeq(tripId)
            val entities =
                fixes.mapIndexed { index, fix ->
                    TrackPointEntity(
                        tripId = tripId,
                        seq = baseSeq + index,
                        lat = fix.lat,
                        lon = fix.lon,
                        eleM = fix.altitudeM,
                        speedMps = fix.speedMps,
                        timeMs = fix.timeMs,
                    )
                }
            val distance =
                run {
                    var total = 0.0
                    var prev = lastRecordedFix
                    fixes.forEach { fix ->
                        if (prev != null) {
                            total +=
                                GeoMath.distanceMeters(
                                    prev.lat,
                                    prev.lon,
                                    fix.lat,
                                    fix.lon,
                                )
                        }
                        prev = fix
                    }
                    total
                }
            database.withTransaction {
                dao.insertPoints(entities)
                dao.addTripStats(tripId, fixes.size, distance)
            }
        }

        suspend fun pointsForTrip(tripId: Long): List<TrackPointEntity> = dao.pointsForTrip(tripId)

        suspend fun endTrip(
            tripId: Long,
            endTimeMs: Long,
        ) {
            dao.endTrip(tripId, endTimeMs)
        }

        suspend fun clearAll() = dao.deleteAllTrips()
    }
