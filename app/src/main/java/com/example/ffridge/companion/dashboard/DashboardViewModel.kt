package com.example.ffridge.companion.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ffridge.FoodDatabase
import com.example.ffridge.FoodRepository
import com.example.ffridge.LocationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val database = FoodDatabase.getDatabase(application)
    private val foodRepository = FoodRepository(database.foodDao())
    private val locationRepository = LocationRepository(database.locationDao())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /**
     * 同时订阅食材和存放位置。null 表示首次数据还没从 Room 返回。
     */
    val stats: StateFlow<DashboardStats?> = combine(
        foodRepository.allFood,
        locationRepository.allLocations
    ) { foods, locations ->
        DashboardStats.from(foods, locations)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        null
    )

    /**
     * 清理已过期食材，演示伴生模块对主 App 数据的写操作。
     */
    fun cleanupExpired() {
        val expired = stats.value?.rows.orEmpty()
            .filter { it.status == FoodStatus.EXPIRED }

        if (expired.isEmpty()) {
            _message.value = "没有需要清理的过期食材"
            return
        }

        viewModelScope.launch {
            try {
                expired.forEach { foodRepository.delete(it.food) }
                _message.value = "已清理 ${expired.size} 种过期食材"
            } catch (e: Exception) {
                _message.value = "清理失败：${e.message ?: "未知错误"}"
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
