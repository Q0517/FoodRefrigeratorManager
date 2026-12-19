package com.example.ffridge.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.ffridge.FoodDatabase
import com.example.ffridge.MainActivity
import com.example.ffridge.R

/** 读取主 App 的食材数据并发送“过期 / 临期”通知。 */
object ExpiryReminderNotifier {
    const val CHANNEL_ID = "expiry_reminders"
    private const val NOTIFICATION_ID = 4101
    private const val TAG = "ExpiryReminder"

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun canPostNotifications(context: Context): Boolean =
        hasPermission(context) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    suspend fun notifyIfNeeded(context: Context): ExpiryReminderSummary {
        val foods = FoodDatabase.getDatabase(context).foodDao().getAllFoodOnce()
        val summary = ExpiryReminderRules.summarize(foods)
        val manager = NotificationManagerCompat.from(context)

        if (!summary.hasDueFoods) {
            // 食材都处理完后，把旧提醒一并清掉
            manager.cancel(NOTIFICATION_ID)
            return summary
        }
        if (!canPostNotifications(context)) {
            // 没有通知权限时静默降级，App 内仍会显示提醒，不抛异常
            return summary
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ensureChannel(context)
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            .setContentTitle(summary.title())
            .setContentText(summary.shortText())
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary.detailText()))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .build()

        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "没有通知权限，跳过发送提醒", e)
        }
        return summary
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "食材过期提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "每天检查冰箱里已过期和 3 天内到期的食材"
        }
        manager.createNotificationChannel(channel)
    }
}
