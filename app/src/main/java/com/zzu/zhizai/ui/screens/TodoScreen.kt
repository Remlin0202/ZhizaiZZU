package com.zzu.zhizai.ui.screens

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.data.prefs.AppFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

internal val TODO_CATEGORIES = listOf("全部", "课程作业", "考试复习", "竞赛活动", "缴费充值", "日常")
internal val EDITABLE_TODO_CATEGORIES = TODO_CATEGORIES.drop(1)

/** 复用视觉截图编码逻辑，供「今日」截图导入与「待办」复用 */
suspend fun encodeUriForVision(
    resolver: ContentResolver,
    uri: Uri,
): String? = withContext(Dispatchers.IO) {
    runCatching {
        val raw = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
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
        } else {
            bmp
        }
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
        Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
}

/** 同源低饱和材质风格的待办行卡片 */
@Composable
fun TodoRowCard(
    item: TodoItem,
    showDelete: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (item.isCompleted) scheme.surfaceVariant.copy(alpha = 0.52f) else scheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onToggle(!item.isCompleted) },
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = item.isCompleted, onCheckedChange = onToggle)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isCompleted) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaParts = buildList {
                    add(item.category)
                    if (item.deadlineText.isNotBlank()) add("截止 ${item.deadlineText}")
                    if (item.source == TodoSource.SCREENSHOT) add("截图导入")
                    if (item.source == TodoSource.NEWS_RADAR) add("雷达转入")
                    if (item.source == TodoSource.DIDA365 || !item.externalId.isNullOrBlank()) add("滴答清单")
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
            if (showDelete) {
                IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** 复用新增/截图确认待办弹窗 */
@Composable
fun TodoDraftDialog(
    source: TodoSource,
    title: String,
    deadline: String,
    category: String,
    content: String,
    parseError: String?,
    onTitleChange: (String) -> Unit,
    onDeadlineChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (source == TodoSource.SCREENSHOT) "确认截图识别待办" else "新增待办事项")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                parseError?.let { err ->
                    Text(err, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    label = { Text("任务标题") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = deadline,
                    onValueChange = onDeadlineChange,
                    label = { Text("截止时间 (如：周五 23:59)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = onContentChange,
                    label = { Text("详细要求 / 地点") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(EDITABLE_TODO_CATEGORIES) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { onCategoryChange(cat) },
                            label = { Text(cat, fontSize = 11.sp) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = onConfirm) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoScreen(appGraph: AppGraph) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()
    val didaEnabled = uiPrefs.isFeatureEnabled(AppFeature.DIDA_SYNC)
    val allTodos by appGraph.todoDao.getAllTodosFlow().collectAsState(initial = emptyList())

    var selectedCategory by remember { mutableStateOf("全部") }
    var showAddDialog by remember { mutableStateOf(false) }
    var showDidaDialog by remember { mutableStateOf(false) }

    var isParsingPhoto by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var draftDeadline by remember { mutableStateOf("") }
    var draftCategory by remember { mutableStateOf("日常") }
    var draftContent by remember { mutableStateOf("") }
    var draftSource by remember { mutableStateOf(TodoSource.MANUAL) }
    var parseError by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            isParsingPhoto = true
            parseError = null
            draftSource = TodoSource.SCREENSHOT
            val base64 = encodeUriForVision(context.contentResolver, uri)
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
                draftCategory = if (draft.category in EDITABLE_TODO_CATEGORIES) draft.category else "日常"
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
        if (selectedCategory == "全部") allTodos else allTodos.filter { it.category == selectedCategory }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("智能待办", fontWeight = FontWeight.Bold, fontSize = 20.sp) },
                actions = {
                    if (didaEnabled) {
                        IconButton(onClick = { showDidaDialog = true }) {
                            Icon(Icons.Rounded.Sync, contentDescription = "滴答清单同步")
                        }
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
                text = { Text(if (isParsingPhoto) "正在识别截图…" else "截图导入待办") },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(TODO_CATEGORIES) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, fontSize = 13.sp) },
                    )
                }
            }
            if (filteredTodos.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("暂无相关待办", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredTodos, key = { it.id }) { item ->
                        TodoRowCard(
                            item = item,
                            showDelete = true,
                            onToggle = { checked ->
                                coroutineScope.launch {
                                    appGraph.didaSyncRepo.toggleComplete(item, checked)
                                }
                            },
                            onDelete = {
                                coroutineScope.launch {
                                    appGraph.didaSyncRepo.deleteTodo(item)
                                }
                            },
                        )
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
            }
        }

        if (showAddDialog) {
            TodoDraftDialog(
                source = draftSource,
                title = draftTitle,
                deadline = draftDeadline,
                category = draftCategory,
                content = draftContent,
                parseError = parseError,
                onTitleChange = { draftTitle = it },
                onDeadlineChange = { draftDeadline = it },
                onCategoryChange = { draftCategory = it },
                onContentChange = { draftContent = it },
                onConfirm = {
                    coroutineScope.launch {
                        appGraph.didaSyncRepo.addTodo(
                            TodoItem(
                                title = draftTitle.trim(),
                                content = draftContent.trim(),
                                deadlineText = draftDeadline.trim(),
                                category = draftCategory,
                                source = draftSource,
                            ),
                        )
                        showAddDialog = false
                    }
                },
                onDismiss = { showAddDialog = false },
            )
        }

        if (showDidaDialog) {
            DidaLoginDialog(
                appGraph = appGraph,
                onDismiss = { showDidaDialog = false },
            )
        }
    }
}
