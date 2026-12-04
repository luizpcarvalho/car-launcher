package app.carlauncher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** App fixado no dock (RF-02, tarefa 2.4). [appKey] = packageName ou packageName/className. */
@Entity(tableName = "favorite_apps")
data class FavoriteAppEntity(
    @PrimaryKey val appKey: String,
    val position: Int,
    val addedAtMs: Long,
)
