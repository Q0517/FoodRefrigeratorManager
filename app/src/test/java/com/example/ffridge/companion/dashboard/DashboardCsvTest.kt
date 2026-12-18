package com.example.ffridge.companion.dashboard

import com.example.ffridge.FoodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardCsvTest {

    @Test
    fun containsHeaderBomAndRowValues() {
        val row = DashboardFoodRow(
            food = FoodEntity(7, "牛奶", 2, "2026-12-20", "冷藏室"),
            remainingDays = 2,
            status = FoodStatus.SOON
        )

        val csv = DashboardCsv.build(listOf(row))

        assertTrue(
            csv.startsWith("\uFEFFID,食材名称,数量,到期日期,存放位置,状态,剩余天数\r\n")
        )
        assertTrue(csv.endsWith("7,牛奶,2,2026-12-20,冷藏室,即将过期,2\r\n"))
    }

    @Test
    fun escapesCommasQuotesAndNewlines() {
        assertEquals("普通文本", DashboardCsv.escape("普通文本"))
        assertEquals("\"a,b\"", DashboardCsv.escape("a,b"))
        assertEquals("\"a\"\"b\"", DashboardCsv.escape("a\"b"))
        assertEquals("\"a\nb\"", DashboardCsv.escape("a\nb"))
    }

    @Test
    fun invalidDateHasEmptyRemainingDays() {
        val row = DashboardFoodRow(
            food = FoodEntity(8, "面包", 1, "bad-date", "冰箱门架"),
            remainingDays = null,
            status = FoodStatus.INVALID
        )

        val csv = DashboardCsv.build(listOf(row))

        assertTrue(csv.endsWith("8,面包,1,bad-date,冰箱门架,日期无效,\r\n"))
    }

    @Test
    fun suggestedFileNameUsesCsvExtension() {
        val name = DashboardCsv.suggestedFileName(0L)
        assertTrue(name.startsWith("food_dashboard_"))
        assertTrue(name.endsWith(".csv"))
    }
}
