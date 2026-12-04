package app.carlauncher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** App oculto da grade (RF-02); reversivel pela lista em Configuracoes (tarefa 2.4). */
@Entity(tableName = "hidden_apps")
data class HiddenAppEntity(
    @PrimaryKey val appKey: String,
)
