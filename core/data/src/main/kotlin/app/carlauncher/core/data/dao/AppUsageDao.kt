package app.carlauncher.core.data.dao

import androidx.room.Dao
import androidx.room.Query
import app.carlauncher.core.data.entity.AppUsageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppUsageDao {
    @Query(
        """
        INSERT INTO app_usage (packageName, launchCount, lastLaunchedAtMs)
        VALUES (:packageName, 1, :nowMs)
        ON CONFLICT(packageName) DO UPDATE SET
            launchCount = launchCount + 1,
            lastLaunchedAtMs = :nowMs
        """,
    )
    suspend fun recordLaunch(
        packageName: String,
        nowMs: Long,
    )

    @Query("SELECT * FROM app_usage")
    fun observeAll(): Flow<List<AppUsageEntity>>
}
