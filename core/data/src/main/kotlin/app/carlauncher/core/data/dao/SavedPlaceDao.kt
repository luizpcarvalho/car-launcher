package app.carlauncher.core.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.carlauncher.core.data.entity.RecentPlaceEntity
import app.carlauncher.core.data.entity.SavedPlaceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedPlaceDao {
    @Query("SELECT * FROM saved_places ORDER BY label COLLATE NOCASE")
    fun favorites(): Flow<List<SavedPlaceEntity>>

    /** Ids favoritos — a UI marca a estrela nos resultados da busca. */
    @Query("SELECT id FROM saved_places")
    fun favoriteIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(place: SavedPlaceEntity)

    @Query("DELETE FROM saved_places WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface RecentPlaceDao {
    @Query("SELECT * FROM recent_places ORDER BY usedAtMs DESC LIMIT :limit")
    fun recents(limit: Int = 10): Flow<List<RecentPlaceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(place: RecentPlaceEntity)

    @Query("DELETE FROM recent_places WHERE id = :id")
    suspend fun delete(id: String)
}
