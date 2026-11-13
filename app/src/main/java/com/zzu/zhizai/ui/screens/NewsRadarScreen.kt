package com.zzu.zhizai.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.ui.theme.SuccessGreen
import com.zzu.zhizai.ui.theme.WarningOrange
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsRadarScreen(appGraph: AppGraph) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val userProfile by appGraph.userProfile.collectAsState()

    var selectedTag by remember { mutableStateOf("全部") }
    var newsList by remember { mutableStateOf<List<CampusNews>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var summarizingId by remember { mutableStateOf<String?>(null) }
    var extractingTodoId by remember { mutableStateOf<String?>(null) }
    var syncError by remember { mutableStateOf<String?>(null) }

    // 新闻转待办确认弹窗状态
    var showTodoDialog by remember { mutableStateOf(false) }
    var todoHint by remember { mutableStateOf<String?>(null) }
    var draftTitle by remember { mutableStateOf("") }
    var draftDeadline by remember { mutableStateOf("") }
    var draftCategory by remember { mutableStateOf("竞赛活动") }
    var draftContent by remember { mutableStateOf("") }

    val tags = listOf("全部", "竞赛", "奖助", "保研", "讲座", "日常")
    val todoCategories = listOf("课程作业", "考试复习", "竞赛活动", "缴费充值", "日常")
    val timeFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    suspend fun reloadFromDb(tag: String) {
        newsList = appGraph.newsRepo.getNews(if (tag == "全部") null else tag)
    }

    fun triggerLiveSync(showToast: Boolean) {
        if (isSyncing) return
        coroutineScope.launch {
            isSyncing = true
            syncError = null
            runCatching { appGraph.newsRepo.syncLatestNews() }
                .onSuccess { res ->
                    reloadFromDb(selectedTag)
                    if (showToast) {
                        Toast.makeText(
                            context,
                            "已同步 ${res.totalCount} 条（学工网 ${res.studentCount} · 学校官网 ${res.universityCount}）",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                .onFailure { err ->
                    syncError = err.localizedMessage ?: "同步失败"
                    if (showToast) {
                        Toast.makeText(context, "抓取失败：${err.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            isSyncing = false
        }
    }

    LaunchedEffect(Unit) {
        isLoading = true
        reloadFromDb(selectedTag)
        isLoading = false

        val lastSync = appGraph.prefsStore.lastNewsSyncAt
        val stale = (System.currentTimeMillis() - lastSync) > TimeUnit.HOURS.toMillis(4)
        if (lastSync == 0L || stale) {
            triggerLiveSync(showToast = false)
        }
    }

    LaunchedEffect(selectedTag) {
        reloadFromDb(selectedTag)
    }

    LaunchedEffect(userProfile) {
        appGraph.newsRepo.rescoreAllByProfile()
        reloadFromDb(selectedTag)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Radar, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("官网资讯画像雷达", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        }
                        val lastAt = appGraph.prefsStore.lastNewsSyncAt
                        Text(
                            text = if (lastAt > 0L) {
                                "学生工作网 + 学校官网 · 更新于 ${timeFmt.format(Date(lastAt))}"
                            } else {
                                "数据源：学生工作网 + 郑大官网（待同步）"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = !isSyncing,
                        onClick = { triggerLiveSync(showToast = true) },
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "抓取最新官网通知", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(8.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "基于画像：${userProfile.college} · 偏好 ${userProfile.interestTags.joinToString("/")} 匹配排序",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isSyncing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }

            syncError?.let { err ->
                Text(
                    text = "⚠️ 最近抓取提示：$err（当前展示本地缓存）",
                    fontSize = 11.sp,
                    color = WarningOrange,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(tags) { t ->
                    FilterChip(
                        selected = selectedTag == t,
                        onClick = { selectedTag = t },
                        label = { Text(t, fontSize = 13.sp) },
                    )
                }
            }

            if (isLoading && newsList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (newsList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("该分类下暂无通知，点击右上角刷新试试", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(newsList, key = { it.id }) { news ->
                        val isStudentSource = news.id.startsWith("student_")
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(12.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(news.tag, fontSize = 11.sp) },
                                            modifier = Modifier.height(24.dp),
                                        )
                                        Surface(
                                            color = if (isStudentSource) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(
                                                text = if (isStudentSource) "学工重点" else "学校官网",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }

                                    Surface(
                                        color = if (news.matchScore >= 85) {
                                            SuccessGreen.copy(alpha = 0.15f)
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text(
                                            "${news.matchScore}% 匹配",
                                            color = if (news.matchScore >= 85) SuccessGreen else MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }

                                Spacer(Modifier.height(8.dp))
                                Text(news.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp)

                                if (news.aiSummary.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        "🤖 AI 要点：${news.aiSummary}",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        lineHeight = 18.sp,
                                    )
                                } else if (news.contentSnippet.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        news.contentSnippet,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 17.sp,
                                    )
                                }

                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "${news.sourceDepartment} · ${news.publishDate}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(
                                            enabled = summarizingId != news.id,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            onClick = {
                                                coroutineScope.launch {
                                                    summarizingId = news.id
                                                    appGraph.newsRepo.summarizeWithAi(news.id)
                                                        .onSuccess { reloadFromDb(selectedTag) }
                                                        .onFailure { err ->
                                                            Toast.makeText(
                                                                context,
                                                                err.localizedMessage ?: "AI 总结失败",
                                                                Toast.LENGTH_SHORT,
                                                            ).show()
                                                        }
                                                    summarizingId = null
                                                }
                                            },
                                        ) {
                                            Text(
                                                if (summarizingId == news.id) "提炼中..." else "AI总结",
                                                fontSize = 12.sp,
                                            )
                                        }

                                        TextButton(
                                            enabled = extractingTodoId != news.id,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            onClick = {
                                                coroutineScope.launch {
                                                    extractingTodoId = news.id
                                                    val (draft, hint) = appGraph.newsRepo.extractTodoDraft(news.id)
                                                    draftTitle = draft.title
                                                    draftDeadline = draft.deadlineText
                                                    draftCategory = if (draft.category in todoCategories) draft.category else "日常"
                                                    draftContent = draft.content
                                                    todoHint = hint
                                                    extractingTodoId = null
                                                    showTodoDialog = true
                                                }
                                            },
                                        ) {
                                            Icon(Icons.Default.AddTask, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                if (extractingTodoId == news.id) "解析..." else "转待办",
                                                fontSize = 12.sp,
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                runCatching {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(news.url))
                                                    context.startActivity(intent)
                                                }.onFailure {
                                                    Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.OpenInBrowser,
                                                contentDescription = "查看原文",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }

    if (showTodoDialog) {
        AlertDialog(
            onDismissRequest = { showTodoDialog = false },
            title = { Text("官网通知一键转待办", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    todoHint?.let { hint ->
                        Text(hint, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedTextField(
                        value = draftTitle,
                        onValueChange = { draftTitle = it },
                        label = { Text("待办标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = draftDeadline,
                        onValueChange = { draftDeadline = it },
                        label = { Text("截止时间") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = draftContent,
                        onValueChange = { draftContent = it },
                        label = { Text("说明 / 申报条件") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(todoCategories) { cat ->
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
                Button(
                    enabled = draftTitle.isNotBlank(),
                    onClick = {
                        coroutineScope.launch {
                            appGraph.todoDao.insertTodo(
                                TodoItem(
                                    title = draftTitle.trim(),
                                    content = draftContent.trim(),
                                    deadlineText = draftDeadline.trim(),
                                    category = draftCategory,
                                    source = TodoSource.NEWS_RADAR,
                                ),
                            )
                            appGraph.notifyWidgetsUpdated()
                            showTodoDialog = false
                            Toast.makeText(context, "✅ 已存入待办与全景时间轴", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Text("确认存入待办")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTodoDialog = false }) { Text("取消") }
            },
        )
    }
}
