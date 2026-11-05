package com.zzu.zhizai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.ui.theme.WarningOrange
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoScreen(appGraph: AppGraph) {
    val coroutineScope = rememberCoroutineScope()
    val allTodos by appGraph.todoDao.getAllTodosFlow().collectAsState(initial = emptyList())

    var selectedCategory by remember { mutableStateOf("全部") }
    var showAddDialog by remember { mutableStateOf(false) }

    val categories = listOf("全部", "课程作业", "考试复习", "竞赛活动", "缴费充值", "日常")

    val filteredTodos = remember(allTodos, selectedCategory) {
        if (selectedCategory == "全部") allTodos
        else allTodos.filter { it.category == selectedCategory }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("智能待办清单", fontWeight = FontWeight.Bold, fontSize = 20.sp) },
                actions = {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "新增待办")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    // 模拟从微信/QQ截图导入一条通知待办
                    coroutineScope.launch {
                        appGraph.todoDao.insertTodo(
                            TodoItem(
                                title = "提交郑州大学首届AI智能体大赛申报表",
                                content = "一式两份交至综合管理中心209办公室，电子版发至邮箱",
                                deadlineText = "11月4日 17:00",
                                category = "竞赛活动",
                                source = TodoSource.SCREENSHOT
                            )
                        )
                    }
                },
                icon = { Icon(Icons.Default.PhotoCamera, contentDescription = null) },
                text = { Text("群聊截图导入示例") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // 分类选择横向列表
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, fontSize = 13.sp) }
                    )
                }
            }

            // 待办列表
            if (filteredTodos.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无相关待办，轻松无压力！", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredTodos, key = { it.id }) { item ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (item.isCompleted) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = item.isCompleted,
                                    onCheckedChange = { checked ->
                                        coroutineScope.launch {
                                            appGraph.todoDao.updateTodo(item.copy(isCompleted = checked))
                                        }
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.title,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = if (item.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (item.content.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(item.content, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(item.category, fontSize = 11.sp) },
                                            modifier = Modifier.height(24.dp)
                                        )
                                        if (item.deadlineText.isNotBlank()) {
                                            Spacer(Modifier.width(8.dp))
                                            Text("截止：${item.deadlineText}", fontSize = 12.sp, color = WarningOrange)
                                        }
                                        if (item.source == TodoSource.SCREENSHOT) {
                                            Spacer(Modifier.width(8.dp))
                                            Text("📷 截图识别", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                                IconButton(onClick = {
                                    coroutineScope.launch {
                                        appGraph.todoDao.deleteTodo(item.id)
                                    }
                                }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }

        // 新增待办弹窗
        if (showAddDialog) {
            var newTitle by remember { mutableStateOf("") }
            var newDeadline by remember { mutableStateOf("") }
            var newCat by remember { mutableStateOf("日常") }

            AlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = { Text("新增待办事项") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            label = { Text("任务标题") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newDeadline,
                            onValueChange = { newDeadline = it },
                            label = { Text("截止时间 (例如：周五 23:59)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (newTitle.isNotBlank()) {
                                coroutineScope.launch {
                                    appGraph.todoDao.insertTodo(
                                        TodoItem(
                                            title = newTitle.trim(),
                                            deadlineText = newDeadline.trim(),
                                            category = newCat,
                                            source = TodoSource.MANUAL
                                        )
                                    )
                                    showAddDialog = false
                                }
                            }
                        }
                    ) {
                        Text("保存")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAddDialog = false }) { Text("取消") }
                }
            )
        }
    }
}
