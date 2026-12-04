package app.carlauncher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Estatistica de uso coletada pelo proprio launcher (base das ordenacoes MOST_USED/RECENT). */
@Entity(tableName = "app_usage")
data class AppUsageEntity(
    @PrimaryKey val packageName: String,
    val launchCount: Int,
    val lastLaunchedAtMs: Long,
)
