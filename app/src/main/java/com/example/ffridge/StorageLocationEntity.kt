package com.example.ffridge

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 冰箱中的存放位置。
 *
 * [capacity] 表示该位置最多能放多少“种”食材，用于位置占用率展示和智能推荐。
 */
@Entity(tableName = "storage_location")
data class StorageLocationEntity(
    @PrimaryKey
    val name: String,
    val zone: String,
    val capacity: Int,
    val sortOrder: Int
) {
    fun zoneEnum(): StorageZone = StorageZone.fromName(zone)

    companion object {
        val DEFAULT_LOCATIONS = listOf(
            StorageLocationEntity("冷藏室", StorageZone.FRIDGE.name, 12, 1),
            StorageLocationEntity("冷冻室", StorageZone.FREEZER.name, 8, 2),
            StorageLocationEntity("冰箱门架", StorageZone.DOOR.name, 6, 3),
            StorageLocationEntity("果蔬区", StorageZone.CRISPER.name, 8, 4)
        )
    }
}

/**
 * 位置的语义分区。智能推荐会先判断食材适合哪个分区，再在该分区里选择具体位置。
 */
enum class StorageZone(val label: String) {
    FRIDGE("冷藏区"),
    FREEZER("冷冻区"),
    DOOR("门架区"),
    CRISPER("果蔬区");

    companion object {
        fun fromName(value: String): StorageZone =
            entries.firstOrNull { it.name == value } ?: FRIDGE
    }
}
