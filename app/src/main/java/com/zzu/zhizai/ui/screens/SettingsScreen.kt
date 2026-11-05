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
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(appGraph: AppGraph) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val userProfile by appGraph.userProfile.collectAsState()

    var apiKey by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("https://api.deepseek.com/v1") }
    var modelName by remember { mutableStateOf("deepseek-chat") }
    var showApiKey by remember { mutableStateOf(false) }
    var isTestingConnection by remember { mutableStateOf(false) }

    var morningPrep by remember { mutableStateOf(userProfile.morningPrepMinutes.toString()) }
    var commuteTime by remember { mutableStateOf(userProfile.commuteMinutes.toString()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("系统与模型设置", fontWeight = FontWeight.Bold, fontSize = 20.sp) }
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
            // 1. 大模型 API 引擎配置卡片
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VpnKey, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("大模型 API 引擎配置", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }

                        Text(
                            "本项目支持用户端直连大模型 API（默认适配 DeepSeek-V4.1-Flash）。除调用大模型外，软件全程端侧离线闭环，零服务器中转。",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = {
                                apiKey = it
                                appGraph.llmClient.updateConfig(baseUrl, apiKey, modelName)
                            },
                            label = { Text("API Key (如 sk-...)") },
                            modifier = Modifier.fillMaxWidth(),
                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = {
                                baseUrl = it
                                appGraph.llmClient.updateConfig(baseUrl, apiKey, modelName)
                            },
                            label = { Text("Base URL") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = modelName,
                            onValueChange = {
                                modelName = it
                                appGraph.llmClient.updateConfig(baseUrl, apiKey, modelName)
                            },
                            label = { Text("模型型号 (Model)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        Button(
                            onClick = {
                                if (apiKey.isBlank()) {
                                    Toast.makeText(context, "请先填入有效的 API Key", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                isTestingConnection = true
                                coroutineScope.launch {
                                    appGraph.llmClient.updateConfig(baseUrl, apiKey, modelName)
                                    val testResult = appGraph.llmClient.chatCompletion(
                                        listOf(AgentMessage(role = "user", content = "你好，请回复'连接成功'四个字。"))
                                    )
                                    isTestingConnection = false
                                    if (testResult.isSuccess) {
                                        Toast.makeText(context, "✅ 连通成功！模型回复：${testResult.getOrThrow().content}", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(context, "❌ 连通失败：${testResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isTestingConnection
                        ) {
                            if (isTestingConnection) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text("正在测试连接...")
                            } else {
                                Text("测试 API 连通性")
                            }
                        }
                    }
                }
            }

            // 2. 自适应闹钟通勤参数
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("课表自适应动态闹钟参数", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }

                        Text("根据你的作息习惯，精确推算次日首节课的最佳早起闹钟时间：", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = morningPrep,
                                onValueChange = {
                                    morningPrep = it
                                    val v = it.toIntOrNull() ?: 20
                                    appGraph.updateProfile(userProfile.copy(morningPrepMinutes = v))
                                },
                                label = { Text("洗漱耗时 (分钟)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = commuteTime,
                                onValueChange = {
                                    commuteTime = it
                                    val v = it.toIntOrNull() ?: 15
                                    appGraph.updateProfile(userProfile.copy(commuteMinutes = v))
                                },
                                label = { Text("通勤耗时 (分钟)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                        }
                    }
                }
            }

            // 3. 关于智在郑大与隐私承诺
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("关于《智在郑大》", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("郑州大学首届AI智能体创新应用大赛参赛项目\n版本：1.0.0 (纯原生 Android + Jetpack Compose)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("100% 端侧隐私保护 · 凭据不出手机 · 零中转服务器", fontSize = 11.sp, color = SuccessGreen, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}
