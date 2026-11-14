package com.zzu.zhizai

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.ui.assistant.AssistantBallOverlay
import com.zzu.zhizai.ui.screens.*
import com.zzu.zhizai.ui.theme.ZhizaiTheme

enum class BottomNavItem(val title: String, val icon: ImageVector) {
    HOME("今日", Icons.Default.CalendarToday),
    CHAT("灵犀", Icons.Default.AutoAwesome),
    TODO("待办", Icons.Default.CheckCircleOutline),
    RADAR("雷达", Icons.Default.Radar),
    SETTINGS("设置", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appGraph = (application as ZhizaiApplication).appGraph

        setContent {
            ZhizaiTheme {
                MainAppScaffold(appGraph = appGraph)
            }
        }
    }
}

@Composable
fun MainAppScaffold(appGraph: AppGraph) {
    var selectedItem by remember { mutableStateOf(BottomNavItem.HOME) }
    var chatInitialPrompt by remember { mutableStateOf<String?>(null) }
    // 由右下角悬浮小球打开的全屏对话页
    var assistantOpen by remember { mutableStateOf(false) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current

    // 对话页展开时，返回键先关对话页，而不是退出 App
    BackHandler(enabled = assistantOpen) { assistantOpen = false }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                NavigationBar {
                    BottomNavItem.entries.forEach { item ->
                        NavigationBarItem(
                            icon = { Icon(item.icon, contentDescription = item.title) },
                            label = { Text(item.title) },
                            selected = selectedItem == item,
                            onClick = {
                                selectedItem = item
                                if (item != BottomNavItem.CHAT) {
                                    chatInitialPrompt = null
                                }
                            }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (selectedItem) {
                    BottomNavItem.HOME -> HomeScreen(
                        appGraph = appGraph,
                        onNavigateToChat = { prompt ->
                            chatInitialPrompt = prompt
                            selectedItem = BottomNavItem.CHAT
                        }
                    )
                    BottomNavItem.CHAT -> ChatScreen(
                        appGraph = appGraph,
                        initialPrompt = chatInitialPrompt
                    )
                    BottomNavItem.TODO -> TodoScreen(appGraph = appGraph)
                    BottomNavItem.RADAR -> NewsRadarScreen(appGraph = appGraph)
                    BottomNavItem.SETTINGS -> SettingsScreen(appGraph = appGraph)
                }
            }
        }

        // 全屏对话页：盖在 Tab 之上，避免销毁各 Tab 的滚动/输入状态
        if (assistantOpen) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                ChatScreen(
                    appGraph = appGraph,
                    onBack = { assistantOpen = false }
                )
            }
        }

        // 悬浮小球“灵犀”：始终位于最上层，对话页打开时缩小并上浮到输入区上方
        AssistantBallOverlay(
            appGraph = appGraph,
            chatOpen = assistantOpen,
            containerSize = containerSize,
            modifier = Modifier.align(Alignment.BottomEnd),
            onTap = {
                if (appGraph.llmClient.isConfigured()) {
                    assistantOpen = true
                } else {
                    Toast.makeText(
                        context,
                        "请先在「设置」中填写大模型 API Key",
                        Toast.LENGTH_SHORT
                    ).show()
                    selectedItem = BottomNavItem.SETTINGS
                }
            }
        )
    }
}
