package com.zzu.zhizai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.zzu.zhizai.core.agent.AgentEvent
import com.zzu.zhizai.core.agent.AgentMessage
import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.DormElectricity
import com.zzu.zhizai.data.model.EmptyClassroomResult
import com.zzu.zhizai.data.model.TodoItem
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    appGraph: AppGraph,
    initialPrompt: String? = null,
    onBack: (() -> Unit)? = null
) {
    val coroutineScope = rememberCoroutineScope()
    val agentEngine = remember { appGraph.agentEngine }
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    var currentStatus by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf<AgentMessage>() }
    var latestUiPayload by remember { mutableStateOf<Any?>(null) }

    LaunchedEffect(Unit) {
        messages.clear()
        messages.addAll(agentEngine.getHistory())
        if (messages.isEmpty()) {
            messages.add(
                AgentMessage(
                    role = "assistant",
                    content = "同学你好！我是你的专属校园智能管家“灵犀”。\n我可以为你一键查询课表、自适应设定闹钟、整理通知待办、查询宿舍电费或智能筛选校园竞赛。你想了解什么？"
                )
            )
        }

        agentEngine.events.collect { event ->
            when (event) {
                is AgentEvent.StatusUpdate -> currentStatus = event.statusText
                is AgentEvent.ToolExecuting -> currentStatus = "正在调度插件：${event.toolName}..."
                is AgentEvent.ToolCompleted -> currentStatus = "插件执行完成"
                is AgentEvent.ResponseFinished -> {
                    isThinking = false
                    currentStatus = ""
                    latestUiPayload = event.lastUiPayload
                    messages.clear()
                    messages.addAll(agentEngine.getHistory())
                }
                is AgentEvent.ErrorOccurred -> {
                    isThinking = false
                    currentStatus = "错误: ${event.errorMessage}"
                    messages.clear()
                    messages.addAll(agentEngine.getHistory())
                }
            }
        }
    }

    LaunchedEffect(initialPrompt) {
        if (!initialPrompt.isNullOrBlank()) {
            inputText = initialPrompt
        }
    }

    val quickChips = listOf(
        "明天有哪些课？帮我定闹钟",
        "主校区今天有哪些空教室？",
        "宿舍电费还剩多少？",
        "有什么适合我的比赛？",
        "添加待办：周五提交作业",
    )

    fun send(text: String) {
        if (text.isBlank() || isThinking) return
        val query = text.trim()
        inputText = ""
        isThinking = true
        currentStatus = "灵犀正在思考..."
        coroutineScope.launch {
            agentEngine.sendMessage(query)
            listState.animateScrollToItem(messages.size)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("灵犀智能管家", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        agentEngine.clearHistory()
                        messages.clear()
                        messages.add(AgentMessage(role = "assistant", content = "对话已重置。有什么我可以帮你的？"))
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "清空对话")
                    }
                }
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                // 快捷提示词 Chip
                LazyRow(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(quickChips) { chipText ->
                        SuggestionChip(
                            onClick = { send(chipText) },
                            label = { Text(chipText, fontSize = 12.sp) }
                        )
                    }
                }

                // 输入框
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("输入任何校园问题或指令...", fontSize = 14.sp) },
                        shape = RoundedCornerShape(24.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        singleLine = true
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = { send(inputText) },
                        enabled = inputText.isNotBlank() && !isThinking
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "发送")
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(Modifier.height(8.dp)) }

            items(messages.filter { it.role != "system" && it.role != "tool" }) { msg ->
                val isUser = msg.role == "user"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                        ),
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isUser) 16.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 16.dp
                        ),
                        modifier = Modifier.widthIn(max = 320.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                msg.content,
                                color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                        }
                    }
                }
            }

            // 动态展示正在调度的状态
            if (isThinking) {
                item {
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(currentStatus, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // Generative UI 载荷渲染 (课表、电费、空教室、动态闹钟卡片)
            latestUiPayload?.let { payload ->
                item {
                    when (payload) {
                        is List<*> -> {
                            val courses = payload.filterIsInstance<Course>()
                            val newsItems = payload.filterIsInstance<CampusNews>()
                            if (courses.isNotEmpty()) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("📅 智能排课卡片", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Spacer(Modifier.height(6.dp))
                                        courses.forEach { c ->
                                            Text("• ${c.getSectionText()} | ${c.name} (${c.location})", fontSize = 13.sp)
                                        }
                                    }
                                }
                            } else if (newsItems.isNotEmpty()) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("📡 校园官网雷达匹配通知", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Spacer(Modifier.height(6.dp))
                                        newsItems.take(5).forEach { n ->
                                            Text("• [${n.tag} · ${n.matchScore}%] ${n.title} (${n.publishDate})", fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }

                        is DormElectricity -> {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        "⚡ 宿舍实时电表 (${payload.buildingName} ${payload.roomName})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    val lightDays = if (payload.lightingMeter.estimatedDays >= 0) {
                                        "可用约 ${payload.lightingMeter.estimatedDays} 天"
                                    } else "采样积累中"
                                    Text(
                                        "${payload.lightingMeter.meterType}：${String.format(Locale.US, "%.2f", payload.lightingMeter.remainingKwh)} 度 ($lightDays)",
                                        fontSize = 13.sp,
                                    )
                                    if (!payload.isSingleMeter) {
                                        val acDays = if (payload.airConditioningMeter.estimatedDays >= 0) {
                                            "可用约 ${payload.airConditioningMeter.estimatedDays} 天"
                                        } else "采样积累中"
                                        Text(
                                            "空调：${String.format(Locale.US, "%.2f", payload.airConditioningMeter.remainingKwh)} 度 ($acDays)",
                                            fontSize = 13.sp,
                                        )
                                    }
                                    payload.cardBalanceYuan?.let { bal ->
                                        Text("校园卡余额：¥${String.format(Locale.US, "%.2f", bal)}", fontSize = 13.sp)
                                    }
                                }
                            }
                        }

                        is EmptyClassroomResult -> {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        "🏫 空教室推荐 (${payload.campusName} · ${payload.date})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    if (payload.rooms.isEmpty()) {
                                        Text("所选楼栋当前时段暂无空闲教室", fontSize = 13.sp)
                                    } else {
                                        payload.rooms.take(8).forEach { r ->
                                            Text("• ${r.name} (${r.buildingName} · ${r.seats}座)", fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }

                        is Map<*, *> -> {
                            val alarmTime = payload["alarmTimeStr"]?.toString()
                            val courseName = payload["courseName"]?.toString()
                            if (alarmTime != null && courseName != null) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("⏰ 自适应早起闹钟：$alarmTime", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Spacer(Modifier.height(4.dp))
                                        Text("首节课：$courseName (${payload["location"] ?: ""})", fontSize = 13.sp)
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
