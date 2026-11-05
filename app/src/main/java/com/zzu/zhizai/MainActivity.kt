package com.zzu.zhizai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.zzu.zhizai.core.AppGraph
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
}
