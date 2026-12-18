package com.example.ffridge.companion.dashboard

import com.example.ffridge.FoodEntity
import com.example.ffridge.StorageLocationEntity
import com.example.ffridge.getRemainingDays

enum class FoodStatus(val label: String) {
    EXPIRED("已过期"),
    SOON("即将过期"),
    NORMAL("正常"),
    INVALID("日期无效")
}

data class DashboardFoodRow(
    val food: FoodEntity,
    val remainingDays: Long?,
    val status: FoodStatus
)

data class StatusBreakdown(
    val expired: Int,
    val soon: Int,
    val normal: Int,
    val invalid: Int
) {
    val total: Int
        get() = expired + soon + normal + invalid
}

data class ExpiryBucket(
    val label: String,
    val count: Int
)

data class LocationUsage(
    val name: String,
    val zoneLabel: String,
    val used: Int,
    val capacity: Int
)

data class DashboardStats(
    val rows: List<DashboardFoodRow>,
    val totalKinds: Int,
    val totalQuantity: Int,
    val status: StatusBreakdown,
    val expiryBuckets: List<ExpiryBucket>,
    val locationUsage: List<LocationUsage>
) {
    companion object {
        private val BUCKET_LABELS =
            listOf("已过期", "0-3天", "4-7天", "8-30天", "30天以上", "日期无效")

        fun empty(): DashboardStats = DashboardStats(
            rows = emptyList(),
            totalKinds = 0,
            totalQuantity = 0,
            status = StatusBreakdown(0, 0, 0, 0),
            expiryBuckets = BUCKET_LABELS.map { ExpiryBucket(it, 0) },
            locationUsage = emptyList()
        )

        fun from(
            foods: List<FoodEntity>,
            locations: List<StorageLocationEntity>
        ): DashboardStats {
            val rows = foods.map { food ->
                val days = getRemainingDays(food.shelfLife)
                val status = when {
                    days == null -> FoodStatus.INVALID
                    days < 0 -> FoodStatus.EXPIRED
                    days <= 3 -> FoodStatus.SOON
                    else -> FoodStatus.NORMAL
                }
                DashboardFoodRow(food, days, status)
            }

            val status = StatusBreakdown(
                expired = rows.count { it.status == FoodStatus.EXPIRED },
                soon = rows.count { it.status == FoodStatus.SOON },
                normal = rows.count { it.status == FoodStatus.NORMAL },
                invalid = rows.count { it.status == FoodStatus.INVALID }
            )

            val expiryBuckets = listOf(
                ExpiryBucket("已过期", rows.count { isNegative(it.remainingDays) }),
                ExpiryBucket("0-3天", rows.count { inRange(it.remainingDays, 0, 3) }),
                ExpiryBucket("4-7天", rows.count { inRange(it.remainingDays, 4, 7) }),
                ExpiryBucket("8-30天", rows.count { inRange(it.remainingDays, 8, 30) }),
                ExpiryBucket("30天以上", rows.count { greaterThan(it.remainingDays, 30) }),
                ExpiryBucket("日期无效", rows.count { it.remainingDays == null })
            )

            val locationUsage = locations
                .sortedWith(compareBy<StorageLocationEntity>({ it.sortOrder }, { it.name }))
                .map { location ->
                    LocationUsage(
                        name = location.name,
                        zoneLabel = location.zoneEnum().label,
                        used = foods.count { it.location == location.name },
                        capacity = location.capacity
                    )
                }

            return DashboardStats(
                rows = rows,
                totalKinds = rows.size,
                totalQuantity = foods.sumOf { it.count },
                status = status,
                expiryBuckets = expiryBuckets,
                locationUsage = locationUsage
            )
        }

        private fun isNegative(days: Long?): Boolean = days != null && days < 0

        private fun inRange(days: Long?, min: Long, max: Long): Boolean =
            days != null && days in min..max

        private fun greaterThan(days: Long?, threshold: Long): Boolean =
            days != null && days > threshold
    }
}
