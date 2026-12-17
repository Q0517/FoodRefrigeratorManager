
package com.example.ffridge

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [FoodEntity::class, StorageLocationEntity::class],
    version = 3,
    exportSchema = false
)
abstract class FoodDatabase : RoomDatabase() {

    abstract fun foodDao(): FoodDao

    abstract fun locationDao(): LocationDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE food_table ADD COLUMN location TEXT NOT NULL DEFAULT '鍐疯棌瀹?"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `storage_location` (" +
                        "`name` TEXT NOT NULL, " +
                        "`zone` TEXT NOT NULL, " +
                        "`capacity` INTEGER NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`name`))"
                )
                seedDefaultLocations(db)
            }
        }

        private val seedCallback = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                seedDefaultLocations(db)
            }
        }

        private fun seedDefaultLocations(db: SupportSQLiteDatabase) {
            StorageLocationEntity.DEFAULT_LOCATIONS.forEach { location ->
                db.execSQL(
                    "INSERT OR IGNORE INTO storage_location " +
                        "(name, zone, capacity, sortOrder) VALUES (?, ?, ?, ?)",
                    arrayOf<Any>(location.name, location.zone, location.capacity, location.sortOrder)
                )
            }
        }

        @Volatile
        private var INSTANCE: FoodDatabase? = null

        fun getDatabase(context: Context): FoodDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    FoodDatabase::class.java,
                    "food_database"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .addCallback(seedCallback)
                    .build()

                INSTANCE = instance
                instance
            }
        }
    }
}
