package com.zzu.zhizai.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.data.news.NewsScorer
import com.zzu.zhizai.data.news.NewsSortMode
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val RADAR_TAGS = listOf("全部", "竞赛", "奖助", "保研", "讲座", "日常")

/**
 * 官网资讯雷达独立核心模块：
 * 实时抓取郑州大学官网与学工网通知，结合学生个人画像低饱和匹配打分、AI 提炼与一键转待办。
 */
@Composable
fun NewsRadarScreen(
    appGraph: AppGraph,
    reserveTopOrbSpace: Boolean = false,
    onOpenAiPrompt: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    val profile by appGraph.userProfile.collectAsStateWithLifecycle()
    val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()
    val allNews by appGraph.newsRepo.observeAllNews().collectAsState(initial = emptyList())

    var selectedTag by remember { mutableStateOf("全部") }
    var isSyncing by remember { mutableStateOf(false) }
    var syncError by remember { mutableStateOf<String?>(null) }
    var busyNewsId by remember { mutableStateOf<String?>(null) }
    var lastSyncAt by remember { mutableStateOf(appGraph.prefsStore.lastNewsSyncAt) }

    // 转待办弹窗状态（复用 TodoDraftDialog）
    var showTodoDialog by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var draftDeadline by remember { mutableStateOf("") }
    var draftCategory by remember { mutableStateOf("日常") }
    var draftContent by remember { mutableStateOf("") }
    var parseNotice by remember { mutableStateOf<String?>(null) }

    fun triggerLiveSync(showToast: Boolean) {
        if (isSyncing) return
        scope.launch {
            isSyncing = true
            syncError = null
            runCatching { appGraph.newsRepo.syncLatestNews() }
                .onSuccess { res ->
                    lastSyncAt = appGraph.prefsStore.lastNewsSyncAt
                    if (showToast) {
                        Toast.makeText(
                            context,
                            "已同步 ${res.totalCount} 条通知（学工网 ${res.studentCount} · 官网 ${res.universityCount}）",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                .onFailure { err ->
                    syncError = err.localizedMessage ?: "同步失败，请稍后重试"
                }
            isSyncing = false
        }
    }

    LaunchedEffect(Unit) {
        if (allNews.isEmpty()) {
            appGraph.newsRepo.getNews(null)
        }
        val stale = System.currentTimeMillis() - appGraph.prefsStore.lastNewsSyncAt > TimeUnit.HOURS.toMillis(4)
        if (appGraph.prefsStore.lastNewsSyncAt == 0L || stale) {
            triggerLiveSync(showToast = false)
        }
    }

    LaunchedEffect(profile) {
        appGraph.newsRepo.rescoreAllByProfile()
    }

    val visibleNews = remember(allNews, selectedTag, uiPrefs.newsSortMode) {
        val list = if (selectedTag == "全部") {
            allNews
        } else {
            allNews.filter { it.tag.contains(selectedTag, ignoreCase = true) || it.title.contains(selectedTag) }
        }
        NewsScorer.sortNews(list, uiPrefs.newsSortMode)
    }

    val headerReserveEnd by animateDpAsState(
        targetValue = if (reserveTopOrbSpace) 76.dp else 0.dp,
        animationSpec = tween(260),
        label = "radarHeaderOrbReserve",
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = headerReserveEnd),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "资讯雷达",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        letterSpacing = (-0.3).sp,
                    )
                    val tagPreview = profile.interestTags.take(3).joinToString(" · ").ifBlank { "全校公告" }
                    val syncTimeStr = if (lastSyncAt > 0L) {
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(lastSyncAt)) + " 更新"
                    } else {
                        "等待同步"
                    }
                    Text(
                        text = "画像：$tagPreview · $syncTimeStr",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                val tags = profile.interestTags.joinToString("、")
                                onOpenAiPrompt(
                                    "请结合我的个人画像（关注：$tags），调用官网资讯雷达筛选近期匹配度最高或快截止的通知，用简洁清单给我速览建议",
                                )
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "AI 速览",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onPrimaryContainer,
                            )
                        }
                    }

                    IconButton(
                        onClick = { triggerLiveSync(showToast = true) },
                        enabled = !isSyncing,
                        modifier = Modifier.size(36.dp),
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "同步官网公告")
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(RADAR_TAGS) { tag ->
                        FilterChip(
                            selected = selectedTag == tag,
                            onClick = { selectedTag = tag },
                            label = { Text(tag, fontSize = 12.5.sp) },
                        )
                    }
                }
                NewsSortControlRow(
                    visibleCount = visibleNews.size,
                    selectedTag = selectedTag,
                    sortMode = uiPrefs.newsSortMode,
                    onSelectMode = { mode -> appGraph.prefsStore.setNewsSortMode(mode) },
                )
            }
        }

        syncError?.let { err ->
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = err,
                        fontSize = 12.sp,
                        color = scheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }

        if (visibleNews.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = scheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (isSyncing) "正在抓取郑大官网与学工网通知…" else "该分类暂无公告",
                            fontSize = 13.5.sp,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(visibleNews, key = { it.id }) { news ->
                RadarNewsCard(
                    news = news,
                    isBusy = busyNewsId == news.id,
                    onSummarize = {
                        scope.launch {
                            busyNewsId = news.id
                            appGraph.newsRepo.summarizeWithAi(news.id)
                                .onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.localizedMessage ?: "提炼失败，请检查大模型 API 配置",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            busyNewsId = null
                        }
                    },
                    onConvertTodo = {
                        scope.launch {
                            busyNewsId = news.id
                            val (draft, notice) = appGraph.newsRepo.extractTodoDraft(news.id)
                            busyNewsId = null
                            draftTitle = draft.title
                            draftDeadline = draft.deadlineText
                            draftCategory = if (draft.category in EDITABLE_TODO_CATEGORIES) draft.category else "日常"
                            draftContent = draft.content
                            parseNotice = notice
                            showTodoDialog = true
                        }
                    },
                    onOpenOriginal = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(news.url)))
                        }.onFailure {
                            Toast.makeText(context, "无法打开链接：${news.url}", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }

        item {
            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(108.dp),
            )
        }
    }

    if (showTodoDialog) {
        TodoDraftDialog(
            source = TodoSource.NEWS_RADAR,
            title = draftTitle,
            deadline = draftDeadline,
            category = draftCategory,
            content = draftContent,
            parseError = parseNotice,
            onTitleChange = { draftTitle = it },
            onDeadlineChange = { draftDeadline = it },
            onCategoryChange = { draftCategory = it },
            onContentChange = { draftContent = it },
            onConfirm = {
                scope.launch {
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
                    Toast.makeText(context, "已加入待办清单", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showTodoDialog = false },
        )
    }
}

@Composable
private fun RadarNewsCard(
    news: CampusNews,
    isBusy: Boolean,
    onSummarize: () -> Unit,
    onConvertTodo: () -> Unit,
    onOpenOriginal: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (matchBg, matchInk) = when {
        news.matchScore >= 85 -> scheme.primaryContainer to scheme.onPrimaryContainer
        news.matchScore >= 68 -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = scheme.surface,
        modifier = Modifier.fillMaxWidth(),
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
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = matchBg,
                    ) {
                        Text(
                            text = if (news.matchScore >= 85) "高匹配 ${news.matchScore}%" else "匹配 ${news.matchScore}%",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = matchInk,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = scheme.surfaceVariant,
                    ) {
                        Text(
                            text = news.tag.ifBlank { "综合" },
                            fontSize = 10.5.sp,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text(
                        text = news.sourceDepartment,
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = news.publishDate,
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = news.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                lineHeight = 20.sp,
            )

            if (news.aiSummary.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "AI 提炼：${news.aiSummary}",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            } else if (news.contentSnippet.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = news.contentSnippet,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadarActionPill(
                    label = if (isBusy) "处理中…" else "AI 提炼",
                    icon = Icons.Rounded.AutoAwesome,
                    container = scheme.primaryContainer,
                    ink = scheme.onPrimaryContainer,
                    enabled = !isBusy,
                    loading = isBusy,
                    onClick = onSummarize,
                )
                RadarActionPill(
                    label = "转待办",
                    icon = Icons.Rounded.AddTask,
                    container = scheme.surfaceVariant,
                    ink = scheme.onSurfaceVariant,
                    enabled = !isBusy,
                    loading = false,
                    onClick = onConvertTodo,
                )
                Spacer(Modifier.weight(1f))
                RadarActionPill(
                    label = "原文",
                    icon = Icons.Rounded.OpenInBrowser,
                    container = scheme.surfaceVariant.copy(alpha = 0.65f),
                    ink = scheme.onSurfaceVariant,
                    enabled = true,
                    loading = false,
                    onClick = onOpenOriginal,
                )
            }
        }
    }
}

@Composable
private fun NewsSortControlRow(
    visibleCount: Int,
    selectedTag: String,
    sortMode: NewsSortMode,
    onSelectMode: (NewsSortMode) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val countLabel = if (selectedTag == "全部") {
            "共 $visibleCount 条公告"
        } else {
            "共 $visibleCount 条「$selectedTag」公告"
        }
        Text(
            text = countLabel,
            fontSize = 11.5.sp,
            color = scheme.onSurfaceVariant,
        )

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = scheme.surfaceVariant.copy(alpha = 0.65f),
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NewsSortMode.entries.forEach { mode ->
                    val selected = mode == sortMode
                    val icon = when (mode) {
                        NewsSortMode.MATCH_SCORE -> Icons.Rounded.AutoAwesome
                        NewsSortMode.TIME_DESC -> Icons.Rounded.Schedule
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) scheme.surface else androidx.compose.ui.graphics.Color.Transparent,
                        tonalElevation = if (selected) 1.dp else 0.dp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onSelectMode(mode) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = mode.label,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadarActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    container: androidx.compose.ui.graphics.Color,
    ink: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = container,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.8.dp, color = ink)
            } else {
                Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
            }
            Spacer(Modifier.width(4.dp))
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = ink)
        }
    }
}
