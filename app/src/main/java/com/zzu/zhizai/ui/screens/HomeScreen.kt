package com.zzu.zhizai.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.DormElectricity
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.ui.theme.SuccessGreen
import com.zzu.zhizai.ui.theme.WarningOrange
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

sealed interface TimelineEvent {
    val timeLabel: String
    data class CourseEvent(val course: Course, override val timeLabel: String) : TimelineEvent
    data class TodoEvent(val todo: TodoItem, override val timeLabel: String) : TimelineEvent
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(appGraph: AppGraph, onNavigateToChat: (String) -> Unit) {
    val coroutineScope = rememberCoroutineScope()
    val userProfile by appGraph.userProfile.collectAsState()

    var todayCourses by remember { mutableStateOf<List<Course>>(emptyList()) }
    var dormElectricity by remember { mutableStateOf<DormElectricity?>(null) }
    val allTodos by appGraph.todoDao.getAllTodosFlow().collectAsState(initial = emptyList())

    val today = remember { LocalDate.now() }
    val dateStr = remember { today.format(DateTimeFormatter.ofPattern("M月d日")) }
    val dayOfWeek = remember { today.dayOfWeek.value }
    val weekDayName = remember {
        when (dayOfWeek) {
            1 -> "周一"; 2 -> "周二"; 3 -> "周三"; 4 -> "周四"
            5 -> "周五"; 6 -> "周六"; 7 -> "周日"; else -> ""
        }
    }

    LaunchedEffect(Unit) {
        todayCourses = appGraph.courseRepo.getCoursesForDay(week = 5, dayOfWeek = dayOfWeek)
        dormElectricity = appGraph.electricityRepo.getDormElectricity()
    }

    // 课表与待办双流合一时间轴 (Unified Timeline)
    val timelineEvents = remember(todayCourses, allTodos) {
        val list = mutableListOf<TimelineEvent>()
        todayCourses.forEach { c ->
            val startHour = when (c.startSection) {
                1 -> "08:00"; 3 -> "10:10"; 5 -> "14:00"; 7 -> "16:10"; 9 -> "19:00"; else -> "08:00"
            }
            list.add(TimelineEvent.CourseEvent(c, startHour))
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
                            "$dateStr $weekDayName · 第5周 · ${userProfile.campus} ${userProfile.dormBuilding}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onNavigateToChat("查看全天日程安排") }) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "灵犀", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. 智能晨间全景概览卡片 (Smart Briefing Card)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.WbSunny, contentDescription = null, tint = WarningOrange)
                            Spacer(Modifier.width(8.dp))
                            Text("今日晨报 · 灵犀速递", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "同学早安！今天共 ${todayCourses.size} 节课程，${allTodos.count { !it.isCompleted }} 项待办待完成。",
                            fontSize = 14.sp
                        )

                        // 宿舍电费状态
                        dormElectricity?.let { ele ->
                            Spacer(Modifier.height(8.dp))
                            val isAcLow = ele.airConditioningMeter.balanceYuan < 10.0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Bolt, contentDescription = null, tint = if (isAcLow) WarningOrange else SuccessGreen)
                                    Spacer(Modifier.width(6.dp))
                                    Text("照明 ${ele.lightingMeter.balanceYuan}元 | 空调 ${ele.airConditioningMeter.balanceYuan}元", fontSize = 13.sp)
                                }
                                if (isAcLow) {
                                    Text("电费预警", color = WarningOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // 2. 自适应动态闹钟快捷配置卡片 (Adaptive Smart Alarm Quick Action)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToChat("根据明天的课表帮我设置早起闹钟") },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Alarm, contentDescription = null, tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("自适应动态闹钟", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("依据明日首节课地点与通勤耗时自动调配", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    verticalAlignment = Alignment.CenterVertically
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
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(event.timeLabel, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
                                        Text(c.formatSectionTime(), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Divider(modifier = Modifier.height(40.dp).width(2.dp), color = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(c.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                        Spacer(Modifier.height(4.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.width(4.dp))
                                            Text(c.location, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.width(12.dp))
                                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.width(4.dp))
                                            Text(c.teacher, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    containerColor = if (todo.isCompleted) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface
                                ),
                                shape = RoundedCornerShape(12.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = todo.isCompleted,
                                        onCheckedChange = {
                                            coroutineScope.launch {
                                                appGraph.todoDao.markCompleted(todo.id)
                                            }
                                        }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            todo.title,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp,
                                            color = if (todo.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (todo.deadlineText.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text("截止：${todo.deadlineText} · [${todo.category}]", fontSize = 12.sp, color = WarningOrange)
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
}
