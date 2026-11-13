package com.zzu.zhizai.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.data.eas.CourseRepository
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.domain.EnergyStats
import com.zzu.zhizai.ui.theme.SuccessGreen
import com.zzu.zhizai.ui.theme.WarningOrange
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface TimelineEvent {
    val timeLabel: String
    data class CourseEvent(val course: Course, override val timeLabel: String) : TimelineEvent
    data class TodoEvent(val todo: TodoItem, override val timeLabel: String) : TimelineEvent
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(appGraph: AppGraph, onNavigateToChat: (String) -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val userProfile by appGraph.userProfile.collectAsState()
    val authStatus by appGraph.authRepo.statusFlow.collectAsState()
    val dormElectricity by appGraph.electricityRepo.electricityFlow.collectAsState()
    val allTodos by appGraph.todoDao.getAllTodosFlow().collectAsState(initial = emptyList())

    var todayCourses by remember { mutableStateOf<List<Course>>(emptyList()) }
    var currentWeek by remember { mutableIntStateOf(appGraph.courseRepo.currentTeachingWeek()) }
    var isSampleCourse by remember { mutableStateOf(true) }
    var isSyncing by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }
    var showRoomPicker by remember { mutableStateOf(false) }

    val today = remember { LocalDate.now() }
    val dateStr = remember { today.format(DateTimeFormatter.ofPattern("M月d日")) }
    val weekDayName = remember { ScheduleText.weekdayName(today.dayOfWeek.value) }

    suspend fun reloadLocal() {
        currentWeek = appGraph.courseRepo.currentTeachingWeek(today)
        isSampleCourse = appGraph.courseRepo.isUsingSampleData()
        todayCourses = appGraph.courseRepo.getCoursesForDate(today)
        appGraph.electricityRepo.getDormElectricity()
    }

    LaunchedEffect(Unit) {
        reloadLocal()
    }

    val timelineEvents = remember(todayCourses, allTodos) {
        val list = mutableListOf<TimelineEvent>()
        todayCourses.forEach { c ->
            val startHm = c.startTime ?: CourseRepository.defaultSectionTime(c.startSection).first.let {
                String.format(Locale.US, "%02d:%02d", it.hour, it.minute)
            }
            list.add(TimelineEvent.CourseEvent(c, startHm))
        }
        allTodos.filter { !it.isCompleted }.forEach { t ->
            val time = if (t.deadlineText.isNotBlank()) t.deadlineText else "全天"
            list.add(TimelineEvent.TodoEvent(t, time))
        }
        list.sortedBy { it.timeLabel }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("智在郑大", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            "$dateStr $weekDayName · 第${currentWeek}周 · ${userProfile.campus} ${userProfile.dormBuilding}${if (isSampleCourse) " (演示)" else ""}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = !isSyncing,
                        onClick = {
                            if (authStatus.loggedIn) {
                                coroutineScope.launch {
                                    isSyncing = true
                                    val summary = appGraph.syncCampusAll()
                                    reloadLocal()
                                    isSyncing = false
                                    Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                                }
                            } else {
                                showLoginDialog = true
                            }
                        },
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = if (authStatus.loggedIn) Icons.Default.Refresh else Icons.Default.AccountCircle,
                                contentDescription = "同步或登录",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(onClick = { onNavigateToChat("帮我总结今天的全天日程安排和电费状态") }) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "灵犀", tint = MaterialTheme.colorScheme.primary)
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 未登录引导横幅
            if (!authStatus.loggedIn) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showLoginDialog = true },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("点击登录郑大统一身份认证", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("自动同步个人真实课表、宿舍实时电费(度)与校园卡余额", fontSize = 11.sp)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }

            // 1. 智能晨间全景概览卡片 (Smart Briefing Card)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.WbSunny, contentDescription = null, tint = WarningOrange)
                                Spacer(Modifier.width(8.dp))
                                Text("今日晨报 · 灵犀速递", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            }
                            dormElectricity.cardBalanceYuan?.let { bal ->
                                AssistChip(
                                    onClick = {},
                                    label = { Text("校园卡 ¥${String.format(Locale.US, "%.2f", bal)}", fontSize = 11.sp) },
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "同学你好！今天共 ${todayCourses.size} 门课程，${allTodos.count { !it.isCompleted }} 项待办待完成。",
                            fontSize = 14.sp,
                        )

                        Spacer(Modifier.height(10.dp))
                        val ele = dormElectricity
                        val isLow = ele.isLowBalance(EnergyStats.LOW_KWH)
                        val eleSummary = if (ele.isSingleMeter) {
                            "余电 ${String.format(Locale.US, "%.1f", ele.lightingMeter.remainingKwh)} 度"
                        } else {
                            "照明 ${String.format(Locale.US, "%.1f", ele.lightingMeter.remainingKwh)}度 | 空调 ${String.format(Locale.US, "%.1f", ele.airConditioningMeter.remainingKwh)}度"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f))
                                .clickable {
                                    if (authStatus.loggedIn) showRoomPicker = true else showLoginDialog = true
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    Icons.Default.Bolt,
                                    contentDescription = null,
                                    tint = if (isLow) WarningOrange else SuccessGreen,
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(eleSummary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = "${ele.buildingName} ${ele.roomName}${if (ele.isSampleData) " (示例)" else ""}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (isLow) {
                                Text("低电量预警", color = WarningOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Text("换绑房间", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // 2. 自适应动态闹钟快捷配置卡片 (Adaptive Smart Alarm Quick Action)
            item {
                val alarmNote = appGraph.prefsStore.alarmSummaryText
                    ?: "依据明日首节课时间与通勤耗时(${userProfile.morningPrepMinutes + userProfile.commuteMinutes}分钟)自动调配"
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToChat("根据明天的真实课表帮我计算并设置早起闹钟") },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Alarm, contentDescription = null, tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("自适应动态闹钟", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(alarmNote, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // 3. 今日双流合一全景时间轴 (Unified Timeline Header)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("今日全景时间轴", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("课表 & 待办双流混排", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }

            // 4. 时间轴列表渲染
            if (timelineEvents.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("今日暂无课程或待办，全天自由！", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(timelineEvents) { event ->
                    when (event) {
                        is TimelineEvent.CourseEvent -> {
                            val c = event.course
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(12.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            event.timeLabel,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 16.sp,
                                        )
                                        Text(
                                            "第${c.startSection}-${c.endSection}节",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    VerticalDivider(
                                        modifier = Modifier.height(40.dp).width(2.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(c.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                        Spacer(Modifier.height(4.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.Place,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                c.location,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            if (c.teacher.isNotBlank()) {
                                                Spacer(Modifier.width(12.dp))
                                                Icon(
                                                    Icons.Default.Person,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    c.teacher,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        is TimelineEvent.TodoEvent -> {
                            val todo = event.todo
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (todo.isCompleted) {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                ),
                                shape = RoundedCornerShape(12.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = todo.isCompleted,
                                        onCheckedChange = { checked ->
                                            coroutineScope.launch {
                                                appGraph.todoDao.updateTodo(todo.copy(isCompleted = checked))
                                                appGraph.notifyWidgetsUpdated()
                                            }
                                        },
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            todo.title,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp,
                                            color = if (todo.isCompleted) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                        if (todo.deadlineText.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                "截止：${todo.deadlineText} · [${todo.category}]",
                                                fontSize = 12.sp,
                                                color = WarningOrange,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showLoginDialog) {
        CasLoginDialog(
            appGraph = appGraph,
            onDismiss = { showLoginDialog = false },
            onLoginAndSyncSuccess = { summary ->
                showLoginDialog = false
                coroutineScope.launch { reloadLocal() }
                Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
            },
        )
    }

    if (showRoomPicker) {
        RoomPickerDialog(
            appGraph = appGraph,
            onDismiss = { showRoomPicker = false },
            onSelected = { msg ->
                showRoomPicker = false
                coroutineScope.launch { reloadLocal() }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            },
        )
    }
}
