package com.zzu.zhizai.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.ui.theme.WarningOrange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoScreen(appGraph: AppGraph) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val allTodos by appGraph.todoDao.getAllTodosFlow().collectAsState(initial = emptyList())

    var selectedCategory by remember { mutableStateOf("全部") }
    var showAddDialog by remember { mutableStateOf(false) }

    var isParsingPhoto by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var draftDeadline by remember { mutableStateOf("") }
    var draftCategory by remember { mutableStateOf("日常") }
    var draftContent by remember { mutableStateOf("") }
    var draftSource by remember { mutableStateOf(TodoSource.MANUAL) }
    var parseError by remember { mutableStateOf<String?>(null) }

    val categories = listOf("全部", "课程作业", "考试复习", "竞赛活动", "缴费充值", "日常")
    val editableCategories = categories.drop(1)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            isParsingPhoto = true
            parseError = null
            draftSource = TodoSource.SCREENSHOT
            val base64 = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@runCatching null
                    val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                        ?: return@runCatching Base64.encodeToString(raw, Base64.NO_WRAP)
                    val maxDim = 1280
                    val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                        val s = maxDim.toFloat() / maxOf(bmp.width, bmp.height)
                        Bitmap.createScaledBitmap(
                            bmp,
                            (bmp.width * s).toInt().coerceAtLeast(1),
                            (bmp.height * s).toInt().coerceAtLeast(1),
                            true,
                        )
                    } else bmp
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                    Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                }.getOrNull()
            }

            if (base64 == null) {
                isParsingPhoto = false
                Toast.makeText(context, "无法读取所选图片", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val result = appGraph.llmClient.analyzeScreenshotToTodoStructured(base64)
            isParsingPhoto = false
            result.onSuccess { draft ->
                draftTitle = draft.title
                draftDeadline = draft.deadlineText
                draftCategory = if (draft.category in editableCategories) draft.category else "日常"
                draftContent = draft.content
                showAddDialog = true
            }.onFailure { err ->
                parseError = err.localizedMessage ?: "截图解析失败，您可手动补充保存"
                draftTitle = ""
                draftDeadline = ""
                draftCategory = "日常"
                draftContent = ""
                showAddDialog = true
            }
        }
    }

    val filteredTodos = remember(allTodos, selectedCategory) {
        if (selectedCategory == "全部") allTodos
        else allTodos.filter { it.category == selectedCategory }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("智能待办清单", fontWeight = FontWeight.Bold, fontSize = 20.sp) },
                actions = {
                    IconButton(onClick = {
                        coroutineScope.launch {
                            appGraph.todoDao.insertTodo(
                                TodoItem(
                                    title = "提交郑州大学 AI 智能体创新大赛申报表",
                                    content = "演示导入：电子版与签字扫描件发至指定邮箱",
                                    deadlineText = "本周五 17:00",
                                    category = "竞赛活动",
                                    source = TodoSource.SCREENSHOT,
                                ),
                            )
                            appGraph.notifyWidgetsUpdated()
                            Toast.makeText(context, "已插入演示截图待办", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "插入示例")
                    }
                    IconButton(onClick = {
                        parseError = null
                        draftTitle = ""
                        draftDeadline = ""
                        draftCategory = "日常"
                        draftContent = ""
                        draftSource = TodoSource.MANUAL
                        showAddDialog = true
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "新增待办")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (!isParsingPhoto) {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    }
                },
                icon = {
                    if (isParsingPhoto) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null)
                    }
                },
                text = { Text(if (isParsingPhoto) "正在识别截图..." else "相册选截图转待办") },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, fontSize = 13.sp) },
                    )
                }
            }

            if (filteredTodos.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("暂无相关待办，轻松无压力！", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredTodos, key = { it.id }) { item ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (item.isCompleted) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = item.isCompleted,
                                    onCheckedChange = { checked ->
                                        coroutineScope.launch {
                                            appGraph.todoDao.updateTodo(item.copy(isCompleted = checked))
                                            appGraph.notifyWidgetsUpdated()
                                        }
                                    },
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.title,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = if (item.isCompleted) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    if (item.content.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            item.content,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(item.category, fontSize = 11.sp) },
                                            modifier = Modifier.height(24.dp),
                                        )
                                        if (item.deadlineText.isNotBlank()) {
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "截止：${item.deadlineText}",
                                                fontSize = 12.sp,
                                                color = WarningOrange,
                                            )
                                        }
                                        val sourceBadge = when (item.source) {
                                            TodoSource.SCREENSHOT -> "📷 截图识别"
                                            TodoSource.NEWS_RADAR -> "📡 官网雷达"
                                            else -> null
                                        }
                                        if (sourceBadge != null) {
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                sourceBadge,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                                IconButton(onClick = {
                                    coroutineScope.launch {
                                        appGraph.todoDao.deleteTodo(item.id)
                                        appGraph.notifyWidgetsUpdated()
                                    }
                                }) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "删除",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }

        if (showAddDialog) {
            AlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = {
                    Text(if (draftSource == TodoSource.SCREENSHOT) "确认截图识别待办" else "新增待办事项")
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        parseError?.let { err ->
                            Text(err, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                        }
                        OutlinedTextField(
                            value = draftTitle,
                            onValueChange = { draftTitle = it },
                            label = { Text("任务标题") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = draftDeadline,
                            onValueChange = { draftDeadline = it },
                            label = { Text("截止时间 (如：周五 23:59)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = draftContent,
                            onValueChange = { draftContent = it },
                            label = { Text("详细要求 / 地点") },
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(editableCategories) { cat ->
                                FilterChip(
                                    selected = draftCategory == cat,
                                    onClick = { draftCategory = cat },
                                    label = { Text(cat, fontSize = 11.sp) },
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = draftTitle.isNotBlank(),
                        onClick = {
                            coroutineScope.launch {
                                appGraph.todoDao.insertTodo(
                                    TodoItem(
                                        title = draftTitle.trim(),
                                        content = draftContent.trim(),
                                        deadlineText = draftDeadline.trim(),
                                        category = draftCategory,
                                        source = draftSource,
                                    ),
                                )
                                appGraph.notifyWidgetsUpdated()
                                showAddDialog = false
                            }
                        },
                    ) {
                        Text("保存")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAddDialog = false }) { Text("取消") }
                },
            )
        }
    }
}
