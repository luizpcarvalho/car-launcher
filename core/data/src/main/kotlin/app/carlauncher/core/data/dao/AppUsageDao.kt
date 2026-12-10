package app.carlauncher.core.data.dao

import androidx.room.Dao
import androidx.room.Query
import app.carlauncher.core.data.entity.AppUsageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppUsageDao {
    // Sem upsert (ON CONFLICT ... DO UPDATE): exige SQLite >= 3.24 e a TS18
    // roda build mais antigo — UPDATE-then-INSERT é equivalente aqui.
    @Query(
        """
        UPDATE app_usage
        SET launchCount = launchCount + 1, lastLaunchedAtMs = :nowMs
        WHERE packageName = :packageName
        """,
    )
    suspend fun incrementLaunch(
        packageName: String,
        nowMs: Long,
    ): Int

    @Query(
        """
        INSERT INTO app_usage (packageName, launchCount, lastLaunchedAtMs)
        VALUES (:packageName, 1, :nowMs)
        """,
    )
    suspend fun insertLaunch(
        packageName: String,
        nowMs: Long,
    )

    suspend fun recordLaunch(
        packageName: String,
        nowMs: Long,
    ) {
        if (incrementLaunch(packageName, nowMs) == 0) {
            insertLaunch(packageName, nowMs)
        }
    }

    @Query("SELECT * FROM app_usage")
    fun observeAll(): Flow<List<AppUsageEntity>>
}
