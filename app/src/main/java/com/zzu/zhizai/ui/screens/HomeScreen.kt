package com.zzu.zhizai.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.data.model.UserProfile
import com.zzu.zhizai.data.prefs.AppFeature
import com.zzu.zhizai.data.prefs.UiPrefs
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal fun resolveVisibleHomeSegments(todoEnabled: Boolean): List<Int> =
    if (todoEnabled) listOf(0, 1, 2) else listOf(0, 2)

private data class CourseDisplayItem(
    val course: Course,
    val startTime: LocalTime,
    val endTime: LocalTime,
)

/**
 * 「今日」高频工作台：
 * 只聚合高频日常信息（下节焦点 · 自适应闹钟 · 今日时间轴 · 全量待办 · 周课表），
 * 不混入宿舍电费 / 一卡通等低频设施卡片。
 */
@Composable
fun HomeScreen(
    appGraph: AppGraph,
    reserveTopOrbSpace: Boolean = false,
    requestedSegment: Int? = null,
    segmentRequestNonce: Long = 0L,
    onNavigateToChat: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    val authStatus by appGraph.authRepo.statusFlow.collectAsStateWithLifecycle()
    val profile by appGraph.userProfile.collectAsStateWithLifecycle()
    val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()
    val didaStatus by appGraph.didaSyncRepo.statusFlow.collectAsStateWithLifecycle()
    val allTodos by appGraph.todoDao.getAllTodosFlow().collectAsState(initial = emptyList())

    val todoEnabled = uiPrefs.isFeatureEnabled(AppFeature.TODO)
    val alarmEnabled = uiPrefs.isFeatureEnabled(AppFeature.ALARM)
    val assistantEnabled = uiPrefs.isFeatureEnabled(AppFeature.ASSISTANT)
    val emptyRoomEnabled = uiPrefs.isFeatureEnabled(AppFeature.EMPTY_ROOM)
    val didaEnabled = uiPrefs.isFeatureEnabled(AppFeature.DIDA_SYNC)
    val radarEnabled = uiPrefs.isFeatureEnabled(AppFeature.RADAR)

    val today = remember { LocalDate.now() }
    val tomorrow = remember { today.plusDays(1) }
    val realCurrentWeek = remember(today) { appGraph.courseRepo.currentTeachingWeek(today) }

    var activeSegment by remember { mutableIntStateOf(0) } // 0=时间轴, 1=待办, 2=周课表
    LaunchedEffect(todoEnabled) {
        if (!todoEnabled && activeSegment == 1) {
            activeSegment = 0
        }
    }
    LaunchedEffect(segmentRequestNonce) {
        if (segmentRequestNonce > 0L && requestedSegment != null) {
            val target = requestedSegment.coerceIn(0, 2)
            activeSegment = if (target == 1 && !todoEnabled) 0 else target
        }
    }
    var selectedCategory by remember { mutableStateOf("全部") }
    var schedulePreviewWeek by remember { mutableIntStateOf(realCurrentWeek) }
    var scheduleSelectedDay by remember { mutableIntStateOf(today.dayOfWeek.value) }

    var todayCourses by remember { mutableStateOf<List<CourseDisplayItem>>(emptyList()) }
    var tomorrowFirstCourse by remember { mutableStateOf<CourseDisplayItem?>(null) }
    var weekCoursesByDay by remember { mutableStateOf<Map<Int, List<CourseDisplayItem>>>(emptyMap()) }
    var isUsingSample by remember { mutableStateOf(true) }
    var isSyncing by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }
    var showDidaDialog by remember { mutableStateOf(false) }

    // 截图识图 / 新增待办草稿状态
    var showTodoDialog by remember { mutableStateOf(false) }
    var isParsingPhoto by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var draftDeadline by remember { mutableStateOf("") }
    var draftCategory by remember { mutableStateOf("日常") }
    var draftContent by remember { mutableStateOf("") }
    var draftSource by remember { mutableStateOf(TodoSource.MANUAL) }
    var parseError by remember { mutableStateOf<String?>(null) }

    suspend fun enrichCourses(courses: List<Course>): List<CourseDisplayItem> {
        return courses.sortedBy { it.startSection }.map { c ->
            val fallbackStart = runCatching { LocalTime.parse(c.startTime) }.getOrNull()
            val fallbackEnd = runCatching { LocalTime.parse(c.endTime) }.getOrNull()
            val startPair = appGraph.courseRepo.getSectionTime(c.startSection)
            val endPair = appGraph.courseRepo.getSectionTime(c.endSection)
            CourseDisplayItem(
                course = c,
                startTime = fallbackStart ?: startPair.first,
                endTime = fallbackEnd ?: endPair.second,
            )
        }
    }

    suspend fun reloadTodayData() {
        isUsingSample = appGraph.courseRepo.isUsingSampleData()
        todayCourses = enrichCourses(appGraph.courseRepo.getCoursesForDate(today))
        val tomorrowWeek = appGraph.courseRepo.currentTeachingWeek(tomorrow)
        val tomorrowList = enrichCourses(
            appGraph.courseRepo.getCoursesForDay(tomorrowWeek, tomorrow.dayOfWeek.value),
        )
        tomorrowFirstCourse = tomorrowList.firstOrNull()
    }

    suspend fun reloadWeekGrid(week: Int) {
        val grouped = (1..7).associateWith { day ->
            enrichCourses(appGraph.courseRepo.getCoursesForDay(week, day))
        }
        weekCoursesByDay = grouped
    }

    LaunchedEffect(authStatus.loggedIn, authStatus.lastLoginAt) {
        reloadTodayData()
        reloadWeekGrid(schedulePreviewWeek)
    }

    LaunchedEffect(schedulePreviewWeek) {
        reloadWeekGrid(schedulePreviewWeek)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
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
                showTodoDialog = true
            }.onFailure { err ->
                parseError = err.localizedMessage ?: "截图解析失败，您可手动补充保存"
                draftTitle = ""
                draftDeadline = ""
                draftCategory = "日常"
                draftContent = ""
                showTodoDialog = true
            }
        }
    }

    fun openNewTodoDialog() {
        parseError = null
        draftTitle = ""
        draftDeadline = ""
        draftCategory = "日常"
        draftContent = ""
        draftSource = TodoSource.MANUAL
        showTodoDialog = true
    }

    val pendingTodos = remember(allTodos) { allTodos.filter { !it.isCompleted } }
    val filteredTodos = remember(allTodos, selectedCategory) {
        if (selectedCategory == "全部") allTodos else allTodos.filter { it.category == selectedCategory }
    }
    val headerReserveEnd by animateDpAsState(
        targetValue = if (reserveTopOrbSpace) 76.dp else 0.dp,
        animationSpec = tween(260),
        label = "homeHeaderOrbReserve",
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
            TodayHeader(
                today = today,
                currentWeek = realCurrentWeek,
                campus = profile.campus,
                isUsingSample = isUsingSample,
                loggedIn = authStatus.loggedIn,
                isSyncing = isSyncing,
                reserveEndDp = headerReserveEnd,
                onSyncOrLogin = {
                    if (authStatus.loggedIn) {
                        scope.launch {
                            isSyncing = true
                            val summary = appGraph.syncCampusAll()
                            reloadTodayData()
                            reloadWeekGrid(schedulePreviewWeek)
                            isSyncing = false
                            Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                        }
                    } else {
                        showLoginDialog = true
                    }
                },
            )
        }

        item {
            TodayFocusHeroCard(
                todayCourses = todayCourses,
                tomorrowFirst = tomorrowFirstCourse,
                pendingCount = pendingTodos.size,
                uiPrefs = uiPrefs,
                profile = profile,
                recordedAlarmNote = appGraph.prefsStore.alarmSummaryText.orEmpty(),
                showTodoCount = todoEnabled,
                showAlarmSection = alarmEnabled,
                showAskZhiyou = assistantEnabled,
                onAskZhiyou = {
                    onNavigateToChat("请结合我今天的课程和未完成待办，梳理一下今天剩下的重点安排和明早几点起床最合适")
                },
                onToggleAlarm = { enabled ->
                    appGraph.prefsStore.setAdaptiveAlarmEnabled(enabled)
                    val tip = if (enabled) "已开启课表自适应闹钟" else "已关闭自动早起闹钟计算"
                    Toast.makeText(context, tip, Toast.LENGTH_SHORT).show()
                },
                onRecalculateAlarm = {
                    onNavigateToChat("请使用自适应动态闹钟工具，根据我明早首节课和洗漱通勤耗时计算并设置最佳闹钟")
                },
            )
        }

        item {
            TodaySegmentedBar(
                activeIndex = activeSegment,
                pendingCount = pendingTodos.size,
                todoEnabled = todoEnabled,
                onSelect = { activeSegment = it },
            )
        }

        when (activeSegment) {
            0 -> {
                item {
                    SectionBarRow(
                        title = "今日时间轴",
                        subtitle = if (todayCourses.isEmpty()) "全天无课" else "共 ${todayCourses.size} 节排课",
                    )
                }
                if (todayCourses.isEmpty()) {
                    item {
                        val emptyHint = when {
                            emptyRoomEnabled && assistantEnabled && radarEnabled -> "可找间安静自习室，或看近期通知公告"
                            emptyRoomEnabled && assistantEnabled -> "可找间安静自习室，或按需安排学习计划"
                            radarEnabled -> "可前往「雷达」查看近期通知公告"
                            else -> "今天没有安排课程，好好休息或自由复习"
                        }
                        EmptyTodayCard(
                            title = "今天全天没有正课",
                            hint = emptyHint,
                            actionLabel = if (emptyRoomEnabled && assistantEnabled) "找空自习室" else null,
                            onAction = { onNavigateToChat("请帮我查一下${profile.campus}当前空余的安静自习教室") },
                        )
                    }
                } else {
                    val nowTime = LocalTime.now()
                    items(todayCourses, key = { "${it.course.id}_${it.course.startSection}" }) { entry ->
                        TodayCourseCard(
                            entry = entry,
                            isFinished = entry.endTime.isBefore(nowTime),
                            isOngoing = !nowTime.isBefore(entry.startTime) && nowTime.isBefore(entry.endTime),
                            showEmptyRoomAction = emptyRoomEnabled && assistantEnabled,
                            onFindEmptyRoom = {
                                val near = ScheduleText.tidyPlace(entry.course.location) ?: profile.campus
                                onNavigateToChat("我刚在/要去「$near」上课，帮我查一间附近今天空余的自习教室")
                            },
                        )
                    }
                }

                if (todoEnabled) {
                    item {
                        Spacer(Modifier.height(4.dp))
                        TodoQuickHeader(
                            pendingCount = pendingTodos.size,
                            isParsingPhoto = isParsingPhoto,
                            showDidaButton = didaEnabled,
                            didaConnected = didaStatus.connected,
                            didaSyncing = didaStatus.isSyncing,
                            onOpenDida = { showDidaDialog = true },
                            onPickScreenshot = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onAddManual = ::openNewTodoDialog,
                        )
                    }

                    if (pendingTodos.isEmpty()) {
                        item {
                            EmptyTodayCard(
                                title = "手头待办已清零",
                                hint = "支持微信/QQ群通知长图一键识图转待办",
                                actionLabel = "截图识图添加",
                                onAction = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                        }
                    } else {
                        items(pendingTodos.take(6), key = { "tl_${it.id}" }) { item ->
                            TodoRowCard(
                                item = item,
                                showDelete = false,
                                onToggle = { checked ->
                                    scope.launch {
                                        appGraph.didaSyncRepo.toggleComplete(item, checked)
                                    }
                                },
                                onDelete = {},
                            )
                        }
                        if (pendingTodos.size > 6) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = scheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { activeSegment = 1 },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "查看全部 ${pendingTodos.size} 项未完成待办",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.primary,
                                        )
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = scheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TodoQuickHeader(
                            pendingCount = pendingTodos.size,
                            isParsingPhoto = isParsingPhoto,
                            showDidaButton = didaEnabled,
                            didaConnected = didaStatus.connected,
                            didaSyncing = didaStatus.isSyncing,
                            onOpenDida = { showDidaDialog = true },
                            onPickScreenshot = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onAddManual = ::openNewTodoDialog,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(TODO_CATEGORIES) { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat, fontSize = 12.5.sp) },
                                )
                            }
                        }
                    }
                }

                if (filteredTodos.isEmpty()) {
                    item {
                        EmptyTodayCard(
                            title = if (selectedCategory == "全部") "暂无待办事项" else "该分类下暂无待办",
                            hint = "点击「截图识图」或右上角「+ 新增」随时录入",
                            actionLabel = "立即新增待办",
                            onAction = ::openNewTodoDialog,
                        )
                    }
                } else {
                    items(filteredTodos, key = { "full_${it.id}" }) { item ->
                        TodoRowCard(
                            item = item,
                            showDelete = true,
                            onToggle = { checked ->
                                scope.launch {
                                    appGraph.didaSyncRepo.toggleComplete(item, checked)
                                }
                            },
                            onDelete = {
                                scope.launch {
                                    appGraph.didaSyncRepo.deleteTodo(item)
                                }
                            },
                        )
                    }
                }
            }

            else -> {
                item {
                    WeekSelectorCard(
                        previewWeek = schedulePreviewWeek,
                        currentWeek = realCurrentWeek,
                        selectedDay = scheduleSelectedDay,
                        todayDayOfWeek = today.dayOfWeek.value,
                        weekCoursesByDay = weekCoursesByDay,
                        onPrevWeek = { if (schedulePreviewWeek > 1) schedulePreviewWeek-- },
                        onNextWeek = { if (schedulePreviewWeek < 22) schedulePreviewWeek++ },
                        onResetWeek = {
                            schedulePreviewWeek = realCurrentWeek
                            scheduleSelectedDay = today.dayOfWeek.value
                        },
                        onSelectDay = { scheduleSelectedDay = it },
                    )
                }

                val dayCourses = weekCoursesByDay[scheduleSelectedDay].orEmpty()
                if (dayCourses.isEmpty()) {
                    item {
                        EmptyTodayCard(
                            title = "第${schedulePreviewWeek}周 ${ScheduleText.weekdayName(scheduleSelectedDay)} 暂无课程",
                            hint = "可以切换上方星期标签预览本周其他日期课程",
                            actionLabel = if (assistantEnabled) "让智友总结本周课表" else null,
                            onAction = {
                                onNavigateToChat("帮我总结一下第${schedulePreviewWeek}周的课程分布和比较忙的几天")
                            },
                        )
                    }
                } else {
                    items(dayCourses, key = { "wk_${it.course.id}_${it.course.startSection}_${it.course.dayOfWeek}" }) { entry ->
                        TodayCourseCard(
                            entry = entry,
                            isFinished = false,
                            isOngoing = false,
                            showEmptyRoomAction = emptyRoomEnabled && assistantEnabled,
                            onFindEmptyRoom = {
                                onNavigateToChat("查一下第${schedulePreviewWeek}周${ScheduleText.weekdayName(scheduleSelectedDay)}${entry.course.getSectionText()}可用的空教室")
                            },
                        )
                    }
                }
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

    if (showLoginDialog) {
        CasLoginDialog(
            appGraph = appGraph,
            onDismiss = { showLoginDialog = false },
            onLoginAndSyncSuccess = { summary ->
                showLoginDialog = false
                Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                scope.launch {
                    reloadTodayData()
                    reloadWeekGrid(schedulePreviewWeek)
                }
            },
        )
    }

    if (showTodoDialog) {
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
                scope.launch {
                    appGraph.didaSyncRepo.addTodo(
                        TodoItem(
                            title = draftTitle.trim(),
                            content = draftContent.trim(),
                            deadlineText = draftDeadline.trim(),
                            category = draftCategory,
                            source = draftSource,
                        ),
                    )
                    showTodoDialog = false
                }
            },
            onDismiss = { showTodoDialog = false },
        )
    }

    if (showDidaDialog) {
        DidaLoginDialog(
            appGraph = appGraph,
            onDismiss = { showDidaDialog = false },
        )
    }
}

@Composable
private fun TodayHeader(
    today: LocalDate,
    currentWeek: Int,
    campus: String,
    isUsingSample: Boolean,
    loggedIn: Boolean,
    isSyncing: Boolean,
    reserveEndDp: androidx.compose.ui.unit.Dp,
    onSyncOrLogin: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dateLabel = remember(today) { today.format(DateTimeFormatter.ofPattern("M月d日")) }
    val weekdayLabel = ScheduleText.weekdayName(today.dayOfWeek.value)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = reserveEndDp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "今日日程",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onBackground,
                letterSpacing = (-0.3).sp,
            )
            Text(
                text = "第 $currentWeek 周 · $dateLabel $weekdayLabel · $campus${if (isUsingSample) "（示例）" else ""}",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (loggedIn) scheme.secondaryContainer else scheme.surfaceVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(enabled = !isSyncing, onClick = onSyncOrLogin),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = if (loggedIn) Icons.Rounded.Sync else Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = if (loggedIn) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (loggedIn) "同步课表" else "登录认证",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (loggedIn) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TodayFocusHeroCard(
    todayCourses: List<CourseDisplayItem>,
    tomorrowFirst: CourseDisplayItem?,
    pendingCount: Int,
    uiPrefs: UiPrefs,
    profile: UserProfile,
    recordedAlarmNote: String,
    showTodoCount: Boolean = true,
    showAlarmSection: Boolean = true,
    showAskZhiyou: Boolean = true,
    onAskZhiyou: () -> Unit,
    onToggleAlarm: (Boolean) -> Unit,
    onRecalculateAlarm: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val nowTime = LocalTime.now()
    val ongoing = todayCourses.firstOrNull { !nowTime.isBefore(it.startTime) && nowTime.isBefore(it.endTime) }
    val nextToday = todayCourses.firstOrNull { it.startTime.isAfter(nowTime) }
    val focus = ongoing ?: nextToday

    val leadMinutes = (profile.morningPrepMinutes + profile.commuteMinutes).coerceAtLeast(0).toLong()
    val alarmSubtitle = if (!uiPrefs.adaptiveAlarmEnabled) {
        "已暂停自适应早起闹钟计算"
    } else if (recordedAlarmNote.isNotBlank()) {
        recordedAlarmNote
    } else if (tomorrowFirst != null) {
        val suggested = tomorrowFirst.startTime.minusMinutes(leadMinutes)
        "建议明早 ${suggested.format(fmt)} 起床 · 对应 ${tomorrowFirst.startTime.format(fmt)} ${tomorrowFirst.course.name}"
    } else {
        "明日首轮检测无正课 · 可安心多睡一会儿"
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = scheme.primaryContainer.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tagText = when {
                    ongoing != null -> "正在上课 · 第${ongoing.course.startSection}-${ongoing.course.endSection}节"
                    nextToday != null -> "下节课程 · 第${nextToday.course.startSection}-${nextToday.course.endSection}节"
                    todayCourses.isNotEmpty() -> "今日课程已结束"
                    else -> "今日自由日程"
                }
                Text(
                    text = tagText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
                if (showAskZhiyou) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = scheme.surface.copy(alpha = 0.92f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onAskZhiyou),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "问智友",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.primary,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            if (focus != null) {
                Text(
                    text = focus.course.name,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                val loc = ScheduleText.tidyPlace(focus.course.location) ?: "校内教学楼"
                val remainCount = todayCourses.count { it.startTime.isAfter(nowTime) }
                val todoPart = if (showTodoCount) " · $pendingCount 项待办" else ""
                Text(
                    text = "${focus.startTime.format(fmt)}–${focus.endTime.format(fmt)} · $loc · 今日余 $remainCount 节$todoPart",
                    fontSize = 12.sp,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                val nextSummary = tomorrowFirst?.let {
                    "明早 ${it.startTime.format(fmt)} ${it.course.name}"
                } ?: "明天暂无安排正课"
                Text(
                    text = if (showTodoCount) {
                        "手头 $pendingCount 项待办待处理"
                    } else {
                        tomorrowFirst?.let { "明早 ${it.startTime.format(fmt)} ${it.course.name}" } ?: "今日日程已全部完成"
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (showTodoCount) "今日课表已空 · $nextSummary" else "今日课表已空",
                    fontSize = 12.sp,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showAlarmSection) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.surface.copy(alpha = 0.85f),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Alarm,
                                contentDescription = null,
                                tint = if (uiPrefs.adaptiveAlarmEnabled) scheme.primary else scheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .then(if (showAskZhiyou) Modifier.clickable(onClick = onRecalculateAlarm) else Modifier),
                    ) {
                        Text(
                            text = "自适应闹钟",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onPrimaryContainer,
                        )
                        Text(
                            text = alarmSubtitle,
                            fontSize = 11.sp,
                            color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Switch(
                        checked = uiPrefs.adaptiveAlarmEnabled,
                        onCheckedChange = onToggleAlarm,
                        modifier = Modifier.scale(0.84f),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = scheme.surface,
                            checkedTrackColor = scheme.primary,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TodaySegmentedBar(
    activeIndex: Int,
    pendingCount: Int,
    todoEnabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val visibleSegments = remember(todoEnabled) { resolveVisibleHomeSegments(todoEnabled) }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            visibleSegments.forEach { idx ->
                val label = when (idx) {
                    0 -> "时间轴"
                    1 -> "待办 ($pendingCount)"
                    else -> "周课表"
                }
                val selected = activeIndex == idx
                val bgColor by animateColorAsState(
                    targetValue = if (selected) scheme.surface else Color.Transparent,
                    animationSpec = tween(180),
                    label = "segBg$idx",
                )
                val inkColor by animateColorAsState(
                    targetValue = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    animationSpec = tween(180),
                    label = "segInk$idx",
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = bgColor,
                    shadowElevation = if (selected) 2.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(idx) },
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = inkColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionBarRow(title: String, subtitle: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
        Text(
            text = subtitle,
            fontSize = 11.5.sp,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TodayCourseCard(
    entry: CourseDisplayItem,
    isFinished: Boolean,
    isOngoing: Boolean,
    showEmptyRoomAction: Boolean = true,
    onFindEmptyRoom: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val accent = when {
        isOngoing -> scheme.primary
        isFinished -> scheme.outline
        else -> scheme.secondary
    }
    val cardColor = if (isFinished) {
        scheme.surfaceVariant.copy(alpha = 0.45f)
    } else {
        scheme.surface
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.width(48.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = entry.startTime.format(fmt),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isFinished) scheme.onSurfaceVariant else scheme.onSurface,
                )
                Text(
                    text = entry.endTime.format(fmt),
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant,
                )
            }

            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(32.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent),
            )
            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.course.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isFinished) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val place = ScheduleText.tidyPlace(entry.course.location) ?: "校内教室"
                val teacherPart = entry.course.teacher.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "第${entry.course.startSection}-${entry.course.endSection}节 · $place$teacherPart",
                        fontSize = 11.5.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!isFinished && showEmptyRoomAction) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = scheme.secondaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onFindEmptyRoom),
                ) {
                    Text(
                        text = "空教室",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TodoQuickHeader(
    pendingCount: Int,
    isParsingPhoto: Boolean,
    showDidaButton: Boolean = true,
    didaConnected: Boolean = false,
    didaSyncing: Boolean = false,
    onOpenDida: () -> Unit = {},
    onPickScreenshot: () -> Unit,
    onAddManual: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "待办清单 ($pendingCount)",
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showDidaButton) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (didaConnected) scheme.secondaryContainer else scheme.surfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenDida),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (didaSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(11.dp), strokeWidth = 1.6.dp)
                            Spacer(Modifier.width(3.dp))
                        }
                        Text(
                            text = if (didaConnected) "滴答✓" else "滴答",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (didaConnected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = scheme.primaryContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(enabled = !isParsingPhoto, onClick = onPickScreenshot),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isParsingPhoto) {
                        CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.8.dp)
                    } else {
                        Icon(
                            Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isParsingPhoto) "识别中" else "截图导入",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onPrimaryContainer,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = scheme.surfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onAddManual),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = "新增待办",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = "新增",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekSelectorCard(
    previewWeek: Int,
    currentWeek: Int,
    selectedDay: Int,
    todayDayOfWeek: Int,
    weekCoursesByDay: Map<Int, List<CourseDisplayItem>>,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onResetWeek: () -> Unit,
    onSelectDay: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shortDays = listOf("一", "二", "三", "四", "五", "六", "日")

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = scheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevWeek, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一周")
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onResetWeek)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "第 $previewWeek 周",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    if (previewWeek == currentWeek) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = scheme.primaryContainer,
                        ) {
                            Text(
                                text = "本周",
                                fontSize = 10.5.sp,
                                color = scheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                IconButton(onClick = onNextWeek, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "下一周")
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (day in 1..7) {
                    val selected = selectedDay == day
                    val isToday = previewWeek == currentWeek && todayDayOfWeek == day
                    val count = weekCoursesByDay[day].orEmpty().size
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            selected -> scheme.primary
                            isToday -> scheme.primaryContainer.copy(alpha = 0.6f)
                            else -> scheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectDay(day) },
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "周${shortDays[day - 1]}",
                                fontSize = 11.5.sp,
                                fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    selected -> scheme.onPrimary
                                    isToday -> scheme.primary
                                    else -> scheme.onSurfaceVariant
                                },
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            count == 0 -> Color.Transparent
                                            selected -> scheme.onPrimary.copy(alpha = 0.85f)
                                            else -> scheme.primary.copy(alpha = 0.65f)
                                        },
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyTodayCard(
    title: String,
    hint: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.48f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.EventAvailable,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
                Text(hint, fontSize = 11.5.sp, color = scheme.onSurfaceVariant)
            }
            if (!actionLabel.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = scheme.primaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onAction),
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
