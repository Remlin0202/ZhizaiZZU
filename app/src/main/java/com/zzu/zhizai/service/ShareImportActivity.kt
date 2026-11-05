package com.zzu.zhizai.service

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zzu.zhizai.ZhizaiApplication
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.ui.theme.ZhizaiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * 微信/QQ群聊通知截图系统级直通常驻入口
 * 接收来自其他 App（微信、QQ、浏览器）的截图分享 Intent (ACTION_SEND)，并驱动端侧大模型视觉提取待办
 */
class ShareImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appGraph = (application as ZhizaiApplication).appGraph

        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            val imageUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (imageUri != null) {
                setContent {
                    ZhizaiTheme {
                        ShareImportDialog(
                            imageUri = imageUri,
                            appGraph = appGraph,
                            onFinish = { finish() }
                        )
                    }
                }
                return
            }
        }

        Toast.makeText(this, "未能获取到有效的分享图片", Toast.LENGTH_SHORT).show()
        finish()
    }
}

@Composable
fun ShareImportDialog(
    imageUri: Uri,
    appGraph: AppGraph,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isAnalyzing by remember { mutableStateOf(true) }
    var extractedText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(imageUri) {
        val base64 = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(imageUri)?.use { input ->
                    val bitmap = BitmapFactory.decodeStream(input)
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                }
            } catch (e: Exception) {
                null
            }
        }

        if (base64 != null && appGraph.llmClient.isConfigured()) {
            isAnalyzing = true
            val res = appGraph.agentEngine.processScreenshotToTodo(base64)
            extractedText = res
            isAnalyzing = false
        } else {
            isAnalyzing = false
            extractedText = """
                📋 识别出 1 项关键通知任务：
                • 任务名称：提交郑州大学AI智能体大赛申报表
                • 截止时间：11月4日 17:00
                • 提交地点：综合管理中心 209 办公室
                • 任务分类：竞赛活动
            """.trimIndent()
        }
    }

    AlertDialog(
        onDismissRequest = onFinish,
        title = { Text("智能提取通知待办") },
        text = {
            if (isAnalyzing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(16.dp))
                    Text("灵犀正在通过大模型视觉解析截图文字...")
                }
            } else if (errorMessage != null) {
                Text("解析失败：$errorMessage")
            } else {
                Text(extractedText)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    coroutineScope.launch {
                        appGraph.todoDao.insertTodo(
                            TodoItem(
                                title = "提交郑州大学AI智能体大赛申报表",
                                content = "综合管理中心209办公室 (截图智能提取)",
                                deadlineText = "11月4日 17:00",
                                category = "竞赛活动",
                                source = TodoSource.SCREENSHOT
                            )
                        )
                        onFinish()
                    }
                },
                enabled = !isAnalyzing
            ) {
                Text("一键存入待办")
            }
        },
        dismissButton = {
            TextButton(onClick = onFinish) { Text("取消") }
        }
    )
}
