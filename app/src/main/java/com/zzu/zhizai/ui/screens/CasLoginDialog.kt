package com.zzu.zhizai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.auth.AuthRepository
import com.zzu.zhizai.data.auth.CasClient
import kotlinx.coroutines.launch

/**
 * 郑州大学统一身份认证（CAS）登录与短信 MFA 验证弹窗
 */
@Composable
fun CasLoginDialog(
    appGraph: AppGraph,
    onDismiss: () -> Unit,
    onLoginAndSyncSuccess: (summary: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var account by remember {
        mutableStateOf(appGraph.tokenStore.loggedInAccount ?: appGraph.userProfile.value.studentId)
    }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    var mfaChallenge by remember { mutableStateOf<CasClient.MfaChallenge?>(null) }
    var smsCode by remember { mutableStateOf("") }

    var isLoading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        icon = {
            Icon(
                imageVector = if (mfaChallenge == null) Icons.Default.Lock else Icons.Default.Sms,
                contentDescription = null,
            )
        },
        title = {
            Text(
                text = if (mfaChallenge == null) "登录郑州大学统一认证" else "短信安全验证 (MFA)",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (mfaChallenge == null) {
                    Text(
                        text = "输入学号与统一身份认证密码，仅通过 RSA 加密换取本地令牌，绝不在手机保存明文密码。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = account,
                        onValueChange = { account = it },
                        label = { Text("学号") },
                        singleLine = true,
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("统一认证密码") },
                        singleLine = true,
                        enabled = !isLoading,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = "学校已向您绑定的手机号发送安全验证码，请输入短信验证码完成登录。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = smsCode,
                        onValueChange = { smsCode = it },
                        label = { Text("6位短信验证码") },
                        singleLine = true,
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        enabled = !isLoading,
                        onClick = {
                            val ch = mfaChallenge ?: return@TextButton
                            scope.launch {
                                isLoading = true
                                errorMsg = null
                                statusText = "正在重发短信验证码..."
                                runCatching { appGraph.authRepo.resendSmsCode(ch) }
                                    .onSuccess { statusText = "验证码已重新发送，请注意查收" }
                                    .onFailure { errorMsg = it.localizedMessage ?: "重发失败" }
                                isLoading = false
                            }
                        },
                    ) {
                        Text("重新发送验证码")
                    }
                }

                if (isLoading && statusText.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(statusText, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }

                errorMsg?.let { err ->
                    Text(
                        text = err,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isLoading && if (mfaChallenge == null) {
                    account.isNotBlank() && password.isNotBlank()
                } else {
                    smsCode.isNotBlank()
                },
                onClick = {
                    scope.launch {
                        isLoading = true
                        errorMsg = null
                        val ch = mfaChallenge
                        if (ch == null) {
                            statusText = "正在连接学校统一认证..."
                            runCatching { appGraph.authRepo.beginLogin(account, password) }
                                .onSuccess { step ->
                                    when (step) {
                                        is AuthRepository.LoginStep.NeedSms -> {
                                            mfaChallenge = step.challenge
                                            statusText = ""
                                        }
                                        is AuthRepository.LoginStep.Success -> {
                                            statusText = "登录成功，正在同步课表与电费..."
                                            val curProfile = appGraph.userProfile.value
                                            if (curProfile.studentId != step.account) {
                                                appGraph.updateProfile(curProfile.copy(studentId = step.account))
                                            }
                                            val summary = appGraph.syncCampusAll()
                                            onLoginAndSyncSuccess(summary)
                                        }
                                    }
                                }
                                .onFailure { err ->
                                    errorMsg = err.localizedMessage ?: "登录失败"
                                }
                        } else {
                            statusText = "正在校验短信验证码..."
                            runCatching {
                                appGraph.authRepo.submitSmsCode(account, password, ch, smsCode)
                            }.onSuccess { step ->
                                statusText = "验证成功，正在同步课表与电费..."
                                val curProfile = appGraph.userProfile.value
                                if (curProfile.studentId != step.account) {
                                    appGraph.updateProfile(curProfile.copy(studentId = step.account))
                                }
                                val summary = appGraph.syncCampusAll()
                                onLoginAndSyncSuccess(summary)
                            }.onFailure { err ->
                                errorMsg = err.localizedMessage ?: "验证码校验失败"
                            }
                        }
                        isLoading = false
                    }
                },
            ) {
                Text(if (mfaChallenge == null) "登录并同步" else "验证并登录")
            }
        },
        dismissButton = {
            TextButton(enabled = !isLoading, onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}
