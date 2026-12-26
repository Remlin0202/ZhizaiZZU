package com.zzu.zhizai.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.core.agent.AgentMessage
import com.zzu.zhizai.core.plugin.CustomPluginSpec
import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.DormElectricity
import com.zzu.zhizai.data.model.EmptyClassroomResult
import com.zzu.zhizai.ui.assistant.ZhiyouMiniAvatar
import com.zzu.zhizai.ui.components.MarkdownText
import java.util.Locale

/**
 * 复用对话流内容与输入栏，既用于 3/4 悬浮「智友」形态窗，也兼容独立 ChatScreen。
 */
@Composable
fun ChatConversationPane(
    appGraph: AppGraph,
    initialPrompt: String? = null,
    promptNonce: Long = 0L,
    autoSendInitial: Boolean = false,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val agentEngine = remember { appGraph.agentEngine }
    val listState = rememberLazyListState()
    var inputText by remember { mutableStateOf("") }

    val history by agentEngine.historyFlow.collectAsStateWithLifecycle()
    val isThinking by agentEngine.isThinking.collectAsStateWithLifecycle()
    val currentStatus by agentEngine.statusText.collectAsStateWithLifecycle()
    val latestUiPayload by agentEngine.latestUiPayload.collectAsStateWithLifecycle()
    val creativeMode by agentEngine.creativeMode.collectAsStateWithLifecycle()
    val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()
    val apiConfigured by appGraph.llmClient.isConfiguredFlow.collectAsStateWithLifecycle()

    val displayMessages = remember(history) {
        if (history.isEmpty()) {
            listOf(
                AgentMessage(
                    role = "assistant",
                    content = "在呢！查课表、算早起闹钟、找空教室、查电费或识别截图待办，直接跟我说。点下方空白即可收回到小球。"
                )
            )
        } else {
            history.filter { it.role != "system" && it.role != "tool" && it.content.isNotBlank() }
        }
    }

    LaunchedEffect(initialPrompt, promptNonce) {
        if (!initialPrompt.isNullOrBlank()) {
            if (autoSendInitial && !isThinking) {
                agentEngine.launchMessage(initialPrompt.trim())
            } else {
                inputText = initialPrompt
            }
        }
    }

    LaunchedEffect(displayMessages.size, isThinking, latestUiPayload) {
        val target = displayMessages.size + (if (latestUiPayload != null) 1 else 0)
        if (target > 0) {
            listState.animateScrollToItem(target)
        }
    }

    val quickChips = remember(uiPrefs.disabledPluginIds, creativeMode) {
        if (creativeMode) {
            listOf(
                "创造一个郑大绩点计算插件",
                "创造一个四六级倒计时插件",
                "创造一个每日学习打卡插件",
                "创造一个考试周复习计划工作流",
            )
        } else {
            val list = mutableListOf<String>()
            if ("set_adaptive_alarm" !in uiPrefs.disabledPluginIds) list += "明早闹钟设几点？"
            if ("query_empty_classrooms" !in uiPrefs.disabledPluginIds) list += "主校区空教室"
            if ("query_dorm_electricity" !in uiPrefs.disabledPluginIds) list += "宿舍电量与校园卡"
            if ("query_schedule" !in uiPrefs.disabledPluginIds) list += "明天课表"
            if ("campus_radar" !in uiPrefs.disabledPluginIds) list += "高匹配竞赛通知"
            if ("manage_todo" !in uiPrefs.disabledPluginIds) list += "整理未完成待办"
            if (list.isEmpty()) listOf("你有哪些能力？") else list
        }
    }

    fun send(text: String) {
        if (text.isBlank() || isThinking) return
        val query = text.trim()
        inputText = ""
        agentEngine.launchMessage(query)
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Spacer(Modifier.height(6.dp)) }

            if (!apiConfigured) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.VpnKey,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(9.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("尚未配置大模型 API Key", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                Text("填入 OpenAI / DeepSeek Key 即可实时对话", fontSize = 11.sp)
                            }
                            if (onOpenSettings != null) {
                                TextButton(onClick = onOpenSettings) {
                                    Text("去配置", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            items(displayMessages) { msg ->
                val isUser = msg.role == "user"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        ),
                        shape = RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 18.dp,
                            bottomStart = if (isUser) 18.dp else 6.dp,
                            bottomEnd = if (isUser) 6.dp else 18.dp,
                        ),
                        modifier = Modifier.widthIn(max = if (isUser) 300.dp else 316.dp),
                    ) {
                        if (isUser) {
                            Text(
                                text = msg.content,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                            )
                        } else {
                            MarkdownText(
                                markdown = msg.content,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }

            if (isThinking) {
                item {
                    Row(
                        modifier = Modifier.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            currentStatus.ifBlank { "智友思考中…" },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            latestUiPayload?.let { payload ->
                item {
                    GenerativeUiCard(payload = payload)
                }
            }

            item { Spacer(Modifier.height(6.dp)) }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(top = 4.dp, bottom = 12.dp),
        ) {
            LazyRow(
                modifier = Modifier.padding(vertical = 4.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item {
                    SuggestionChip(
                        onClick = { agentEngine.setCreativeMode(!creativeMode) },
                        icon = {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = if (creativeMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        },
                        label = {
                            Text(
                                text = if (creativeMode) "创造模式 ON" else "创造模式",
                                fontSize = 11.5.sp,
                                fontWeight = if (creativeMode) FontWeight.Bold else FontWeight.Medium,
                                color = if (creativeMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        border = null,
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = if (creativeMode) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                            },
                        ),
                        modifier = Modifier.height(30.dp),
                    )
                }
                items(quickChips) { chipText ->
                    SuggestionChip(
                        onClick = { send(chipText) },
                        label = { Text(chipText, fontSize = 11.5.sp) },
                        border = null,
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        ),
                        modifier = Modifier.height(30.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = "向智友提问…",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.5.sp,
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.5.sp,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { send(inputText) }),
                            singleLine = true,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = { send(inputText) },
                    enabled = inputText.isNotBlank() && !isThinking,
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "发送",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GenerativeUiCard(payload: Any) {
    when (payload) {
        is List<*> -> {
            val courses = payload.filterIsInstance<Course>()
            val newsItems = payload.filterIsInstance<CampusNews>()
            if (courses.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("智能排课结果", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Spacer(Modifier.height(5.dp))
                        courses.forEach { c ->
                            Text("• ${c.getSectionText()} | ${c.name} (${c.location})", fontSize = 12.5.sp)
                        }
                    }
                }
            } else if (newsItems.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("官网雷达匹配摘要", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Spacer(Modifier.height(5.dp))
                        newsItems.take(5).forEach { n ->
                            Text("• [${n.tag} · ${n.matchScore}%] ${n.title} (${n.publishDate})", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        is DormElectricity -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        "宿舍电表 · ${payload.buildingName} ${payload.roomName}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                    )
                    Spacer(Modifier.height(5.dp))
                    val lightDays = if (payload.lightingMeter.estimatedDays >= 0) "可用约 ${payload.lightingMeter.estimatedDays} 天" else "采样中"
                    Text("${payload.lightingMeter.meterType}：${String.format(Locale.US, "%.2f", payload.lightingMeter.remainingKwh)} 度 ($lightDays)", fontSize = 12.5.sp)
                    if (!payload.isSingleMeter) {
                        val acDays = if (payload.airConditioningMeter.estimatedDays >= 0) "可用约 ${payload.airConditioningMeter.estimatedDays} 天" else "采样中"
                        Text("空调：${String.format(Locale.US, "%.2f", payload.airConditioningMeter.remainingKwh)} 度 ($acDays)", fontSize = 12.5.sp)
                    }
                    payload.cardBalanceYuan?.let { bal ->
                        Text("校园卡余额：¥${String.format(Locale.US, "%.2f", bal)}", fontSize = 12.5.sp)
                    }
                }
            }
        }

        is EmptyClassroomResult -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        "空教室推荐 (${payload.campusName} · ${payload.date})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                    )
                    Spacer(Modifier.height(5.dp))
                    if (payload.rooms.isEmpty()) {
                        Text("所选楼栋当前时段暂无空闲教室", fontSize = 12.5.sp)
                    } else {
                        payload.rooms.take(8).forEach { r ->
                            Text("• ${r.name} (${r.buildingName} · ${r.seats}座)", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        is CustomPluginSpec -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "已创造并热加载插件：${payload.name}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text(
                        text = "${payload.id} · ${payload.kind.label}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                    Text(
                        text = payload.description,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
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
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("自适应早起闹钟：$alarmTime", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("首节课：$courseName (${payload["location"] ?: ""})", fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    appGraph: AppGraph,
    initialPrompt: String? = null,
    promptNonce: Long = 0L,
    onBack: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
) {
    val agentEngine = remember { appGraph.agentEngine }
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val navBottomPx = WindowInsets.navigationBars.getBottom(density)

    val bottomPaddingModifier = if (onBack != null) {
        Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    } else {
        val extraBottom = with(density) { (imeBottomPx - navBottomPx - 80.dp.roundToPx()).coerceAtLeast(0).toDp() }
        Modifier.padding(bottom = extraBottom)
    }

    Scaffold(
        contentWindowInsets = if (onBack != null) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = if (onBack != null) TopAppBarDefaults.windowInsets else WindowInsets(0, 0, 0, 0),
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ZhiyouMiniAvatar(size = 26.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("智友", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                },
                actions = {
                    IconButton(onClick = { agentEngine.clearHistory() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "清空对话")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(bottomPaddingModifier),
        ) {
            ChatConversationPane(
                appGraph = appGraph,
                initialPrompt = initialPrompt,
                promptNonce = promptNonce,
                onOpenSettings = onOpenSettings,
            )
        }
    }
}
