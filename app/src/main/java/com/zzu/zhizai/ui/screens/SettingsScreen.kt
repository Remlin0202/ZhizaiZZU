package com.zzu.zhizai.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.core.agent.AgentMessage
import com.zzu.zhizai.ui.theme.SuccessGreen
import com.zzu.zhizai.ui.theme.WarningOrange
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(appGraph: AppGraph) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val userProfile by appGraph.userProfile.collectAsState()
    val authStatus by appGraph.authRepo.statusFlow.collectAsState()

    var apiKey by remember { mutableStateOf(appGraph.llmClient.currentApiKey()) }
    var baseUrl by remember { mutableStateOf(appGraph.llmClient.currentBaseUrl()) }
    var modelName by remember { mutableStateOf(appGraph.llmClient.currentModel()) }
    var showApiKey by remember { mutableStateOf(false) }
    var isTestingConnection by remember { mutableStateOf(false) }

    var morningPrep by remember(userProfile.morningPrepMinutes) {
        mutableStateOf(userProfile.morningPrepMinutes.toString())
    }
    var commuteTime by remember(userProfile.commuteMinutes) {
        mutableStateOf(userProfile.commuteMinutes.toString())
    }
    var campusInput by remember(userProfile.campus) { mutableStateOf(userProfile.campus) }
    var majorInput by remember(userProfile.major) { mutableStateOf(userProfile.major) }
    var gradeInput by remember(userProfile.grade) { mutableStateOf(userProfile.grade) }
    var tagsInput by remember(userProfile.interestTags) {
        mutableStateOf(userProfile.interestTags.joinToString(", "))
    }

    var showLoginDialog by remember { mutableStateOf(false) }
    var showRoomPicker by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var boundRoomSummary by remember {
        mutableStateOf(
            buildRoomSummary(appGraph),
        )
    }

    val timeFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("系统与校园账号设置", fontWeight = FontWeight.Bold, fontSize = 20.sp) },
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
            // 1. 郑州大学统一身份认证与校园数据同步卡片
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.School, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("郑州大学统一认证与实时同步", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }

                        if (authStatus.loggedIn) {
                            Text(
                                text = "✅ 已认证学号：${authStatus.account ?: userProfile.studentId}",
                                fontSize = 13.sp,
                                color = SuccessGreen,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val schSync = appGraph.prefsStore.lastScheduleSyncAt
                            val eleSync = appGraph.prefsStore.lastElectricitySyncAt
                            Text(
                                text = "最近同步：课表 ${if (schSync > 0) timeFmt.format(Date(schSync)) else "未同步"} · 电费 ${if (eleSync > 0) timeFmt.format(Date(eleSync)) else "未同步"}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                text = "尚未登录校园统一身份认证（当前使用离线演示数据）。登录后可拉取真实教务课表、空教室、宿舍电费及校园卡余额。",
                                fontSize = 12.sp,
                                color = WarningOrange,
                            )
                        }

                        Text(
                            text = "绑定宿舍电表：$boundRoomSummary",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (authStatus.loggedIn) {
                                Button(
                                    enabled = !isSyncing,
                                    onClick = {
                                        coroutineScope.launch {
                                            isSyncing = true
                                            val summary = appGraph.syncCampusAll()
                                            boundRoomSummary = buildRoomSummary(appGraph)
                                            isSyncing = false
                                            Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (isSyncing) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("同步中...")
                                    } else {
                                        Text("立即同步全量数据")
                                    }
                                }
                                OutlinedButton(
                                    enabled = !isSyncing,
                                    onClick = {
                                        coroutineScope.launch {
                                            appGraph.logoutCampus()
                                            Toast.makeText(context, "已清除校园令牌缓存", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                ) {
                                    Text("退出登录")
                                }
                            } else {
                                Button(
                                    onClick = { showLoginDialog = true },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("登录郑大统一认证")
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { showRoomPicker = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.MeetingRoom, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("绑定 / 更换宿舍房间电表")
                        }
                    }
                }
            }

            // 2. 大模型 API 引擎配置卡片
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VpnKey, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("大模型 API 引擎配置", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }

                        Text(
                            "支持用户端直连大模型 API（默认适配 DeepSeek），API Key 通过 EncryptedSharedPreferences 加密保存于本机。",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = {
                                apiKey = it
                                appGraph.updateLlmConfig(baseUrl, apiKey, modelName)
                            },
                            label = { Text("API Key (如 sk-...)") },
                            modifier = Modifier.fillMaxWidth(),
                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = null,
                                    )
                                }
                            },
                            singleLine = true,
                        )

                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = {
                                baseUrl = it
                                appGraph.updateLlmConfig(baseUrl, apiKey, modelName)
                            },
                            label = { Text("Base URL") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        OutlinedTextField(
                            value = modelName,
                            onValueChange = {
                                modelName = it
                                appGraph.updateLlmConfig(baseUrl, apiKey, modelName)
                            },
                            label = { Text("模型型号 (Model)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        Button(
                            onClick = {
                                if (apiKey.isBlank()) {
                                    Toast.makeText(context, "请先填入有效的 API Key", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                isTestingConnection = true
                                coroutineScope.launch {
                                    appGraph.updateLlmConfig(baseUrl, apiKey, modelName)
                                    val testResult = appGraph.llmClient.chatCompletion(
                                        listOf(AgentMessage(role = "user", content = "你好，请回复'连接成功'四个字。")),
                                    )
                                    isTestingConnection = false
                                    if (testResult.isSuccess) {
                                        Toast.makeText(
                                            context,
                                            "✅ 连通成功！模型回复：${testResult.getOrThrow().content}",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "❌ 连通失败：${testResult.exceptionOrNull()?.message}",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isTestingConnection,
                        ) {
                            if (isTestingConnection) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("正在测试连接...")
                            } else {
                                Text("保存并测试 API 连通性")
                            }
                        }
                    }
                }
            }

            // 3. 自适应闹钟与个人画像参数
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("自适应闹钟与个人画像", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = morningPrep,
                                onValueChange = {
                                    morningPrep = it
                                    val v = it.toIntOrNull() ?: 20
                                    appGraph.updateProfile(userProfile.copy(morningPrepMinutes = v))
                                },
                                label = { Text("洗漱耗时(分)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                            )
                            OutlinedTextField(
                                value = commuteTime,
                                onValueChange = {
                                    commuteTime = it
                                    val v = it.toIntOrNull() ?: 15
                                    appGraph.updateProfile(userProfile.copy(commuteMinutes = v))
                                },
                                label = { Text("通勤耗时(分)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = campusInput,
                                onValueChange = {
                                    campusInput = it
                                    appGraph.updateProfile(userProfile.copy(campus = it.trim()))
                                },
                                label = { Text("所在校区") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                            )
                            OutlinedTextField(
                                value = gradeInput,
                                onValueChange = {
                                    gradeInput = it
                                    appGraph.updateProfile(userProfile.copy(grade = it.trim()))
                                },
                                label = { Text("年级") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                            )
                        }

                        OutlinedTextField(
                            value = majorInput,
                            onValueChange = {
                                majorInput = it
                                appGraph.updateProfile(userProfile.copy(major = it.trim()))
                            },
                            label = { Text("专业名称") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        OutlinedTextField(
                            value = tagsInput,
                            onValueChange = {
                                tagsInput = it
                                val tags = it.split(",", "，", " ")
                                    .map { t -> t.trim() }
                                    .filter { t -> t.isNotEmpty() }
                                appGraph.updateProfile(userProfile.copy(interestTags = tags))
                            },
                            label = { Text("关注标签（逗号分隔，用于官网资讯画像匹配）") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                }
            }

            // 4. 关于智在郑大与隐私承诺
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("关于《智在郑大》", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "郑州大学首届AI智能体创新应用大赛参赛项目\n纯原生 Android (Kotlin + Jetpack Compose + Material 3)",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "100% 端侧加密存储 · 绝不保存明文密码 · 零中转服务器",
                                fontSize = 11.sp,
                                color = SuccessGreen,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (showLoginDialog) {
        CasLoginDialog(
            appGraph = appGraph,
            onDismiss = { showLoginDialog = false },
            onLoginAndSyncSuccess = { summary ->
                showLoginDialog = false
                boundRoomSummary = buildRoomSummary(appGraph)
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
                boundRoomSummary = buildRoomSummary(appGraph)
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            },
        )
    }
}

private fun buildRoomSummary(appGraph: AppGraph): String {
    val light = appGraph.prefsStore.lightRoomLabel ?: appGraph.prefsStore.lightRoomId
    val ac = appGraph.prefsStore.acRoomLabel ?: appGraph.prefsStore.acRoomId
    return when {
        light != null && ac != null -> "照明 $light · 空调 $ac"
        light != null -> "照明 $light"
        ac != null -> "空调 $ac"
        else -> "未绑定（将展示示例电费）"
    }
}
