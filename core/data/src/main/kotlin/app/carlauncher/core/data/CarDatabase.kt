package app.carlauncher.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.carlauncher.core.data.dao.AppUsageDao
import app.carlauncher.core.data.dao.FavoriteAppDao
import app.carlauncher.core.data.dao.HiddenAppDao
import app.carlauncher.core.data.dao.TripDao
import app.carlauncher.core.data.entity.AppUsageEntity
import app.carlauncher.core.data.entity.FavoriteAppEntity
import app.carlauncher.core.data.entity.HiddenAppEntity
import app.carlauncher.core.data.entity.TrackPointEntity
import app.carlauncher.core.data.entity.TripEntity

@Database(
    entities = [
        FavoriteAppEntity::class,
        HiddenAppEntity::class,
        AppUsageEntity::class,
        TripEntity::class,
        TrackPointEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class CarDatabase : RoomDatabase() {
    abstract fun favoriteAppDao(): FavoriteAppDao

    abstract fun hiddenAppDao(): HiddenAppDao

    abstract fun appUsageDao(): AppUsageDao

    abstract fun tripDao(): TripDao

    companion object {
        /** v1 -> v2: cria `trips` e `track_points` (Etapa 5, tarefa 5.4). */
        private val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `trips` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`startTimeMs` INTEGER NOT NULL, " +
                            "`endTimeMs` INTEGER NOT NULL, " +
                            "`pointCount` INTEGER NOT NULL, " +
                            "`distanceM` REAL NOT NULL)",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `track_points` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`tripId` INTEGER NOT NULL, " +
                            "`seq` INTEGER NOT NULL, " +
                            "`lat` REAL NOT NULL, " +
                            "`lon` REAL NOT NULL, " +
                            "`eleM` REAL, " +
                            "`speedMps` REAL, " +
                            "`timeMs` INTEGER NOT NULL, " +
                            "FOREIGN KEY(`tripId`) REFERENCES `trips`(`id`) " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE)",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_track_points_tripId` " +
                            "ON `track_points`(`tripId`)",
                    )
                }
            }

        /** v2 -> v3: cria `saved_places` e `recent_places` (Etapa 9, tarefa 9.6). */
        private val MIGRATION_2_3 =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `saved_places` (" +
                            "`id` TEXT NOT NULL, " +
                            "`label` TEXT NOT NULL, " +
                            "`name` TEXT NOT NULL, " +
                            "`context` TEXT NOT NULL, " +
                            "`lat` REAL NOT NULL, " +
                            "`lon` REAL NOT NULL, " +
                            "`kind` TEXT NOT NULL, " +
                            "`createdAtMs` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`id`))",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `recent_places` (" +
                            "`id` TEXT NOT NULL, " +
                            "`name` TEXT NOT NULL, " +
                            "`context` TEXT NOT NULL, " +
                            "`lat` REAL NOT NULL, " +
                            "`lon` REAL NOT NULL, " +
                            "`kind` TEXT NOT NULL, " +
                            "`usedAtMs` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`id`))",
                    )
                }
            }

        /** v3 -> v4: remove `saved_places`/`recent_places` (busca agora e do Organic Maps). */
        private val MIGRATION_3_4 =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("DROP TABLE IF EXISTS `saved_places`")
                    db.execSQL("DROP TABLE IF EXISTS `recent_places`")
                }
            }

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
                        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                        .build()
                        .also { instance = it }
            }
    }
}
