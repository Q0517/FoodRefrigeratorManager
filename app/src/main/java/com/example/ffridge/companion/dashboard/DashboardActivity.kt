package com.example.ffridge.companion.dashboard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * P2 数据看板的独立入口。
 * 在桌面有单独图标，也可以从主 App“我的”页面打开。
 */
class DashboardActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dashboardViewModel: DashboardViewModel = viewModel()
            DashboardScreen(viewModel = dashboardViewModel)
        }
    }
}
