package app.carlauncher.core.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.carlauncher.core.data.entity.FavoriteAppEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteAppDao {
    @Query("SELECT * FROM favorite_apps ORDER BY position ASC")
    fun observeAll(): Flow<List<FavoriteAppEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FavoriteAppEntity)

    @Query("DELETE FROM favorite_apps WHERE appKey = :appKey")
    suspend fun deleteByKey(appKey: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_apps WHERE appKey = :appKey)")
    suspend fun exists(appKey: String): Boolean

    @Query("SELECT COUNT(*) FROM favorite_apps")
    suspend fun count(): Int

    @Query("SELECT MAX(position) FROM favorite_apps")
    suspend fun maxPosition(): Int?

    @Query("UPDATE favorite_apps SET position = :position WHERE appKey = :appKey")
    suspend fun updatePosition(
        appKey: String,
        position: Int,
    )

    @Query("SELECT * FROM favorite_apps ORDER BY position ASC")
    suspend fun getAll(): List<FavoriteAppEntity>
}
