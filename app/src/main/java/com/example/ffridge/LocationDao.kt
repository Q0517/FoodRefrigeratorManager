package com.example.ffridge

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {

    @Query("SELECT * FROM storage_location ORDER BY sortOrder ASC, name ASC")
    fun getAllLocations(): Flow<List<StorageLocationEntity>>

    @Query("UPDATE storage_location SET capacity = :capacity WHERE name = :name")
    suspend fun updateCapacity(name: String, capacity: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(locations: List<StorageLocationEntity>)
}
