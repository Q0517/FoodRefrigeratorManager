package com.example.ffridge.reminder

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** WorkManager 的后台检查任务，每天检查一次食材。 */
class ExpiryReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            ExpiryReminderNotifier.notifyIfNeeded(applicationContext)
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "检查过期食材失败", e)
            // 数据库暂时不可用时稍后重试，而不是让后台任务直接失败
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "ExpiryReminderWorker"
    }
}
