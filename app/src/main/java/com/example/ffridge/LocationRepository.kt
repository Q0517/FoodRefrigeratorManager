package com.example.ffridge

import kotlinx.coroutines.flow.Flow

class LocationRepository(
    private val locationDao: LocationDao
) {

    val allLocations: Flow<List<StorageLocationEntity>> =
        locationDao.getAllLocations()

    suspend fun updateCapacity(name: String, capacity: Int) {
        locationDao.updateCapacity(name, capacity)
    }
}
