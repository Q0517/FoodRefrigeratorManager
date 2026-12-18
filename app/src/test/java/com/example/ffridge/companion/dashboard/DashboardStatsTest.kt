package com.example.ffridge.companion.dashboard

import com.example.ffridge.FoodEntity
import com.example.ffridge.StorageLocationEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class DashboardStatsTest {

    private val locations = StorageLocationEntity.DEFAULT_LOCATIONS

    private fun dateOffset(days: Int): String {
        val utc = TimeZone.getTimeZone("UTC")
        val calendar = Calendar.getInstance(utc)
        calendar.add(Calendar.DAY_OF_YEAR, days)
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        format.timeZone = utc
        return format.format(calendar.time)
    }

    private fun food(
        id: Int,
        name: String,
        count: Int,
        shelfLife: String,
        location: String
    ) = FoodEntity(id, name, count, shelfLife, location)

    @Test
    fun classifiesFoodsAndCountsQuantities() {
        val foods = listOf(
            food(1, "牛奶", 2, dateOffset(-1), "冷藏室"),
            food(2, "牛肉", 1, dateOffset(2), "冷冻室"),
            food(3, "苹果", 3, dateOffset(10), "果蔬区"),
            food(4, "面包", 1, "bad-date", "冰箱门架")
        )

        val stats = DashboardStats.from(foods, locations)

        assertEquals(4, stats.totalKinds)
        assertEquals(7, stats.totalQuantity)
        assertEquals(1, stats.status.expired)
        assertEquals(1, stats.status.soon)
        assertEquals(1, stats.status.normal)
        assertEquals(1, stats.status.invalid)
        assertEquals(4, stats.status.total)
        assertEquals(listOf(1, 1, 0, 1, 0, 1), stats.expiryBuckets.map { it.count })
        assertEquals(
            listOf("冷藏室", "冷冻室", "冰箱门架", "果蔬区"),
            stats.locationUsage.map { it.name }
        )
        assertEquals(listOf(1, 1, 1, 1), stats.locationUsage.map { it.used })
    }

    @Test
    fun statusBoundariesMatchMainAppRules() {
        val foods = listOf(
            food(1, "今天到期", 1, dateOffset(0), "冷藏室"),
            food(2, "三天后", 1, dateOffset(3), "冷藏室"),
            food(3, "四天后", 1, dateOffset(4), "冷藏室"),
            food(4, "昨天", 1, dateOffset(-1), "冷藏室")
        )

        val rows = DashboardStats.from(foods, locations).rows

        assertEquals(FoodStatus.SOON, rows[0].status)
        assertEquals(FoodStatus.SOON, rows[1].status)
        assertEquals(FoodStatus.NORMAL, rows[2].status)
        assertEquals(FoodStatus.EXPIRED, rows[3].status)
    }

    @Test
    fun emptyFoodsStillReportLocationSlots() {
        val stats = DashboardStats.from(emptyList(), locations)

        assertEquals(0, stats.totalKinds)
        assertEquals(0, stats.totalQuantity)
        assertEquals(4, stats.locationUsage.size)
        assertTrue(stats.locationUsage.all { it.used == 0 })
        assertEquals(listOf(0, 0, 0, 0, 0, 0), stats.expiryBuckets.map { it.count })
    }
}
