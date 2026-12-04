package app.carlauncher.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import app.carlauncher.core.data.dao.AppUsageDao
import app.carlauncher.core.data.dao.FavoriteAppDao
import app.carlauncher.core.data.dao.HiddenAppDao
import app.carlauncher.core.data.entity.AppUsageEntity
import app.carlauncher.core.data.entity.FavoriteAppEntity
import app.carlauncher.core.data.entity.HiddenAppEntity

@Database(
    entities = [FavoriteAppEntity::class, HiddenAppEntity::class, AppUsageEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class CarDatabase : RoomDatabase() {
    abstract fun favoriteAppDao(): FavoriteAppDao

    abstract fun hiddenAppDao(): HiddenAppDao

    abstract fun appUsageDao(): AppUsageDao

    companion object {
        @Volatile
        private var instance: CarDatabase? = null

        fun get(context: Context): CarDatabase =
            instance ?: synchronized(this) {
                instance
                    ?: Room
                        .databaseBuilder(
                            context.applicationContext,
                            CarDatabase::class.java,
                            "car_launcher.db",
                        ).build()
                        .also { instance = it }
            }
    }
}
