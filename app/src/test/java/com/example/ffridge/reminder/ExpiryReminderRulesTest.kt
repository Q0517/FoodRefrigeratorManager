package com.example.ffridge.reminder

import com.example.ffridge.FoodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class ExpiryReminderRulesTest {

    @Test
    fun summarizeSeparatesExpiredSoonAndNormal() {
        val foods = listOf(
            food(1, "expired", dateOffset(-1)),
            food(2, "today", dateOffset(0)),
            food(3, "in3", dateOffset(3)),
            food(4, "in4", dateOffset(4)),
            food(5, "invalid", "bad-date")
        )

        val summary = ExpiryReminderRules.summarize(foods)

        assertEquals(1, summary.expired.size)
        assertEquals("expired", summary.expired.first().food.name)
        assertEquals(2, summary.soon.size)
        assertEquals(listOf("today", "in3"), summary.soon.map { it.food.name })
        assertEquals(3, summary.totalCount)
        assertTrue(summary.hasDueFoods)
    }

    @Test
    fun textsContainCountsAndFoodDetails() {
        val summary = ExpiryReminderRules.summarize(
            listOf(
                food(1, "Milk", dateOffset(-2)),
                food(2, "Egg", dateOffset(0)),
                food(3, "Bread", dateOffset(2))
            )
        )

        assertEquals("冰箱提醒：3 种食材需要处理", summary.title())
        assertTrue(summary.shortText().contains("已过期 1 种"))
        assertTrue(summary.shortText().contains("3 天内到期 2 种"))
        assertTrue(summary.detailText().contains("Milk（过期 2 天）"))
        assertTrue(summary.detailText().contains("Egg（今天到期）"))
        assertTrue(summary.detailText().contains("Bread（剩余 2 天）"))
    }

    @Test
    fun emptySummaryHasNoDueFoods() {
        val summary = ExpiryReminderRules.summarize(
            listOf(food(1, "normal", dateOffset(10)))
        )

        assertFalse(summary.hasDueFoods)
        assertEquals(0, summary.totalCount)
        assertTrue(summary.detailText().isEmpty())
    }

    private fun food(id: Int, name: String, shelfLife: String) =
        FoodEntity(id, name, 1, shelfLife, "冷藏室")

    private fun dateOffset(days: Long): String {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        calendar.add(Calendar.DAY_OF_YEAR, days.toInt())
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(calendar.time)
    }
}
