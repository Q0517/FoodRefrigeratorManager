
package com.example.ffridge

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import com.example.ffridge.companion.dashboard.DashboardActivity
import com.example.ffridge.reminder.ExpiryReminderNotifier
import com.example.ffridge.reminder.ExpiryReminderScheduler
import com.example.ffridge.reminder.ReminderPreferences

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FridgePage()
        }
    }
}

@Composable

fun FridgePage() {

    var selectedPage by remember { mutableStateOf(0) }
    val foodViewModel: FoodViewModel = viewModel()
    val context = LocalContext.current
    val shelfLifeRepository = remember(context) { ShelfLifeRepository(context) }
    val foodData by foodViewModel.allFood.collectAsState()
    val storageLocations by foodViewModel.allLocations.collectAsState()
    val locationOptions =
        if (storageLocations.isEmpty()) StorageLocationEntity.DEFAULT_LOCATIONS else storageLocations
    val foodList = foodData.map { food ->
        Food(
            food.id,
            food.name,
            food.count,
            food.shelfLife,
            food.location
        )
    }.toMutableList()

    var name by remember { mutableStateOf("") }
    var countStr by remember { mutableStateOf("") }
    // 联网查询状态
    var isQueryingShelf by remember { mutableStateOf(false) }
    var shelfQueryMessage by remember { mutableStateOf("") }

// 启动协程，用于执行联网查询
    val scope = rememberCoroutineScope()
    var shelf by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("冷藏室") }
    var locationHint by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("全部") }
    var message by remember { mutableStateOf("") }
    var editingFood by remember { mutableStateOf<Food?>(null) }
    // 食材页在“添加/修改表单”和“食材列表”之间切换，避免表单长期占满下方空间
    var showForm by remember { mutableStateOf(false) }

    // 每日过期提醒：开关状态、通知权限和操作提示
    var remindersEnabled by remember { mutableStateOf(ReminderPreferences.isEnabled(context)) }
    var notificationPermissionGranted by remember {
        mutableStateOf(ExpiryReminderNotifier.hasPermission(context))
    }
    var reminderStatus by remember { mutableStateOf("") }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionGranted = granted
        if (granted) {
            ReminderPreferences.setEnabled(context, true)
            remindersEnabled = true
            ExpiryReminderScheduler.schedule(context)
            reminderStatus = "提醒已开启"
        } else {
            ReminderPreferences.setEnabled(context, false)
            remindersEnabled = false
            ExpiryReminderScheduler.cancel(context)
            ExpiryReminderNotifier.cancel(context)
            reminderStatus = "未授予通知权限，已改为 App 内提醒"
        }
    }

    LaunchedEffect(Unit) {
        if (remindersEnabled) {
            ExpiryReminderScheduler.schedule(context)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            remindersEnabled && !notificationPermissionGranted
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 统计各种状态的数量
    val expiredCount = foodList.count {
        (getRemainingDays(it.shelfLife) ?: 0L) < 0
    }

    val soonCount = foodList.count {
        val days = getRemainingDays(it.shelfLife) ?: 999L
        days in 0L..3L
    }

    val normalCount = foodList.count {
        (getRemainingDays(it.shelfLife) ?: -999L) > 3
    }

    // 根据筛选条件显示食材
    val filteredList = foodList.filter { item ->
        val days = getRemainingDays(item.shelfLife) ?: 999L

        val matchStatus = when (filter) {
            "已过期" -> days < 0
            "即将过期" -> days in 0L..3L
            "正常" -> days > 3
            else -> true
        }

        matchStatus
    }
// 按照剩余保质期排序
    val sortedList = filteredList.sortedBy {
        getRemainingDays(it.shelfLife) ?: Long.MAX_VALUE
    }
    val mintButtonColors = ButtonDefaults.buttonColors(
        containerColor = Color(0xFFFFD928),
        contentColor = Color(0xFF573D16)
    )

    val mintTextButtonColors = ButtonDefaults.textButtonColors(
        contentColor = Color(0xFF0288D1)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE1F5FE))
            .padding(16.dp)
    ) {
        // 首页
        if (selectedPage == 0) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(30.dp))

                Text(
                    text = "🍍 欢迎来到比奇堡！",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color(0xFF0277BD)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "🧽 海绵宝宝的冰箱管理站",
                    style = MaterialTheme.typography.titleMedium
                )

                Spacer(modifier = Modifier.height(24.dp))

                // 没有通知权限或通知被系统关闭时，首页仍然用卡片做 App 内提醒
                if (expiredCount + soonCount > 0) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFFE0B2)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "🔔 有 ${expiredCount + soonCount} 种食材需要处理",
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "已过期 ${expiredCount} 种，即将过期 ${soonCount} 种",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            TextButton(onClick = { selectedPage = 1 }) {
                                Text("去处理")
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFFF8D6)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Text("📦 食材总数：${foodList.size} 种")
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("🔴 已过期：${expiredCount} 种")
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("🟠 即将过期：${soonCount} 种")
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("🟢 正常：${normalCount} 种")
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "记得及时检查冰箱里的食材哦！",
                    color = Color(0xFF0277BD)
                )
            }
        }
        if (selectedPage == 1) {
            Text(
                text = "🍍 比奇堡冰箱管理站 🧽",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0277BD),
                    fontSize = 23.sp
                )
            )
            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "食材状态统计",
                style = MaterialTheme.typography.titleMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("已过期：${expiredCount}种", color = Color.Red)

                Text("即将过期：${soonCount}种", color = Color(0xFFFF9800))

                Text("正常：${normalCount}种", color = Color(0xFF4CAF50))
            }

            Spacer(modifier = Modifier.height(4.dp))

            Spacer(modifier = Modifier.height(4.dp))

            // 食材状态筛选
            Text("食材筛选")

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = { filter = "全部" },
                ) {
                    Text("全部")
                }

                TextButton(
                    onClick = { filter = "已过期" },
                ) {
                    Text("已过期")
                }

                TextButton(
                    onClick = { filter = "即将过期" },
                ) {
                    Text("即将过期")
                }

                TextButton(
                    onClick = { filter = "正常" },
                ) {
                    Text("正常")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (!showForm) {
                Button(
                    onClick = {
                        name = ""
                        countStr = ""
                        shelf = ""
                        locationHint = ""
                        shelfQueryMessage = ""
                        editingFood = null
                        message = ""
                        showForm = true
                    },
                    colors = mintButtonColors,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("➕ 添加食材")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (editingFood == null) "添加食材" else "修改食材",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFF0277BD)
                    )
                    TextButton(
                        onClick = {
                            showForm = false
                            name = ""
                            countStr = ""
                            shelf = ""
                            locationHint = ""
                            shelfQueryMessage = ""
                            editingFood = null
                            message = ""
                        }
                    ) {
                        Text("返回列表")
                    }
                }
            }

            if (message.isNotEmpty()) {
                Text(
                    text = message,
                    color = Color.Red,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (showForm) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    // 输入食材名称
                    OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    locationHint = ""
                },
                label = { Text("食材名称") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(55.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            // 输入数量
            OutlinedTextField(
                value = countStr,
                onValueChange = { countStr = it },
                label = { Text("数量") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(55.dp)
            )
            Button(
                onClick = {
                    if (name.isBlank()) {
                        shelfQueryMessage = "请先输入食材名称"
                    } else {
                        scope.launch {
                            isQueryingShelf = true
                            shelfQueryMessage = "正在联网查询..."

                            try {
                                val result = shelfLifeRepository.query(name.trim(), location)
                                shelf = result.date ?: ""
                                shelfQueryMessage = result.message
                            } catch (e: Exception) {
                                shelf = ""
                                shelfQueryMessage = "联网查询失败，请检查网络后重试"
                            } finally {
                                isQueryingShelf = false
                            }
                        }
                    }
                },
                enabled = !isQueryingShelf,
                modifier = Modifier.fillMaxWidth(),
                colors = mintButtonColors
            ) {
                Text(if (isQueryingShelf) "正在查询..." else "🌐 联网查询保质期")
            }

            if (shelfQueryMessage.isNotEmpty()) {
                Text(
                    text = shelfQueryMessage,
                    color = Color(0xFF0277BD),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            // 输入保质期
            OutlinedTextField(
                value = shelf,
                onValueChange = { shelf = it },
                label = { Text("保质期（yyyy-MM-dd）") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(55.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))
// 添加食材
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "选择存放位置："
                )
                TextButton(
                    onClick = {
                        if (name.isBlank()) {
                            locationHint = "请先输入食材名称，再使用智能推荐"
                        } else {
                            val recommendation = LocationAdvisor.recommend(
                                foodName = name,
                                locations = locationOptions,
                                foods = foodData,
                                excludeFoodId = editingFood?.id
                            )
                            if (recommendation == null) {
                                locationHint = "暂时没有可用的存放位置"
                            } else {
                                location = recommendation.location.name
                                val capacityText =
                                    "${recommendation.occupancy}/${recommendation.location.capacity} 种"
                                locationHint = buildString {
                                    append("建议放在 ${recommendation.location.name}：")
                                    append(recommendation.reason)
                                    append("（已放 $capacityText")
                                    if (recommendation.isFull) {
                                        append("，已满，建议调整容量或先移出食材")
                                    }
                                    append("）")
                                }
                            }
                        }
                    }
                ) {
                    Text("✨ 智能推荐位置")
                }
            }

            if (locationHint.isNotEmpty()) {
                Text(
                    text = locationHint,
                    color = Color(0xFF0277BD),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))

            locationOptions.chunked(2).forEach { rowLocations ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowLocations.forEachIndexed { index, storageLocation ->
                        Button(
                            onClick = {
                                location = storageLocation.name
                                locationHint = ""
                            },
                            modifier = Modifier.weight(1f),
                            colors = mintButtonColors
                        ) {
                            Text(
                                if (location == storageLocation.name) {
                                    "✓ ${storageLocation.name}"
                                } else {
                                    storageLocation.name
                                }
                            )
                        }

                        if (index < rowLocations.size - 1) {
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    val cnt = countStr.toIntOrNull()

                    when {
                        name.isBlank() -> {
                            message = "请输入食材名称"
                        }

                        cnt == null || cnt <= 0 -> {
                            message = "数量必须是大于0的整数"
                        }

                        !isValidDate(shelf) -> {
                            message = "日期格式错误，请输入 yyyy-MM-dd"
                        }

                        else -> {
                            if (editingFood == null) {
                                // 添加新食材
                                val newId = (foodData.maxOfOrNull { it.id } ?: 0) + 1

                                foodViewModel.insert(
                                    FoodEntity(
                                        newId,
                                        name.trim(),
                                        cnt,
                                        shelf,
                                        location
                                    )
                                )

                                message = "添加成功"
                            } else {
                                // 修改已有食材
                                val oldFood = editingFood!!

                                foodViewModel.update(
                                    FoodEntity(
                                        oldFood.id,
                                        name.trim(),
                                        cnt,
                                        shelf,
                                        location
                                    )
                                )

                                message = "修改成功"
                            }

                            name = ""
                            countStr = ""
                            shelf = ""
                            locationHint = ""
                            shelfQueryMessage = ""
                            editingFood = null
                            showForm = false
                        }
                    }
                },
                colors = mintButtonColors,
                modifier = Modifier.fillMaxWidth()

            ) {
                Text(if (editingFood == null) "添加食材" else "保存修改")
            }
            Spacer(modifier = Modifier.height(16.dp))
                }
            } else {
                // 显示食材列表及过期状态
                // 按存放位置筛选

                LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (sortedList.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (foodList.isEmpty()) "🧊 还没有食材" else "当前筛选条件下没有食材",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFF0277BD)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (foodList.isEmpty()) "点击上方「添加食材」开始记录" else "换一个筛选条件试试",
                                color = Color.Gray
                            )
                        }
                    }
                }
                items(items = sortedList) { food ->

                    val days = getRemainingDays(food.shelfLife)

                    val status = when {
                        days == null -> "日期无效"
                        days < 0 -> "已过期"
                        days <= 3 -> "即将过期"
                        else -> "正常"
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFFF8D6)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = "食材名称：${food.name}"
                            )
                            Text(
                                text = "📍 存放位置：${food.location}",
                                color = Color(0xFF0288D1)
                            )


                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "数量：${food.count}"
                                )

                                Spacer(modifier = Modifier.width(12.dp))

                                Button(
                                    colors = mintButtonColors,
                                    onClick = {
                                        foodViewModel.update(
                                            FoodEntity(
                                                food.id,
                                                food.name,
                                                food.count + 1,
                                                food.shelfLife,
                                                food.location
                                            )
                                        )
                                    }

                                ) {
                                    Text("+")
                                }

                                Button(
                                    colors = mintButtonColors,
                                    onClick = {
                                        if (food.count > 1) {
                                            foodViewModel.update(
                                                FoodEntity(
                                                    food.id,
                                                    food.name,
                                                    food.count - 1,
                                                    food.shelfLife,
                                                    food.location
                                                )
                                            )
                                        } else {
                                            message = "食材数量不能小于1"
                                        }
                                    }
                                ) {
                                    Text("-")
                                }
                            }


                            Text(
                                text = "保质期：${food.shelfLife}"
                            )

                            Text(
                                text = "状态：$status",
                                color = when {
                                    days == null -> Color.Gray
                                    days < 0 -> Color.Red
                                    days <= 3 -> Color(0xFFFF9800)
                                    else -> Color(0xFF4CAF50)
                                }
                            )

                            Text(
                                text = when {
                                    days == null -> "剩余时间：日期无效"
                                    days < 0 -> "已超过保质期 ${-days} 天"
                                    days == 0L -> "今天到期"
                                    else -> "剩余 ${days} 天"
                                }
                            )
                            Spacer(modifier = Modifier.height(8.dp))

// 删除食材按钮
                            Button(
                                colors = mintButtonColors,
                                onClick = {
                                    foodViewModel.delete(
                                        FoodEntity(
                                            food.id,
                                            food.name,
                                            food.count,
                                            food.shelfLife
                                        )
                                    )
                                    message = "已删除：${food.name}"
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("删除食材")

                            }

                            Spacer(modifier = Modifier.height(8.dp))

// 修改食材按钮
                            Button(
                                onClick = {
                                    editingFood = food
                                    location = food.location
                                    name = food.name
                                    countStr = food.count.toString()
                                    shelf = food.shelfLife
                                    locationHint = ""
                                    message = "正在修改：${food.name}"
                                    showForm = true
                                },
                                colors = mintButtonColors,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("修改食材")
                            }
                        }
                    }
                }
            }
            }
            // 原来的食材管理代码到这里结束
        }
        // 位置管理页面
        if (selectedPage == 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LocationManagementScreen(
                    locations = locationOptions,
                    foods = foodList,
                    onUpdateCapacity = { locationName, capacity ->
                        foodViewModel.updateLocationCapacity(locationName, capacity)
                    },
                    onMoveFood = { food, newLocation ->
                        foodViewModel.update(
                            FoodEntity(
                                food.id,
                                food.name,
                                food.count,
                                food.shelfLife,
                                newLocation
                            )
                        )
                    }
                )
            }
        }
        if (selectedPage == 0) {
            Spacer(modifier = Modifier.weight(1f))
        }
        // 我的页面
        if (selectedPage == 3) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(30.dp))

                Text(
                    text = "🧽",
                    style = MaterialTheme.typography.displayLarge
                )

                Text(
                    text = "海绵宝宝的冰箱管家",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color(0xFF0277BD)
                )

                Spacer(modifier = Modifier.height(24.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFFF1D6)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Text("📦 食材总数：${foodList.size} 种")
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("🔔 需要提醒：${expiredCount + soonCount} 种")
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("🎨 主题：海绵宝宝")
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("📱 版本：1.2")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFFF1D6)
                    )
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "🔔 每日食材提醒",
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = when {
                                        remindersEnabled && notificationPermissionGranted ->
                                            "已开启，每天检查已过期和 3 天内到期的食材"
                                        remindersEnabled ->
                                            "通知权限未开启，点击开关重新授权"
                                        else -> "已关闭，开启后每天检查一次"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF6B4E00)
                                )
                            }
                            Switch(
                                checked = remindersEnabled,
                                onCheckedChange = { wantEnabled ->
                                    if (wantEnabled) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !notificationPermissionGranted
                                        ) {
                                            reminderStatus = "请在系统弹窗中允许通知权限"
                                            notificationPermissionLauncher.launch(
                                                Manifest.permission.POST_NOTIFICATIONS
                                            )
                                        } else {
                                            ReminderPreferences.setEnabled(context, true)
                                            remindersEnabled = true
                                            ExpiryReminderScheduler.schedule(context)
                                            reminderStatus = "提醒已开启"
                                        }
                                    } else {
                                        ReminderPreferences.setEnabled(context, false)
                                        remindersEnabled = false
                                        ExpiryReminderScheduler.cancel(context)
                                        ExpiryReminderNotifier.cancel(context)
                                        reminderStatus = "提醒已关闭"
                                    }
                                }
                            )
                        }

                        if (remindersEnabled && !notificationPermissionGranted) {
                            TextButton(
                                onClick = {
                                    notificationPermissionLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS
                                    )
                                }
                            ) {
                                Text("授权通知权限")
                            }
                        }

                        if (remindersEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = {
                                        if (!ExpiryReminderNotifier.canPostNotifications(context)) {
                                            reminderStatus = if (
                                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                !ExpiryReminderNotifier.hasPermission(context)
                                            ) {
                                                "请先授予通知权限"
                                            } else {
                                                "系统通知已关闭，请在设置中开启"
                                            }
                                        } else {
                                            scope.launch {
                                                val summary =
                                                    ExpiryReminderNotifier.notifyIfNeeded(context)
                                                reminderStatus = if (summary.hasDueFoods) {
                                                    "已发送提醒：${summary.shortText()}"
                                                } else {
                                                    "当前没有已过期或 3 天内到期的食材"
                                                }
                                            }
                                        }
                                    }
                                ) {
                                    Text("立即检查")
                                }
                                if (reminderStatus.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = reminderStatus,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF0277BD)
                                    )
                                }
                            }
                        } else if (reminderStatus.isNotEmpty()) {
                            Text(
                                text = reminderStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF0277BD)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        context.startActivity(Intent(context, DashboardActivity::class.java))
                    },
                    colors = mintButtonColors,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("📊 打开数据看板（P2 伴生模块）")
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "感谢使用比奇堡冰箱管理站！",
                    color = Color(0xFF0277BD)
                )
            }
        }
        NavigationBar(
            containerColor = Color(0xFFFFF8D6)
        ) {
            NavigationBarItem(
                selected = selectedPage == 0,
                onClick = { selectedPage = 0 },
                icon = { Text("🏠") },
                label = { Text("首页") }
            )

            NavigationBarItem(
                selected = selectedPage == 1,
                onClick = { selectedPage = 1 },
                icon = { Text("🧊") },
                label = { Text("食材") }
            )

            NavigationBarItem(
                selected = selectedPage == 2,
                onClick = { selectedPage = 2 },
                icon = { Text("🔔") },
                label = { Text("位置管理") }
            )

            NavigationBarItem(
                selected = selectedPage == 3,
                onClick = { selectedPage = 3 },
                icon = { Text("👤") },
                label = { Text("我的") }
            )
        }
    }
}