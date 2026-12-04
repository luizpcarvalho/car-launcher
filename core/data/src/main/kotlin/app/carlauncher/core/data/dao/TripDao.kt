package app.carlauncher.core.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import app.carlauncher.core.data.entity.TrackPointEntity
import app.carlauncher.core.data.entity.TripEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Insert
    suspend fun insertTrip(trip: TripEntity): Long

    @Insert
    suspend fun insertPoints(points: List<TrackPointEntity>)

    @Query("SELECT * FROM trips ORDER BY startTimeMs DESC")
    fun observeTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM track_points WHERE tripId = :tripId ORDER BY seq ASC")
    suspend fun pointsForTrip(tripId: Long): List<TrackPointEntity>

    @Query("SELECT COALESCE(MAX(seq), -1) + 1 FROM track_points WHERE tripId = :tripId")
    suspend fun nextSeq(tripId: Long): Int

    @Query(
        "UPDATE trips SET pointCount = pointCount + :added, distanceM = distanceM + :distanceDelta WHERE id = :tripId",
    )
    suspend fun addTripStats(
        tripId: Long,
        added: Int,
        distanceDelta: Double,
    )

    @Query("UPDATE trips SET endTimeMs = :endTimeMs WHERE id = :tripId")
    suspend fun endTrip(
        tripId: Long,
        endTimeMs: Long,
    )

    @Query("DELETE FROM trips")
    suspend fun deleteAllTrips()
}
