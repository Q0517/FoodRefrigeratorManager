package com.example.ffridge.reminder

import com.example.ffridge.FoodEntity
import com.example.ffridge.getRemainingDays

data class ReminderItem(
    val food: FoodEntity,
    val daysLeft: Long
)

data class ExpiryReminderSummary(
    val expired: List<ReminderItem>,
    val soon: List<ReminderItem>
) {
    val totalCount: Int
        get() = expired.size + soon.size

    val hasDueFoods: Boolean
        get() = totalCount > 0

    fun title(): String = "冰箱提醒：$totalCount 种食材需要处理"

    fun shortText(): String = when {
        expired.isNotEmpty() && soon.isNotEmpty() ->
            "已过期 ${expired.size} 种，3 天内到期 ${soon.size} 种"
        expired.isNotEmpty() -> "已过期 ${expired.size} 种"
        soon.isNotEmpty() -> "3 天内到期 ${soon.size} 种"
        else -> "当前没有需要处理的食材"
    }

    fun detailText(): String {
        val parts = mutableListOf<String>()
        if (expired.isNotEmpty()) {
            parts += "已过期：" +
                expired.take(5).joinToString("、") { it.describe() } +
                if (expired.size > 5) " 等" else ""
        }
        if (soon.isNotEmpty()) {
            parts += "3 天内到期：" +
                soon.take(5).joinToString("、") { it.describe() } +
                if (soon.size > 5) " 等" else ""
        }
        return parts.joinToString("\n")
    }

    private fun ReminderItem.describe(): String = when {
        daysLeft < 0 -> "${food.name}（过期 ${-daysLeft} 天）"
        daysLeft == 0L -> "${food.name}（今天到期）"
        else -> "${food.name}（剩余 $daysLeft 天）"
    }
}

/** 把食材列表转换成“已过期 / 3 天内到期”的提醒摘要。 */
object ExpiryReminderRules {
    const val SOON_DAYS = 3L

    fun summarize(foods: List<FoodEntity>): ExpiryReminderSummary {
        val items = foods.mapNotNull { food ->
            val daysLeft = getRemainingDays(food.shelfLife) ?: return@mapNotNull null
            ReminderItem(food, daysLeft)
        }
        return ExpiryReminderSummary(
            expired = items.filter { it.daysLeft < 0 }.sortedBy { it.daysLeft },
            soon = items.filter { it.daysLeft in 0..SOON_DAYS }.sortedBy { it.daysLeft }
        )
    }
}
