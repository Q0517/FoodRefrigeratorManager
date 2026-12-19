package com.example.ffridge

import android.app.Application
import com.example.ffridge.reminder.ExpiryReminderScheduler
import com.example.ffridge.reminder.ReminderPreferences

class FridgeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // 无论从主 App 还是数据看板启动，都保证每日提醒任务已注册
        if (ReminderPreferences.isEnabled(this)) {
            ExpiryReminderScheduler.schedule(this)
        }
    }
}
