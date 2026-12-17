
package com.example.ffridge

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FoodViewModel(application: Application) :
    AndroidViewModel(application) {

    private val database = FoodDatabase.getDatabase(application)
    private val repository = FoodRepository(database.foodDao())
    private val locationRepository = LocationRepository(database.locationDao())

    // 监听数据库中的食材
    val allFood: StateFlow<List<FoodEntity>> =
        repository.allFood.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

    // 监听存放位置和容量
    val allLocations: StateFlow<List<StorageLocationEntity>> =
        locationRepository.allLocations.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            StorageLocationEntity.DEFAULT_LOCATIONS
        )

    // 添加食材
    fun insert(food: FoodEntity) {
        viewModelScope.launch {
            repository.insert(food)
        }
    }

    // 修改食材
    fun update(food: FoodEntity) {
        viewModelScope.launch {
            repository.update(food)
        }
    }

    // 删除食材
    fun delete(food: FoodEntity) {
        viewModelScope.launch {
            repository.delete(food)
        }
    }

    // 修改位置容量
    fun updateLocationCapacity(name: String, capacity: Int) {
        viewModelScope.launch {
            locationRepository.updateCapacity(name, capacity)
        }
    }
}