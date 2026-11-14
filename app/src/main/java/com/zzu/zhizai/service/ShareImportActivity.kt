package com.zzu.zhizai.service

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.model.TodoSource
import com.zzu.zhizai.ui.theme.ZhizaiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * 接收来自微信 / QQ 等应用分享的群聊通知长图或截图，调用多模态 Vision 模型提取真实待办。
 */
class ShareImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val imageUri: Uri? = if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
        } else null

        val appGraph = AppGraph.get(applicationContext)

        setContent {
            val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsState()
            ZhizaiTheme(dynamicColor = uiPrefs.dynamicColorEnabled) {
                val scope = rememberCoroutineScope()
                var isAnalyzing by remember { mutableStateOf(imageUri != null) }
                var parseError by remember { mutableStateOf<String?>(null) }

                var title by remember { mutableStateOf("") }
                var deadlineText by remember { mutableStateOf("") }
                var category by remember { mutableStateOf("日常") }
                var content by remember { mutableStateOf("") }

                val categories = listOf("课程作业", "考试复习", "竞赛活动", "缴费充值", "日常")

                LaunchedEffect(imageUri) {
                    if (imageUri == null) {
                        parseError = "未获取到分享图片"
                        return@LaunchedEffect
                    }
                    isAnalyzing = true
                    val encoded = encodeImageUriToBase64(imageUri)
                    if (encoded == null) {
                        parseError = "无法读取分享图片"
                        isAnalyzing = false
                        return@LaunchedEffect
                    }
                    val result = appGraph.llmClient.analyzeScreenshotToTodoStructured(encoded)
                    result.onSuccess { draft ->
                        title = draft.title
                        deadlineText = draft.deadlineText
                        category = if (draft.category in categories) draft.category else "日常"
                        content = draft.content
                        parseError = null
                    }.onFailure { err ->
                        parseError = err.localizedMessage ?: "视觉识别失败，您可手动填写后保存"
                    }
                    isAnalyzing = false
                }

                AlertDialog(
                    onDismissRequest = { finish() },
                    title = {
                        Text(text = "智友 · 截图转待办", fontWeight = FontWeight.Bold)
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isAnalyzing) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Text("正在调用多模态视觉模型提取通知重点...", fontSize = 13.sp)
                                }
                            } else {
                                parseError?.let { err ->
                                    Text(
                                        text = "提示：$err",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                OutlinedTextField(
                                    value = title,
                                    onValueChange = { title = it },
                                    label = { Text("待办标题") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = deadlineText,
                                    onValueChange = { deadlineText = it },
                                    label = { Text("截止时间") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = content,
                                    onValueChange = { content = it },
                                    label = { Text("详细说明 / 要求") },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text("分类：", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    categories.take(3).forEach { cat ->
                                        FilterChip(
                                            selected = category == cat,
                                            onClick = { category = cat },
                                            label = { Text(cat, fontSize = 11.sp) },
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    categories.drop(3).forEach { cat ->
                                        FilterChip(
                                            selected = category == cat,
                                            onClick = { category = cat },
                                            label = { Text(cat, fontSize = 11.sp) },
                                        )
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            enabled = !isAnalyzing && title.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    appGraph.todoDao.insertTodo(
                                        TodoItem(
                                            title = title.trim(),
                                            content = content.trim(),
                                            deadlineText = deadlineText.trim(),
                                            category = category,
                                            source = TodoSource.SCREENSHOT,
                                        ),
                                    )
                                    appGraph.notifyWidgetsUpdated()
                                    Toast.makeText(
                                        this@ShareImportActivity,
                                        "✅ 已存入待办与全景时间轴",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    finish()
                                }
                            },
                        ) {
                            Text("一键存入待办")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { finish() }) {
                            Text("取消")
                        }
                    },
                )
            }
        }
    }

    private suspend fun encodeImageUriToBase64(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return@withContext Base64.encodeToString(rawBytes, Base64.NO_WRAP)

            val maxDim = 1280
            val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val scale = maxDim.toFloat() / maxOf(bitmap.width, bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }
}
