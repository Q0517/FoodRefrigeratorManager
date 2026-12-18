package com.example.ffridge.companion.dashboard

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PageBackground = Color(0xFFE1F5FE)
private val CardCream = Color(0xFFFFF8D6)
private val HeadingBlue = Color(0xFF0277BD)
private val SecondaryText = Color(0xFF546E7A)
private val ExpiredRed = Color(0xFFE53935)
private val SoonOrange = Color(0xFFFF9800)
private val NormalGreen = Color(0xFF4CAF50)
private val InvalidGray = Color(0xFF9E9E9E)
private val MintButton = Color(0xFFFFD928)
private val MintContent = Color(0xFF573D16)
private val TrackGray = Color(0xFFE0E0E0)

@Composable
fun DashboardScreen(viewModel: DashboardViewModel) {
    val stats by viewModel.stats.collectAsState()
    val message by viewModel.message.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCleanupDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            val snapshot = viewModel.stats.value
            if (snapshot == null || snapshot.rows.isEmpty()) {
                scope.launch { snackbarHostState.showSnackbar("没有可导出的食材数据") }
            } else {
                val csv = DashboardCsv.build(snapshot.rows)
                val rowCount = snapshot.rows.size
                scope.launch {
                    val success = withContext(Dispatchers.IO) {
                        writeCsv(context, uri, csv)
                    }
                    snackbarHostState.showSnackbar(
                        if (success) "已导出 $rowCount 条食材数据" else "导出失败，请重试"
                    )
                }
            }
        }
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.clearMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = PageBackground
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(
                text = "📊 冰箱数据看板",
                style = MaterialTheme.typography.headlineSmall,
                color = HeadingBlue
            )
            Text(
                text = "P2 伴生模块 · 数据来自主 App 的 Room 数据库",
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )
            Spacer(modifier = Modifier.height(12.dp))

            when (val currentStats = stats) {
                null -> LoadingCard()
                else -> {
                    if (currentStats.rows.isEmpty()) {
                        EmptyHintCard()
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    SummaryGrid(currentStats)
                    Spacer(modifier = Modifier.height(8.dp))
                    StatusChartCard(currentStats)
                    Spacer(modifier = Modifier.height(8.dp))
                    ExpiryBucketCard(currentStats)
                    Spacer(modifier = Modifier.height(8.dp))
                    LocationUsageCard(currentStats)
                    Spacer(modifier = Modifier.height(8.dp))
                    ActionsCard(
                        stats = currentStats,
                        onExportClick = {
                            exportLauncher.launch(DashboardCsv.suggestedFileName())
                        },
                        onCleanupClick = { showCleanupDialog = true }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "数据来源：food_table / storage_location",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText
                    )
                }
            }
        }
    }

    if (showCleanupDialog) {
        val expiredCount = stats?.status?.expired ?: 0
        AlertDialog(
            onDismissRequest = { showCleanupDialog = false },
            title = { Text("清理过期食材") },
            text = {
                Text("将从主 App 删除 $expiredCount 种已过期食材，此操作不可撤销。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCleanupDialog = false
                        viewModel.cleanupExpired()
                    }
                ) {
                    Text("确认清理")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCleanupDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun LoadingCard() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(modifier = Modifier.height(8.dp))
            Text("正在读取食材数据...", color = SecondaryText)
        }
    }
}

@Composable
private fun EmptyHintCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardCream)
    ) {
        Text(
            text = "还没有食材数据，请先在主 App 添加食材，看板会自动更新。",
            modifier = Modifier.padding(14.dp),
            color = SecondaryText
        )
    }
}

@Composable
private fun SummaryGrid(stats: DashboardStats) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryCard(
                title = "食材种类",
                value = "${stats.totalKinds} 种",
                accent = HeadingBlue,
                modifier = Modifier.weight(1f)
            )
            SummaryCard(
                title = "总数量",
                value = "${stats.totalQuantity} 件",
                accent = NormalGreen,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryCard(
                title = "已过期",
                value = "${stats.status.expired} 种",
                accent = ExpiredRed,
                modifier = Modifier.weight(1f)
            )
            SummaryCard(
                title = "即将过期",
                value = "${stats.status.soon} 种",
                accent = SoonOrange,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SummaryCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = CardCream)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun StatusChartCard(stats: DashboardStats) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardCream)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "食材状态分布",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                StatusDonutChart(
                    stats = stats,
                    modifier = Modifier.size(190.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            LegendRow("已过期", stats.status.expired, ExpiredRed)
            LegendRow("即将过期", stats.status.soon, SoonOrange)
            LegendRow("正常", stats.status.normal, NormalGreen)
            LegendRow("日期无效", stats.status.invalid, InvalidGray)
        }
    }
}

@Composable
private fun LegendRow(label: String, count: Int, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, CircleShape)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "$count 种",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun StatusDonutChart(
    stats: DashboardStats,
    modifier: Modifier = Modifier
) {
    val total = stats.totalKinds
    val segments = listOf(
        stats.status.expired to ExpiredRed,
        stats.status.soon to SoonOrange,
        stats.status.normal to NormalGreen,
        stats.status.invalid to InvalidGray
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 30.dp.toPx()
            val inset = strokeWidth / 2f
            val topLeft = Offset(inset, inset)
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)

            if (total == 0) {
                drawArc(
                    color = Color(0xFFCFD8DC),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth)
                )
            } else {
                var startAngle = -90f
                segments.forEach { (count, color) ->
                    if (count > 0) {
                        val sweepAngle = count.toFloat() / total.toFloat() * 360f
                        drawArc(
                            color = color,
                            startAngle = startAngle,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth)
                        )
                        startAngle += sweepAngle
                    }
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = total.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "种食材",
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )
        }
    }
}

@Composable
private fun ExpiryBucketCard(stats: DashboardStats) {
    val maxCount = stats.expiryBuckets.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    val barColors = listOf(
        ExpiredRed,
        SoonOrange,
        Color(0xFFFFC107),
        HeadingBlue,
        NormalGreen,
        InvalidGray
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardCream)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "到期时间分布",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            stats.expiryBuckets.forEachIndexed { index, bucket ->
                ChartBarRow(
                    label = bucket.label,
                    count = bucket.count,
                    maxCount = maxCount,
                    color = barColors.getOrElse(index) { HeadingBlue }
                )
                if (index != stats.expiryBuckets.lastIndex) {
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun ChartBarRow(
    label: String,
    count: Int,
    maxCount: Int,
    color: Color
) {
    val fraction = (count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "$count 种",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(TrackGray, RoundedCornerShape(5.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(10.dp)
                    .background(color, RoundedCornerShape(5.dp))
            )
        }
    }
}

@Composable
private fun LocationUsageCard(stats: DashboardStats) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardCream)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "存放位置占用",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (stats.locationUsage.isEmpty()) {
                Text("暂无位置数据", color = SecondaryText)
            } else {
                stats.locationUsage.forEachIndexed { index, usage ->
                    LocationUsageRow(usage)
                    if (index != stats.locationUsage.lastIndex) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationUsageRow(usage: LocationUsage) {
    val safeCapacity = usage.capacity.coerceAtLeast(1)
    val fraction = (usage.used.toFloat() / safeCapacity.toFloat()).coerceIn(0f, 1f)
    val overflow = usage.used > usage.capacity
    val barColor = when {
        overflow -> ExpiredRed
        usage.used >= usage.capacity -> SoonOrange
        else -> NormalGreen
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${usage.name} · ${usage.zoneLabel}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "${usage.used} / ${usage.capacity} 种" + if (overflow) "（超出）" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (overflow) ExpiredRed else SecondaryText
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(TrackGray, RoundedCornerShape(5.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(10.dp)
                    .background(barColor, RoundedCornerShape(5.dp))
            )
        }
    }
}

@Composable
private fun ActionsCard(
    stats: DashboardStats,
    onExportClick: () -> Unit,
    onCleanupClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardCream)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "数据操作",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = onExportClick,
                enabled = stats.rows.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MintButton,
                    contentColor = MintContent
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("📤 导出食材数据（CSV）")
            }
            Spacer(modifier = Modifier.height(6.dp))

            OutlinedButton(
                onClick = onCleanupClick,
                enabled = stats.status.expired > 0,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🧹 清理已过期食材（${stats.status.expired} 种）")
            }
            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "导出使用系统文件选择器，不需要存储权限；清理会直接删除主 App 中的过期食材。",
                style = MaterialTheme.typography.bodySmall,
                color = SecondaryText
            )
        }
    }
}

private fun writeCsv(context: Context, uri: Uri, csv: String): Boolean {
    return try {
        val output = context.contentResolver.openOutputStream(uri) ?: return false
        output.use { stream ->
            stream.write(csv.toByteArray(Charsets.UTF_8))
            stream.flush()
        }
        true
    } catch (e: Exception) {
        false
    }
}
