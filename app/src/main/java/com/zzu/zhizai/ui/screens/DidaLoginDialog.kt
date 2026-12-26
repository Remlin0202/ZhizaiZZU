package com.zzu.zhizai.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.dida.DidaClient
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DidaLoginDialog(
    appGraph: AppGraph,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val status by appGraph.didaSyncRepo.statusFlow.collectAsStateWithLifecycle()

    var host by remember { mutableStateOf(appGraph.prefsStore.didaHost) }
    var useOAuth by remember { mutableStateOf(false) }

    var apiToken by remember { mutableStateOf(appGraph.tokenStore.didaAccessToken) }
    var showToken by remember { mutableStateOf(false) }

    var clientId by remember { mutableStateOf(appGraph.prefsStore.didaClientId) }
    var clientSecret by remember { mutableStateOf(appGraph.tokenStore.didaClientSecret) }
    var redirectUri by remember { mutableStateOf(appGraph.prefsStore.didaRedirectUri) }
    var callbackCodeInput by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }

    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf(false) }

    LaunchedEffect(status.connected) {
        if (status.connected && status.projects.isEmpty()) {
            appGraph.didaSyncRepo.refreshProjects()
        }
    }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "未找到可用浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (status.connected) Icons.Rounded.CheckCircle else Icons.Rounded.Sync,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(if (status.connected) "滴答清单已连接" else "登录并同步滴答清单")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (status.connected) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.secondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val siteName = if (status.host == DidaClient.HOST_INTL) "TickTick 国际版" else "滴答清单国内版"
                            val syncTimeText = if (status.lastSyncAt > 0L) {
                                SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(status.lastSyncAt))
                            } else {
                                "尚未同步"
                            }
                            Text("$siteName · 最近同步 $syncTimeText", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = status.targetProjectName.ifBlank { "同步范围：全部未关闭清单（写入默认收集箱）" },
                                fontSize = 11.5.sp,
                                color = scheme.onSecondaryContainer.copy(alpha = 0.85f),
                            )
                        }
                    }

                    Text("目标同步清单", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = status.targetProjectId.isBlank(),
                            onClick = { appGraph.didaSyncRepo.selectTargetProject("", "") },
                            label = { Text("全部清单", fontSize = 11.5.sp) },
                        )
                        status.projects.forEach { proj ->
                            FilterChip(
                                selected = status.targetProjectId == proj.id,
                                onClick = { appGraph.didaSyncRepo.selectTargetProject(proj.id, proj.name) },
                                label = { Text(proj.name, fontSize = 11.5.sp) },
                            )
                        }
                    }

                    Button(
                        enabled = !status.isSyncing,
                        onClick = {
                            scope.launch {
                                feedback = null
                                val res = appGraph.didaSyncRepo.syncNow()
                                res.onSuccess { msg ->
                                    feedbackError = false
                                    feedback = msg
                                }.onFailure { err ->
                                    feedbackError = true
                                    feedback = err.localizedMessage ?: "同步失败"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (status.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = scheme.onPrimary,
                            )
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (status.isSyncing) "正在双向同步…" else "立即双向同步")
                    }

                    OutlinedButton(
                        onClick = {
                            appGraph.didaSyncRepo.disconnect()
                            apiToken = ""
                            feedbackError = false
                            feedback = "已断开同步，本地待办均已保留"
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("断开滴答清单账号")
                    }
                } else {
                    Text(
                        text = "纯端侧直连官方 Open API v1，口令使用 Keystore 硬件加密保存。",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = scheme.onSurfaceVariant,
                    )

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = host == DidaClient.HOST_CN,
                            onClick = { host = DidaClient.HOST_CN },
                            label = { Text("国内版 dida365.com", fontSize = 11.5.sp) },
                        )
                        FilterChip(
                            selected = host == DidaClient.HOST_INTL,
                            onClick = { host = DidaClient.HOST_INTL },
                            label = { Text("国际版 ticktick.com", fontSize = 11.5.sp) },
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !useOAuth,
                            onClick = { useOAuth = false },
                            label = { Text("API 口令直连（推荐）", fontSize = 11.5.sp) },
                        )
                        FilterChip(
                            selected = useOAuth,
                            onClick = { useOAuth = true },
                            label = { Text("OAuth2 授权登录", fontSize = 11.5.sp) },
                        )
                    }

                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))

                    if (!useOAuth) {
                        Text(
                            text = "打开网页版「设置 → 账户与安全 → API 口令」生成并粘贴到下方即可直接同步。",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = apiToken,
                            onValueChange = { apiToken = it },
                            label = { Text("个人 API 口令 / Access Token") },
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showToken = !showToken }) {
                                    Icon(
                                        if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "显示/隐藏口令",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            onClick = { openExternalUrl("https://$host/webapp/#settings/account") },
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("打开滴答清单网页版", fontSize = 12.sp)
                        }
                        Button(
                            enabled = !status.isSyncing && apiToken.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    feedback = null
                                    val res = appGraph.didaSyncRepo.connectWithToken(host, apiToken)
                                    res.onSuccess { msg ->
                                        feedbackError = false
                                        feedback = msg
                                    }.onFailure { err ->
                                        feedbackError = true
                                        feedback = err.localizedMessage ?: "连接失败"
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (status.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = scheme.onPrimary,
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(if (status.isSyncing) "验证并同步中…" else "验证并立即同步")
                        }
                    } else {
                        Text(
                            text = "在开发者中心创建应用，回调地址填 zhizaizzu://dida/callback，然后点「浏览器授权登录」（自动回跳完成）。",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { openExternalUrl(DidaClient.developerConsoleUrl(host)) }) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("打开开发者中心", fontSize = 12.sp)
                        }
                        OutlinedTextField(
                            value = clientId,
                            onValueChange = { clientId = it },
                            label = { Text("Client ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = clientSecret,
                            onValueChange = { clientSecret = it },
                            label = { Text("Client Secret") },
                            singleLine = true,
                            visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showSecret = !showSecret }) {
                                    Icon(
                                        if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "显示/隐藏 Secret",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = redirectUri,
                            onValueChange = { redirectUri = it },
                            label = { Text("Redirect URI") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            enabled = clientId.isNotBlank() && clientSecret.isNotBlank(),
                            onClick = {
                                appGraph.prefsStore.didaHost = host
                                appGraph.prefsStore.didaClientId = clientId.trim()
                                appGraph.prefsStore.didaRedirectUri = redirectUri.trim()
                                appGraph.tokenStore.didaClientSecret = clientSecret.trim()
                                openExternalUrl(DidaClient.buildAuthorizeUrl(host, clientId, redirectUri))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("浏览器授权登录")
                        }
                        OutlinedTextField(
                            value = callbackCodeInput,
                            onValueChange = { callbackCodeInput = it },
                            label = { Text("或粘贴回调链接 / 授权码 code") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = !status.isSyncing && callbackCodeInput.isNotBlank() &&
                                clientId.isNotBlank() && clientSecret.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    feedback = null
                                    val res = appGraph.didaSyncRepo.completeOAuthLogin(
                                        host = host,
                                        clientId = clientId,
                                        clientSecret = clientSecret,
                                        redirectUri = redirectUri,
                                        codeOrUrl = callbackCodeInput,
                                    )
                                    res.onSuccess { msg ->
                                        feedbackError = false
                                        feedback = msg
                                    }.onFailure { err ->
                                        feedbackError = true
                                        feedback = err.localizedMessage ?: "OAuth 登录失败"
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (status.isSyncing) "换取 Token 中…" else "完成 OAuth 登录并同步")
                        }
                    }
                }

                val displayMessage = feedback ?: status.lastMessage
                if (!displayMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (feedbackError) scheme.errorContainer else scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = displayMessage,
                            fontSize = 11.5.sp,
                            color = if (feedbackError) scheme.onErrorContainer else scheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
    )
}
