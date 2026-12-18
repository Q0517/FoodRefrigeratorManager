package com.example.ffridge

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

// 计算距离过期还有多少天
fun getRemainingDays(shelfLife: String): Long? {
    return try {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        format.isLenient = false
        format.timeZone = TimeZone.getTimeZone("UTC")

        val expiryDate = format.parse(shelfLife) ?: return null
        val todayText = format.format(Date())
        val today = format.parse(todayText) ?: return null

        TimeUnit.MILLISECONDS.toDays(
            expiryDate.time - today.time
        )
    } catch (e: Exception) {
        null
    }
}

// 检查日期格式是否正确
fun isValidDate(date: String): Boolean {
    return try {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        format.isLenient = false
        format.parse(date)?.let {
            format.format(it) == date
        } ?: false
    } catch (e: Exception) {
        false
    }
}

// 获取食材状态
fun getFoodStatus(days: Long): String {
    return when {
        days < 0 -> "已过期"
        days <= 3 -> "即将过期"
        else -> "正常"
    }
}
