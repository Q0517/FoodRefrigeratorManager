package com.example.ffridge.companion.dashboard

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DashboardCsv {
    private const val BOM = "\uFEFF"
    private const val HEADER = "ID,食材名称,数量,到期日期,存放位置,状态,剩余天数"

    fun build(rows: List<DashboardFoodRow>): String {
        val builder = StringBuilder(BOM)
        builder.append(HEADER).append("\r\n")

        rows.forEach { row ->
            val food = row.food
            builder.append(food.id).append(',')
            builder.append(escape(food.name)).append(',')
            builder.append(food.count).append(',')
            builder.append(escape(food.shelfLife)).append(',')
            builder.append(escape(food.location)).append(',')
            builder.append(row.status.label).append(',')
            builder.append(row.remainingDays?.toString().orEmpty()).append("\r\n")
        }
        return builder.toString()
    }

    fun escape(value: String): String {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuote) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }

    fun suggestedFileName(now: Long = System.currentTimeMillis()): String {
        val format = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        return "food_dashboard_${format.format(Date(now))}.csv"
    }
}
