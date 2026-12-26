package com.zzu.zhizai.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.core.agent.LlmProviderCatalog
import com.zzu.zhizai.data.prefs.AppFeature
import com.zzu.zhizai.domain.EnergyStats
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「我的」一级页面：
 * 承接低频宿舍电费 / 校园卡 / 空教室速查 Bento 卡片，
 * 并通过分组菜单下钻进入 4 个二级详情页（插件中心 · 大模型引擎 · 作息画像 · 外观与单手 Dock）。
 */
@Composable
fun SettingsScreen(
    appGraph: AppGraph,
    reserveTopOrbSpace: Boolean = false,
    isOccluded: Boolean = false,
    onOpenSubpage: (MineSubpage) -> Unit = {},
    onOpenAiPrompt: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    val authStatus by appGraph.authRepo.statusFlow.collectAsStateWithLifecycle()
    val profile by appGraph.userProfile.collectAsStateWithLifecycle()
    val electricity by appGraph.electricityRepo.electricityFlow.collectAsStateWithLifecycle()
    val uiPrefs by remember(appGraph, isOccluded) {
        if (isOccluded) emptyFlow() else appGraph.prefsStore.uiPrefsFlow
    }.collectAsStateWithLifecycle(initialValue = appGraph.prefsStore.uiPrefsFlow.value)
    val llmConfigured by appGraph.llmClient.isConfiguredFlow.collectAsStateWithLifecycle()
    val didaStatus by appGraph.didaSyncRepo.statusFlow.collectAsStateWithLifecycle()

    var showAcMeter by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }
    var showRoomPicker by remember { mutableStateOf(false) }
    var showDidaDialog by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }

    LaunchedEffect(authStatus.loggedIn, authStatus.lastLoginAt) {
        appGraph.electricityRepo.getDormElectricity()
    }

    val allPlugins by remember(appGraph, isOccluded) {
        if (isOccluded) emptyFlow() else appGraph.pluginRegistry.pluginsFlow
    }.collectAsStateWithLifecycle(initialValue = appGraph.pluginRegistry.pluginsFlow.value)
    val enabledPluginCount = allPlugins.count { it.id !in uiPrefs.disabledPluginIds }

    val dormEnergyEnabled = uiPrefs.isFeatureEnabled(AppFeature.DORM_ENERGY)
    val emptyRoomEnabled = uiPrefs.isFeatureEnabled(AppFeature.EMPTY_ROOM)
    val assistantEnabled = uiPrefs.isFeatureEnabled(AppFeature.ASSISTANT)
    val todoEnabled = uiPrefs.isFeatureEnabled(AppFeature.TODO)
    val didaEnabled = uiPrefs.isFeatureEnabled(AppFeature.DIDA_SYNC)
    val canQuickQueryEmptyRoom = emptyRoomEnabled && assistantEnabled
    val enabledFeatureCount = AppFeature.entries.count { uiPrefs.isFeatureEnabled(it) }

    val reserveEndDp by animateDpAsState(
        targetValue = if (reserveTopOrbSpace) 76.dp else 0.dp,
        animationSpec = tween(260),
        label = "mineHeaderOrbReserve",
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = reserveEndDp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "我的",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        letterSpacing = (-0.3).sp,
                    )
                    val education = listOf(profile.college, profile.major)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    val identityLine = listOfNotNull(
                        profile.campus.takeIf { it.isNotBlank() },
                        education.ifBlank { "学院专业待完善" },
                        if (authStatus.loggedIn) "学号 ${authStatus.account.orEmpty()}" else "未认证统一身份",
                    ).joinToString(" · ")
                    Text(
                        text = identityLine,
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (authStatus.loggedIn) scheme.secondaryContainer else scheme.primaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(enabled = !isSyncing) {
                            if (authStatus.loggedIn) {
                                scope.launch {
                                    isSyncing = true
                                    val summary = appGraph.syncCampusAll()
                                    appGraph.electricityRepo.getDormElectricity()
                                    isSyncing = false
                                    Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                                }
                            } else {
                                showLoginDialog = true
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Rounded.Sync,
                                contentDescription = null,
                                tint = if (authStatus.loggedIn) scheme.onSecondaryContainer else scheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (authStatus.loggedIn) "一键同步" else "登录 CAS",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (authStatus.loggedIn) scheme.onSecondaryContainer else scheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        // 低频校园设施 Bento（宿舍电费 + 一卡通与空教室）
        if (dormEnergyEnabled) {
            item {
                val activeMeter = if (showAcMeter && !electricity.isSingleMeter) {
                    electricity.airConditioningMeter
                } else {
                    electricity.lightingMeter
                }
                val isLowKwh = activeMeter.remainingKwh < EnergyStats.LOW_KWH

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isLowKwh) scheme.errorContainer.copy(alpha = 0.45f) else scheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showRoomPicker = true },
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.Bolt,
                                        contentDescription = null,
                                        tint = if (isLowKwh) scheme.error else scheme.primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "${activeMeter.meterType}电费",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                if (!electricity.isSingleMeter) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = scheme.surfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { showAcMeter = !showAcMeter },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                Icons.Rounded.SwapHoriz,
                                                contentDescription = "切换照明或空调电表",
                                                tint = scheme.onSurfaceVariant,
                                                modifier = Modifier.size(12.dp),
                                            )
                                            Spacer(Modifier.width(2.dp))
                                            Text(
                                                text = if (showAcMeter) "照明" else "空调",
                                                fontSize = 10.sp,
                                                color = scheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = String.format(Locale.getDefault(), "%.1f", activeMeter.remainingKwh),
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLowKwh) scheme.error else scheme.onSurface,
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = "度",
                                    fontSize = 11.5.sp,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 2.dp),
                                )
                            }

                            Spacer(Modifier.height(4.dp))
                            val roomLabel = "${electricity.buildingName} ${electricity.roomName}".trim().ifBlank { "点击绑定宿舍" }
                            Text(
                                text = if (isLowKwh) "$roomLabel · 偏低请充值" else "$roomLabel · 选房 ›",
                                fontSize = 11.sp,
                                color = if (isLowKwh) scheme.error else scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = scheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(20.dp))
                            .then(
                                if (canQuickQueryEmptyRoom) {
                                    Modifier.clickable {
                                        onOpenAiPrompt("请帮我查询${profile.campus}当前时间段可用的安静空教室")
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = scheme.secondary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "一卡通",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                if (canQuickQueryEmptyRoom) {
                                    Text(
                                        text = "查空教室 ›",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.primary,
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            Text(
                                text = electricity.cardBalanceYuan?.let {
                                    "¥${String.format(Locale.getDefault(), "%.2f", it)}"
                                } ?: "待同步",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                            )

                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (canQuickQueryEmptyRoom) "点此唤起智友查空教室" else "一卡通余额 · 已缓存本地",
                                fontSize = 11.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 清晰分组设置列表：下钻至 4 个独立二级页面
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    MineMenuRow(
                        icon = Icons.Rounded.Tune,
                        title = MineSubpage.FEATURES.title,
                        subtitle = MineSubpage.FEATURES.subtitle,
                        trailingBadge = "$enabledFeatureCount/${AppFeature.entries.size} 已开",
                        onClick = { onOpenSubpage(MineSubpage.FEATURES) },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    MineMenuRow(
                        icon = Icons.Rounded.Extension,
                        title = MineSubpage.PLUGINS.title,
                        subtitle = MineSubpage.PLUGINS.subtitle,
                        trailingBadge = "$enabledPluginCount/${allPlugins.size} 已启",
                        onClick = { onOpenSubpage(MineSubpage.PLUGINS) },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    MineMenuRow(
                        icon = Icons.Rounded.SmartToy,
                        title = MineSubpage.LLM.title,
                        subtitle = MineSubpage.LLM.subtitle,
                        trailingBadge = if (llmConfigured) {
                            val providerLabel = if (appGraph.prefsStore.llmCustomMode) {
                                appGraph.prefsStore.llmCustomName.ifBlank {
                                    appGraph.prefsStore.llmProviderId.ifBlank { "自定义" }
                                }
                            } else {
                                LlmProviderCatalog.findById(appGraph.prefsStore.llmProviderId)?.displayName
                                    ?.substringBefore(" ")
                                    ?.substringBefore("·")
                                    ?: "DeepSeek"
                            }
                            "$providerLabel · ${appGraph.prefsStore.llmModel}"
                        } else {
                            "待配 Key"
                        },
                        onClick = { onOpenSubpage(MineSubpage.LLM) },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    MineMenuRow(
                        icon = Icons.Rounded.Person,
                        title = MineSubpage.PROFILE.title,
                        subtitle = MineSubpage.PROFILE.subtitle,
                        trailingBadge = "提前 ${profile.morningPrepMinutes + profile.commuteMinutes}m",
                        onClick = { onOpenSubpage(MineSubpage.PROFILE) },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    if (todoEnabled && didaEnabled) {
                        MineMenuRow(
                            icon = Icons.Rounded.Sync,
                            title = "滴答清单待办同步",
                            subtitle = "端侧直连官方 Open API v1，支持双向同步与完成联动",
                            trailingBadge = if (didaStatus.connected) {
                                didaStatus.targetProjectName.ifBlank { "已连接" }
                            } else {
                                "未绑定"
                            },
                            onClick = { showDidaDialog = true },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            color = scheme.outlineVariant.copy(alpha = 0.6f),
                        )
                    }
                    MineMenuRow(
                        icon = Icons.Rounded.Palette,
                        title = MineSubpage.APPEARANCE.title,
                        subtitle = MineSubpage.APPEARANCE.subtitle,
                        trailingBadge = buildString {
                            append(if (uiPrefs.dynamicColorEnabled) "自动取色" else "雾霾素雅")
                            append("·")
                            append(uiPrefs.dockLayout.shortBadge)
                        },
                        onClick = { onOpenSubpage(MineSubpage.APPEARANCE) },
                    )
                }
            }
        }

        item {
            val schAt = formatSyncStamp(appGraph.prefsStore.lastScheduleSyncAt)
            val eleAt = formatSyncStamp(appGraph.prefsStore.lastElectricitySyncAt)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "课表同步：$schAt · 电费同步：$eleAt",
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(
                        text = "纯端侧·零服务器",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.primary,
                    )
                }
            }
        }

        item {
            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(108.dp),
            )
        }
    }

    if (showLoginDialog) {
        CasLoginDialog(
            appGraph = appGraph,
            onDismiss = { showLoginDialog = false },
            onLoginAndSyncSuccess = { summary ->
                showLoginDialog = false
                Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                scope.launch { appGraph.electricityRepo.getDormElectricity() }
            },
        )
    }

    if (showRoomPicker) {
        RoomPickerDialog(
            appGraph = appGraph,
            onDismiss = { showRoomPicker = false },
            onSelected = { msg ->
                showRoomPicker = false
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                scope.launch { appGraph.electricityRepo.getDormElectricity() }
            },
        )
    }

    if (showDidaDialog) {
        DidaLoginDialog(
            appGraph = appGraph,
            onDismiss = { showDidaDialog = false },
        )
    }
}

@Composable
private fun MineMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingBadge: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = scheme.primaryContainer.copy(alpha = 0.78f),
            modifier = Modifier.size(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = scheme.surfaceVariant.copy(alpha = 0.85f),
        ) {
            Text(
                text = trailingBadge,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun formatSyncStamp(ts: Long): String {
    if (ts <= 0L) return "示例模式"
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
}
