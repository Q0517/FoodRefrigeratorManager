package com.example.ffridge

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val MintButtonColor = Color(0xFFFFD928)
private val MintButtonContent = Color(0xFF573D16)
private val PageBlue = Color(0xFF0277BD)
private val CardCream = Color(0xFFFFF8D6)

/**
 * 位置管理页：位置列表 -> 位置详情。
 * 列表页展示每个位置的容量和占用率，详情页展示该位置内的食材并支持修改容量和移动食材。
 */
@Composable
fun LocationManagementScreen(
    locations: List<StorageLocationEntity>,
    foods: List<Food>,
    onUpdateCapacity: (String, Int) -> Unit,
    onMoveFood: (Food, String) -> Unit
) {
    var selectedLocationName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedLocation = locations.firstOrNull { it.name == selectedLocationName }

    BackHandler(enabled = selectedLocation != null) {
        selectedLocationName = null
    }

    if (selectedLocation == null) {
        LocationListContent(
            locations = locations,
            foods = foods,
            onSelect = { selectedLocationName = it.name }
        )
    } else {
        LocationDetailContent(
            location = selectedLocation,
            allLocations = locations,
            foods = foods,
            onBack = { selectedLocationName = null },
            onUpdateCapacity = onUpdateCapacity,
            onMoveFood = onMoveFood
        )
    }
}

@Composable
private fun LocationListContent(
    locations: List<StorageLocationEntity>,
    foods: List<Food>,
    onSelect: (StorageLocationEntity) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "📍 比奇堡冰箱位置管理",
            style = MaterialTheme.typography.headlineSmall,
            color = PageBlue
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "点击位置查看详情；容量按可存放的食材种类数计算",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF546E7A)
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (locations.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text("还没有存放位置", color = Color.Gray)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(items = locations, key = { it.name }) { location ->
                    LocationSummaryCard(
                        location = location,
                        used = foods.count { it.location == location.name },
                        onClick = { onSelect(location) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LocationSummaryCard(
    location: StorageLocationEntity,
    used: Int,
    onClick: () -> Unit
) {
    val full = used >= location.capacity
    val overflow = used > location.capacity

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = CardCream)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = location.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = location.zoneEnum().label,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF0288D1)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            CapacityBar(used = used, capacity = location.capacity)
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "已放 $used / ${location.capacity} 种",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = when {
                        overflow -> "超出容量"
                        full -> "已满"
                        else -> "点击查看详情"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        overflow -> Color.Red
                        full -> Color(0xFFFF9800)
                        else -> Color(0xFF0288D1)
                    }
                )
            }
        }
    }
}

@Composable
private fun LocationDetailContent(
    location: StorageLocationEntity,
    allLocations: List<StorageLocationEntity>,
    foods: List<Food>,
    onBack: () -> Unit,
    onUpdateCapacity: (String, Int) -> Unit,
    onMoveFood: (Food, String) -> Unit
) {
    val locationFoods = foods.filter { it.location == location.name }
    val otherLocations = allLocations.filter { it.name != location.name }
    var showCapacityDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) {
                Text("← 返回位置列表")
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = location.zoneEnum().label,
                color = Color(0xFF0288D1),
                style = MaterialTheme.typography.labelMedium
            )
        }

        Text(
            text = "📍 ${location.name}",
            style = MaterialTheme.typography.headlineSmall,
            color = PageBlue
        )
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CardCream)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("容量：${locationFoods.size} / ${location.capacity} 种")
                    TextButton(onClick = { showCapacityDialog = true }) {
                        Text("修改容量")
                    }
                }
                CapacityBar(used = locationFoods.size, capacity = location.capacity)
                if (locationFoods.size > location.capacity) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "已超出容量，建议调大容量或移出部分食材",
                        color = Color.Red,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "这个位置里的食材",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(4.dp))

        if (locationFoods.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text("这个位置还没有食材", color = Color.Gray)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(items = locationFoods, key = { it.id }) { food ->
                    LocationFoodCard(
                        food = food,
                        otherLocations = otherLocations,
                        onMoveFood = onMoveFood
                    )
                }
            }
        }
    }

    if (showCapacityDialog) {
        CapacityDialog(
            location = location,
            onDismiss = { showCapacityDialog = false },
            onConfirm = { newCapacity ->
                onUpdateCapacity(location.name, newCapacity)
                showCapacityDialog = false
            }
        )
    }
}

@Composable
private fun LocationFoodCard(
    food: Food,
    otherLocations: List<StorageLocationEntity>,
    onMoveFood: (Food, String) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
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
        colors = CardDefaults.cardColors(containerColor = CardCream)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "食材名称：${food.name}",
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = status,
                    color = when {
                        days == null -> Color.Gray
                        days < 0 -> Color.Red
                        days <= 3 -> Color(0xFFFF9800)
                        else -> Color(0xFF4CAF50)
                    }
                )
            }
            Text("数量：${food.count}")
            Text("保质期：${food.shelfLife}")
            Spacer(modifier = Modifier.height(6.dp))

            if (otherLocations.isEmpty()) {
                Text("没有其他可移动的位置", color = Color.Gray)
            } else {
                Box {
                    Button(
                        onClick = { menuExpanded = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MintButtonColor,
                            contentColor = MintButtonContent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("移动到其他位置")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        otherLocations.forEach { target ->
                            DropdownMenuItem(
                                text = { Text(target.name) },
                                onClick = {
                                    menuExpanded = false
                                    onMoveFood(food, target.name)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapacityDialog(
    location: StorageLocationEntity,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var input by remember { mutableStateOf(location.capacity.toString()) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改${location.name}容量") },
        text = {
            Column {
                Text("容量按最多可存放的食材种类数计算。")
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { value ->
                        input = value.filter { it.isDigit() }.take(3)
                        error = ""
                    },
                    label = { Text("最多存放（种）") },
                    singleLine = true,
                    isError = error.isNotBlank()
                )
                if (error.isNotBlank()) {
                    Text(
                        text = error,
                        color = Color.Red,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val value = input.toIntOrNull()
                    if (value == null || value <= 0) {
                        error = "请输入大于 0 的整数"
                    } else {
                        onConfirm(value)
                    }
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun CapacityBar(used: Int, capacity: Int) {
    val safeCapacity = capacity.coerceAtLeast(1)
    val fraction = (used.toFloat() / safeCapacity).coerceIn(0f, 1f)
    val barColor = when {
        used > safeCapacity -> Color(0xFFD32F2F)
        used >= safeCapacity -> Color(0xFFFF9800)
        else -> Color(0xFF4CAF50)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .background(Color(0xFFE0E0E0), RoundedCornerShape(5.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(10.dp)
                .background(barColor, RoundedCornerShape(5.dp))
        )
    }
}
