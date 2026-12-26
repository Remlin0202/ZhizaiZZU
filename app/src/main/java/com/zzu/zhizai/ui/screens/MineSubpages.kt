package com.zzu.zhizai.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.core.agent.AgentMessage
import com.zzu.zhizai.core.agent.LlmProtocol
import com.zzu.zhizai.core.agent.LlmProviderCatalog
import com.zzu.zhizai.core.plugin.CampusPlugin
import com.zzu.zhizai.core.plugin.CustomPluginSpec
import com.zzu.zhizai.core.plugin.PluginCreatorPlugin
import com.zzu.zhizai.data.prefs.AppFeature
import com.zzu.zhizai.ui.components.DockLayoutMode
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 「我的」二级详情页路由枚举 */
enum class MineSubpage(val title: String, val subtitle: String) {
    FEATURES("功能模块开关", "按需开启或隐藏资讯雷达、待办、闹钟、电费与智友"),
    PLUGINS("智友插件中心", "端侧 Function Calling 工具开关与即时试用"),
    LLM("大模型 API 引擎", "端侧直连云端兼容端点与连通性校验"),
    PROFILE("作息、画像与宿舍", "起床通勤参数、推荐画像标签与宿舍电表绑定"),
    APPEARANCE("外观与单手 Dock", "Material You 取色、Dock 停靠与伴侣定位"),
}

@Composable
fun MineSubpageHost(
    appGraph: AppGraph,
    subpage: MineSubpage,
    reserveTopOrbSpace: Boolean = false,
    onBack: () -> Unit,
    onTryPlugin: (String) -> Unit,
    onLaunchCreativeMode: (String) -> Unit = onTryPlugin,
    onReplayOnboarding: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val reserveEndDp by animateDpAsState(
        targetValue = if (reserveTopOrbSpace) 76.dp else 0.dp,
        animationSpec = tween(260),
        label = "subpageOrbReserve",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background),
    ) {
        Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 16.dp + reserveEndDp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回我的",
                    tint = scheme.onBackground,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = subpage.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subpage.subtitle,
                    fontSize = 11.5.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.65f))

        when (subpage) {
            MineSubpage.FEATURES -> FeatureTogglesSubpage(appGraph = appGraph)
            MineSubpage.PLUGINS -> PluginHubSubpage(
                appGraph = appGraph,
                onTryPlugin = onTryPlugin,
                onLaunchCreativeMode = onLaunchCreativeMode,
            )
            MineSubpage.LLM -> LlmConfigSubpage(appGraph = appGraph)
            MineSubpage.PROFILE -> ProfileAndDormSubpage(appGraph = appGraph)
            MineSubpage.APPEARANCE -> AppearanceSubpage(
                appGraph = appGraph,
                onReplayOnboarding = onReplayOnboarding,
            )
        }
    }
}

@Composable
private fun FeatureTogglesSubpage(appGraph: AppGraph) {
    val scheme = MaterialTheme.colorScheme
    val disabledFeatures by remember(appGraph) {
        appGraph.prefsStore.uiPrefsFlow
            .map { it.disabledFeatures }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = appGraph.prefsStore.uiPrefsFlow.value.disabledFeatures)
    val features = remember { AppFeature.entries }
    val enabledCount = features.count { it.key !in disabledFeatures }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.primaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(scheme.surface.copy(alpha = 0.9f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "已开启 $enabledCount / ${features.size} 个功能模块",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onPrimaryContainer,
                        )
                        Text(
                            text = "不常用的模块可随时隐藏，让界面保持简洁清爽。",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onPrimaryContainer.copy(alpha = 0.82f),
                        )
                    }
                    if (enabledCount < features.size) {
                        TextButton(onClick = { appGraph.prefsStore.resetAllFeaturesEnabled() }) {
                            Text("恢复全部", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        items(features, key = { it.key }) { feature ->
            val enabled = feature.key !in disabledFeatures
            Surface(
                onClick = { appGraph.prefsStore.setFeatureEnabled(feature, !enabled) },
                shape = RoundedCornerShape(18.dp),
                color = if (enabled) scheme.surface else scheme.surfaceVariant.copy(alpha = 0.42f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                color = if (enabled) scheme.secondaryContainer else scheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = iconForFeature(feature),
                            contentDescription = null,
                            tint = if (enabled) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = feature.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
                        )
                        Text(
                            text = feature.subtitle,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = enabled,
                        onCheckedChange = { checked -> appGraph.prefsStore.setFeatureEnabled(feature, checked) },
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "只隐藏入口，不删数据",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "关闭某个模块仅隐藏对应界面入口并暂停关联的 AI 工具插件；已保存的课表、待办、账号与配置都会完整保留，随时可重新打开。",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(88.dp),
            )
        }
    }
}

private fun iconForFeature(feature: AppFeature): ImageVector = when (feature) {
    AppFeature.RADAR -> Icons.Rounded.Radar
    AppFeature.ASSISTANT -> Icons.Rounded.SmartToy
    AppFeature.TODO -> Icons.Rounded.TaskAlt
    AppFeature.ALARM -> Icons.Rounded.Alarm
    AppFeature.DORM_ENERGY -> Icons.Rounded.Bolt
    AppFeature.EMPTY_ROOM -> Icons.Rounded.MeetingRoom
    AppFeature.DIDA_SYNC -> Icons.Rounded.Sync
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginHubSubpage(
    appGraph: AppGraph,
    onTryPlugin: (String) -> Unit,
    onLaunchCreativeMode: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()
    val plugins by appGraph.pluginRegistry.pluginsFlow.collectAsStateWithLifecycle()
    val customSpecs by appGraph.dynamicPluginRepo.specsFlow.collectAsStateWithLifecycle()
    val customSpecMap = remember(customSpecs) { customSpecs.associateBy { it.id } }
    val enabledCount = plugins.count { it.id !in uiPrefs.disabledPluginIds }

    var ideaInput by remember { mutableStateOf("") }
    var inspectingSpec by remember { mutableStateOf<CustomPluginSpec?>(null) }
    val prettyJson = remember { Json { prettyPrint = true; encodeDefaults = true } }
    val creativeIdeas = remember {
        listOf(
            "绩点计算器" to "请帮我创造一个郑大绩点计算插件，输入百分制成绩和学分即可计算绩点。",
            "考试倒计时" to "请帮我创造一个倒计时插件，输入目标日期 YYYY-MM-DD 即可算出剩余天数。",
            "每日学习打卡" to "请帮我创造一个本地学习打卡记录插件，支持添加、查看和删除打卡记录。",
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.primaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.surface.copy(alpha = 0.9f),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Extension,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "已激活 $enabledCount / ${plugins.size} 个校园能力插件",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onPrimaryContainer,
                        )
                        Text(
                            text = "关闭后的工具不会发送给大模型，也不允许调用，兼顾精准度与省 Token。",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onPrimaryContainer.copy(alpha = 0.82f),
                        )
                    }
                }
            }
        }

        // DSH 创造模式工坊卡片
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "DSH 创造模式 · AI 自造插件",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSecondaryContainer,
                            )
                            Text(
                                text = "用一句话描述想要的校园小工具，智友将现场生成并热加载进插件中心。",
                                fontSize = 11.5.sp,
                                color = scheme.onSecondaryContainer.copy(alpha = 0.82f),
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        creativeIdeas.forEach { (label, prompt) ->
                            FilterChip(
                                selected = false,
                                onClick = { onLaunchCreativeMode(prompt) },
                                label = { Text("✨ $label", fontSize = 11.5.sp) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = ideaInput,
                            onValueChange = { ideaInput = it },
                            placeholder = { Text("如：帮我做个背单词打卡本插件", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            enabled = ideaInput.isNotBlank(),
                            onClick = {
                                val text = ideaInput.trim()
                                ideaInput = ""
                                onLaunchCreativeMode("请用创造模式帮我新建一个端侧插件：$text")
                            },
                        ) {
                            Text("创造", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        items(plugins, key = { it.id }) { plugin ->
            val enabled = plugin.id !in uiPrefs.disabledPluginIds
            val customSpec = customSpecMap[plugin.id]
            PluginCard(
                plugin = plugin,
                enabled = enabled,
                customSpec = customSpec,
                onToggle = { checked -> appGraph.prefsStore.setPluginEnabled(plugin.id, checked) },
                onInspect = { customSpec?.let { inspectingSpec = it } },
                onDelete = {
                    if (customSpec != null) {
                        appGraph.dynamicPluginRepo.deleteAndUnregister(customSpec.id, appGraph.pluginRegistry)
                    }
                },
                onTry = {
                    val prompt = customSpec?.samplePrompt?.takeIf { it.isNotBlank() }
                        ?: samplePromptForPlugin(plugin.id)
                    if (plugin.id == PluginCreatorPlugin.ID) {
                        onLaunchCreativeMode(prompt)
                    } else {
                        onTryPlugin(prompt)
                    }
                },
            )
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "CampusPlugin 标准扩展契约",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "所有能力均以 Kotlin 纯端侧声明式 JSON Schema 注册到 PluginRegistry，支持内置插件与 AI 创造模式插件免重启热插拔。",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(88.dp),
            )
        }
    }

    inspectingSpec?.let { spec ->
        AlertDialog(
            onDismissRequest = { inspectingSpec = null },
            title = { Text("AI 创造插件定义 · ${spec.name}") },
            text = {
                Text(
                    text = prettyJson.encodeToString(spec),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 15.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { inspectingSpec = null }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun PluginCard(
    plugin: CampusPlugin,
    enabled: Boolean,
    customSpec: CustomPluginSpec? = null,
    onToggle: (Boolean) -> Unit,
    onInspect: () -> Unit = {},
    onDelete: () -> Unit = {},
    onTry: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (enabled) scheme.surface else scheme.surfaceVariant.copy(alpha = 0.42f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (enabled) scheme.secondaryContainer else scheme.surfaceVariant,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = iconForPlugin(plugin.id),
                            contentDescription = null,
                            tint = if (enabled) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = plugin.name,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
                        )
                        if (customSpec != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = scheme.primaryContainer,
                            ) {
                                Text(
                                    text = "AI 创造",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = if (customSpec != null) "${plugin.id} · ${customSpec.kind.label}" else plugin.id,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }

            Text(
                text = plugin.description,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = scheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (customSpec != null) {
                    TextButton(onClick = onInspect) {
                        Text("查看定义", fontSize = 11.5.sp)
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "删除插件",
                            tint = scheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (enabled) scheme.primaryContainer else scheme.surfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(enabled = enabled, onClick = onTry),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (enabled) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (enabled) "试用插件" else "已停用",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (enabled) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LlmConfigSubpage(appGraph: AppGraph) {
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    val initialCustomMode = remember { appGraph.prefsStore.llmCustomMode }
    val savedSpec = remember {
        LlmProviderCatalog.findById(appGraph.prefsStore.llmProviderId) ?: LlmProviderCatalog.defaultProvider()
    }

    var customMode by remember { mutableStateOf(initialCustomMode) }
    var selectedProviderId by remember {
        mutableStateOf(if (!initialCustomMode) savedSpec.id else LlmProviderCatalog.defaultProvider().id)
    }
    val activeSpec = remember(selectedProviderId) {
        LlmProviderCatalog.findById(selectedProviderId) ?: LlmProviderCatalog.defaultProvider()
    }

    var customProviderId by remember {
        mutableStateOf(
            if (initialCustomMode) appGraph.prefsStore.llmProviderId.ifBlank { "custom-gateway" } else "acme-gateway",
        )
    }
    var customName by remember { mutableStateOf(appGraph.prefsStore.llmCustomName) }
    var protocol by remember { mutableStateOf(LlmProtocol.fromId(appGraph.prefsStore.llmProtocol)) }

    var apiKey by remember { mutableStateOf(appGraph.tokenStore.llmApiKey) }
    var baseUrl by remember { mutableStateOf(appGraph.prefsStore.llmBaseUrl) }
    var model by remember { mutableStateOf(appGraph.prefsStore.llmModel) }
    var modelCatalog by remember { mutableStateOf(appGraph.prefsStore.llmModelCatalog) }

    var showKey by remember { mutableStateOf(false) }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var protocolMenuExpanded by remember { mutableStateOf(false) }
    var customAdvancedExpanded by remember { mutableStateOf(false) }
    var addModelExpanded by remember { mutableStateOf(false) }
    var pendingNewModel by remember { mutableStateOf("") }

    var fetchingModels by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    fun persistConfig() {
        val effectiveProviderId = if (customMode) {
            customProviderId.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "").ifEmpty { "custom-gateway" }
        } else {
            activeSpec.id
        }
        val effectiveProtocol = if (customMode) protocol else activeSpec.protocol
        val effectiveModel = model.trim().ifEmpty {
            if (customMode) modelCatalog.firstOrNull().orEmpty() else activeSpec.defaultModel
        }
        val effectiveCatalog = (if (customMode) modelCatalog else (activeSpec.recommendedModels + modelCatalog))
            .let { if (effectiveModel.isNotEmpty()) it + effectiveModel else it }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        model = effectiveModel
        modelCatalog = effectiveCatalog
        appGraph.updateLlmConfig(
            baseUrl = baseUrl,
            apiKey = apiKey,
            model = effectiveModel,
            protocol = effectiveProtocol,
            providerId = effectiveProviderId,
            customMode = customMode,
            customName = customName,
            modelCatalog = effectiveCatalog,
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // 顶部 Harness 双模式切换栏：第三方模型提供商 | 自定义模型 API
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHighest.copy(alpha = 0.68f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(
                                false to "第三方模型提供商",
                                true to "自定义模型 API",
                            ).forEach { (isCustomTab, tabTitle) ->
                                val selected = customMode == isCustomTab
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) scheme.surface else scheme.surface.copy(alpha = 0f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            customMode = isCustomTab
                                            statusMessage = null
                                            if (!isCustomTab) {
                                                baseUrl = activeSpec.baseUrl
                                                protocol = activeSpec.protocol
                                                if (model !in activeSpec.recommendedModels && model !in modelCatalog) {
                                                    model = activeSpec.defaultModel
                                                }
                                            }
                                        },
                                ) {
                                    Text(
                                        text = tabTitle,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (!customMode) {
                        // ── 模式 1：内置第三方模型提供商（默认 DeepSeek）──────────────────────
                        Text(
                            text = "从内置目录中选择 DeepSeek、通义千问、Kimi、OpenAI、Claude 等提供商，填入 API 密钥即可使用。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = scheme.onSurfaceVariant,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "提供商",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                            )
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = scheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { providerMenuExpanded = true },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = activeSpec.displayName,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = scheme.onSurface,
                                            )
                                            Text(
                                                text = "${activeSpec.id} · ${activeSpec.protocol.displayName}",
                                                fontSize = 11.sp,
                                                color = scheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "切换提供商",
                                            tint = scheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = providerMenuExpanded,
                                    onDismissRequest = { providerMenuExpanded = false },
                                ) {
                                    LlmProviderCatalog.providers.forEach { spec ->
                                        val isCurrent = spec.id == activeSpec.id
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = spec.displayName,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                        fontSize = 13.5.sp,
                                                    )
                                                    Text(
                                                        text = "${spec.defaultModel} · ${spec.id}",
                                                        fontSize = 11.sp,
                                                        color = scheme.onSurfaceVariant,
                                                    )
                                                }
                                            },
                                            trailingIcon = {
                                                if (isCurrent) {
                                                    Icon(
                                                        Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = scheme.primary,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            },
                                            onClick = {
                                                providerMenuExpanded = false
                                                selectedProviderId = spec.id
                                                baseUrl = spec.baseUrl
                                                protocol = spec.protocol
                                                model = spec.defaultModel
                                                modelCatalog = spec.recommendedModels
                                                testSuccess = null
                                                statusMessage = null
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("API 密钥") },
                            placeholder = { Text(activeSpec.keyHint) },
                            singleLine = true,
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "显示/隐藏密钥",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (apiKey.isBlank()) {
                            Text(
                                text = "尚未填入密钥；请填写「${activeSpec.displayName}」API 密钥，凭据仅加密存储在当前设备。",
                                fontSize = 11.5.sp,
                                color = scheme.primary,
                            )
                        }

                        // 模型选择 + 获取可用模型
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "主力模型",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                enabled = !fetchingModels,
                                onClick = {
                                    scope.launch {
                                        fetchingModels = true
                                        val res = appGraph.llmClient.fetchAvailableModels(
                                            targetBaseUrl = baseUrl,
                                            targetApiKey = apiKey,
                                            targetProtocol = activeSpec.protocol,
                                        )
                                        fetchingModels = false
                                        res.onSuccess { fetched ->
                                            modelCatalog = (activeSpec.recommendedModels + fetched).distinct()
                                            if (model.isBlank() || model !in modelCatalog) {
                                                model = fetched.firstOrNull() ?: activeSpec.defaultModel
                                            }
                                            testSuccess = true
                                            statusMessage = "已同步 ${fetched.size} 个可用模型"
                                        }.onFailure { err ->
                                            testSuccess = false
                                            statusMessage = err.localizedMessage ?: "拉取模型目录失败"
                                        }
                                    }
                                },
                            ) {
                                if (fetchingModels) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(5.dp))
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text("获取可用模型", fontSize = 12.sp)
                            }
                        }

                        val presetModels = remember(activeSpec, modelCatalog, model) {
                            (activeSpec.recommendedModels + modelCatalog + listOf(model))
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .distinct()
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            presetModels.forEach { mdl ->
                                FilterChip(
                                    selected = model == mdl,
                                    onClick = { model = mdl },
                                    label = { Text(mdl, fontSize = 11.5.sp) },
                                )
                            }
                        }

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))

                        // 可折叠 > 自定义设置（镜像网关地址 / 手动指定 Model ID）
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { customAdvancedExpanded = !customAdvancedExpanded }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (customAdvancedExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "自定义设置",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = scheme.onSurfaceVariant,
                            )
                        }

                        AnimatedVisibility(visible = customAdvancedExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = baseUrl,
                                    onValueChange = { baseUrl = it },
                                    label = { Text("API 地址（如需使用代理/中转镜像可修改）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = model,
                                    onValueChange = { model = it },
                                    label = { Text("自定义 Model ID") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    } else {
                        // ── 模式 2：自定义模型 API（中转站 / 自部署 / 三协议网关）──────────────
                        Text(
                            text = "连接中转站、自部署服务或其他兼容 OpenAI / Anthropic / Gemini 协议的接口，需填写 API 地址、协议和模型。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = scheme.onSurfaceVariant,
                        )

                        OutlinedTextField(
                            value = customProviderId,
                            onValueChange = { customProviderId = it },
                            label = { Text("Provider ID") },
                            placeholder = { Text("acme-gateway") },
                            supportingText = {
                                Text("以小写字母开头的标识，在请求中唯一标识该提供商，并用于派生凭据名。", fontSize = 11.sp)
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            label = { Text("显示名称") },
                            placeholder = { Text("如：校内网关 / DeepSeek 中转") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("API 地址") },
                            placeholder = { Text("https://gateway.example/v1") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "API 协议",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                            )
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = scheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { protocolMenuExpanded = true },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = protocol.displayName,
                                            fontSize = 13.5.sp,
                                            color = scheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "选择协议",
                                            tint = scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = protocolMenuExpanded,
                                    onDismissRequest = { protocolMenuExpanded = false },
                                ) {
                                    LlmProtocol.entries.forEach { proto ->
                                        DropdownMenuItem(
                                            text = { Text(proto.displayName, fontSize = 13.5.sp) },
                                            trailingIcon = {
                                                if (proto == protocol) {
                                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                                }
                                            },
                                            onClick = {
                                                protocolMenuExpanded = false
                                                protocol = proto
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("API 密钥") },
                            placeholder = { Text("输入 API 密钥") },
                            singleLine = true,
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "显示/隐藏密钥",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "模型目录",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                enabled = !fetchingModels,
                                onClick = {
                                    scope.launch {
                                        fetchingModels = true
                                        val res = appGraph.llmClient.fetchAvailableModels(
                                            targetBaseUrl = baseUrl,
                                            targetApiKey = apiKey,
                                            targetProtocol = protocol,
                                        )
                                        fetchingModels = false
                                        res.onSuccess { fetched ->
                                            modelCatalog = (modelCatalog + fetched).distinct()
                                            if (model.isBlank() || model !in modelCatalog) {
                                                model = fetched.firstOrNull().orEmpty()
                                            }
                                            testSuccess = true
                                            statusMessage = "已获取 ${fetched.size} 个可用模型"
                                        }.onFailure { err ->
                                            testSuccess = false
                                            statusMessage = err.localizedMessage ?: "拉取模型目录失败"
                                        }
                                    }
                                },
                            ) {
                                if (fetchingModels) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(5.dp))
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text("获取可用模型", fontSize = 12.sp)
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = scheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (modelCatalog.isEmpty()) {
                                Text(
                                    text = "模型选择器中暂无已收录模型；点击下方「+ 添加模型」或手动输入 ID 也可直接发送。",
                                    fontSize = 12.sp,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp),
                                )
                            } else {
                                FlowRow(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    modelCatalog.forEach { mdl ->
                                        FilterChip(
                                            selected = model == mdl,
                                            onClick = { model = mdl },
                                            label = { Text(mdl, fontSize = 11.5.sp) },
                                            trailingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "移除模型",
                                                    modifier = Modifier
                                                        .size(14.dp)
                                                        .clickable {
                                                            modelCatalog = modelCatalog.filterNot { it == mdl }
                                                            if (model == mdl) {
                                                                model = modelCatalog.firstOrNull().orEmpty()
                                                            }
                                                        },
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("当前启用 Model ID") },
                            placeholder = { Text("例如 deepseek-chat / gpt-5-mini / claude-sonnet-4-5") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { addModelExpanded = !addModelExpanded },
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("添加模型", fontSize = 12.5.sp)
                            }
                        }

                        AnimatedVisibility(visible = addModelExpanded) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = pendingNewModel,
                                    onValueChange = { pendingNewModel = it },
                                    label = { Text("新模型 ID") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = {
                                        val clean = pendingNewModel.trim()
                                        if (clean.isNotEmpty()) {
                                            modelCatalog = (modelCatalog + clean).distinct()
                                            model = clean
                                            pendingNewModel = ""
                                            addModelExpanded = false
                                        }
                                    },
                                ) {
                                    Text("确认")
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                persistConfig()
                                testSuccess = true
                                statusMessage = "配置已加密保存到本地手机"
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("仅保存")
                        }
                        Button(
                            enabled = !testing,
                            onClick = {
                                persistConfig()
                                scope.launch {
                                    testing = true
                                    statusMessage = null
                                    val result = appGraph.llmClient.chatCompletion(
                                        listOf(AgentMessage(role = "user", content = "请只回复 OK 两个字母")),
                                    )
                                    testing = false
                                    result.onSuccess { msg ->
                                        testSuccess = true
                                        statusMessage = "连通成功：${msg.content.trim().take(80)}"
                                    }.onFailure { err ->
                                        testSuccess = false
                                        statusMessage = "连通失败：${err.localizedMessage ?: "请检查网络与 Key"}"
                                    }
                                }
                            },
                            modifier = Modifier.weight(1.4f),
                        ) {
                            if (testing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = scheme.onPrimary,
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(if (testing) "校验中…" else "保存并测试连通性")
                        }
                    }

                    statusMessage?.let { msg ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (testSuccess == true) scheme.secondaryContainer else scheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = msg,
                                fontSize = 12.sp,
                                color = if (testSuccess == true) scheme.onSecondaryContainer else scheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(88.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileAndDormSubpage(appGraph: AppGraph) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    val profile by appGraph.userProfile.collectAsStateWithLifecycle()
    val authStatus by appGraph.authRepo.statusFlow.collectAsStateWithLifecycle()

    var morningPrep by remember(profile.morningPrepMinutes) { mutableIntStateOf(profile.morningPrepMinutes) }
    var commute by remember(profile.commuteMinutes) { mutableIntStateOf(profile.commuteMinutes) }
    var campus by remember(profile.campus) { mutableStateOf(profile.campus) }
    var grade by remember(profile.grade) { mutableStateOf(profile.grade) }
    var college by remember(profile.college) { mutableStateOf(profile.college) }
    var major by remember(profile.major) { mutableStateOf(profile.major) }
    var interestTags by remember(profile.interestTags) { mutableStateOf(profile.interestTags) }
    var customTag by remember { mutableStateOf("") }

    var showRoomPicker by remember { mutableStateOf(false) }
    var showCasLogin by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }

    val lightLabel = appGraph.prefsStore.lightRoomLabel ?: appGraph.prefsStore.lightRoomId ?: "未绑定"
    val acLabel = appGraph.prefsStore.acRoomLabel ?: appGraph.prefsStore.acRoomId ?: "未绑定"
    val presetCampuses = listOf("主校区", "南校区", "北校区", "东校区")
    val presetTags = listOf("学科竞赛", "人工智能", "保研推免", "奖助学金", "创新创业", "社会实践")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Alarm, contentDescription = null, tint = scheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("自适应闹钟前置耗时", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    MinuteStepperRow(
                        label = "起床洗漱耗时",
                        minutes = morningPrep,
                        onDecrease = { if (morningPrep > 5) morningPrep -= 5 },
                        onIncrease = { if (morningPrep < 90) morningPrep += 5 },
                    )
                    MinuteStepperRow(
                        label = "宿舍到教室通勤",
                        minutes = commute,
                        onDecrease = { if (commute > 5) commute -= 5 },
                        onIncrease = { if (commute < 60) commute += 5 },
                    )
                    Text(
                        text = "合计提前 ${morningPrep + commute} 分钟响铃（如 08:00 上课 → 明早 ${"%02d:%02d".format((480 - morningPrep - commute) / 60, (480 - morningPrep - commute) % 60)}）",
                        fontSize = 11.5.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("个人学业与雷达画像", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        presetCampuses.forEach { c ->
                            FilterChip(
                                selected = campus == c,
                                onClick = { campus = c },
                                label = { Text(c, fontSize = 12.sp) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = college,
                        onValueChange = { college = it },
                        label = { Text("学院（如：电气与信息工程学院）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = grade,
                            onValueChange = { grade = it },
                            label = { Text("年级") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            modifier = Modifier.weight(0.9f),
                        )
                        OutlinedTextField(
                            value = major,
                            onValueChange = { major = it },
                            label = { Text("专业") },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f),
                        )
                    }
                    Text("雷达优先关注标签", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        (presetTags + interestTags).distinct().forEach { tag ->
                            val active = tag in interestTags
                            FilterChip(
                                selected = active,
                                onClick = {
                                    interestTags = if (active) interestTags - tag else interestTags + tag
                                },
                                label = { Text(tag, fontSize = 11.5.sp) },
                                trailingIcon = if (active && tag !in presetTags) {
                                    {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "移除",
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                } else null,
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = customTag,
                            onValueChange = { customTag = it },
                            label = { Text("自定义关注词（如：数学建模）") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = {
                                val t = customTag.trim()
                                if (t.isNotEmpty() && t !in interestTags) {
                                    interestTags = interestTags + t
                                }
                                customTag = ""
                            },
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }

                    Button(
                        onClick = {
                            val updated = profile.copy(
                                morningPrepMinutes = morningPrep,
                                commuteMinutes = commute,
                                campus = campus.trim().ifEmpty { profile.campus },
                                grade = grade.trim().ifEmpty { profile.grade },
                                college = college.trim().ifEmpty { profile.college },
                                major = major.trim().ifEmpty { profile.major },
                                interestTags = interestTags.ifEmpty { listOf("学科竞赛") },
                            )
                            appGraph.updateProfile(updated)
                            scope.launch {
                                appGraph.newsRepo.rescoreAllByProfile()
                                Toast.makeText(context, "作息与雷达画像已更新", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("保存作息与画像设置")
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("宿舍电表与统一身份认证", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text("照明房间：$lightLabel", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Text("空调房间：$acLabel", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Text(
                        text = if (authStatus.loggedIn) "当前认证学号：${authStatus.account.orEmpty()}" else "尚未登录统一身份认证（可本地离线演示）",
                        fontSize = 12.sp,
                        color = if (authStatus.loggedIn) scheme.primary else scheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { showRoomPicker = true }, modifier = Modifier.weight(1f)) {
                            Text("切换宿舍房间")
                        }
                        if (authStatus.loggedIn) {
                            Button(
                                enabled = !isSyncing,
                                onClick = {
                                    scope.launch {
                                        isSyncing = true
                                        val summary = appGraph.syncCampusAll()
                                        isSyncing = false
                                        Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(if (isSyncing) "同步中…" else "同步校内数据")
                            }
                        } else {
                            Button(onClick = { showCasLogin = true }, modifier = Modifier.weight(1f)) {
                                Text("登录 CAS")
                            }
                        }
                    }
                    if (authStatus.loggedIn) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    appGraph.logoutCampus()
                                    Toast.makeText(context, "已清除校园会话凭证", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("退出校园登录")
                        }
                    }
                }
            }
        }

        item {
            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(88.dp),
            )
        }
    }

    if (showRoomPicker) {
        RoomPickerDialog(
            appGraph = appGraph,
            onDismiss = { showRoomPicker = false },
            onSelected = { msg ->
                showRoomPicker = false
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (showCasLogin) {
        CasLoginDialog(
            appGraph = appGraph,
            onDismiss = { showCasLogin = false },
            onLoginAndSyncSuccess = { msg ->
                showCasLogin = false
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            },
        )
    }
}

@Composable
private fun AppearanceSubpage(
    appGraph: AppGraph,
    onReplayOnboarding: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "visual_and_gestures") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = scheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("视觉配色与悬浮手势", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }

                    SettingToggleRow(
                        title = "Android Wallpaper 动态取色",
                        subtitle = "自动提取系统壁纸低饱和主色，界面与「智友」伴侣球同步焕彩",
                        checked = uiPrefs.dynamicColorEnabled,
                        onCheckedChange = { appGraph.prefsStore.setDynamicColorEnabled(it) },
                    )

                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))

                    SettingToggleRow(
                        title = "预见式返回手势动画",
                        subtitle = "侧滑返回时实时缩放卡片并透出底层页面；在「今日」首页侧滑可预览回桌面",
                        checked = uiPrefs.predictiveBackEnabled,
                        onCheckedChange = { appGraph.prefsStore.setPredictiveBackEnabled(it) },
                    )

                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))

                    Text(
                        text = "悬浮导航 Dock 停靠位置（长按或轻点胶囊 ⇄ 可随时快切）",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    DockLayoutMode.entries.forEach { mode ->
                        AvoidPolicyOption(
                            selected = uiPrefs.dockLayout == mode,
                            title = "${mode.label}（${mode.shortBadge}）",
                            subtitle = mode.description,
                            onClick = { appGraph.prefsStore.setDockLayout(mode) },
                        )
                    }
                }
            }
        }

        item(key = "orb_dock_position") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = scheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("「智友」停靠位置", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }

                    AvoidPolicyOption(
                        selected = !uiPrefs.orbTopSafeMode,
                        title = "Dock 同排伴侣停靠（推荐）",
                        subtitle = "与悬浮 Dock 并排居于底部安全带，始终保持稳定位置不随滑动乱跑",
                        onClick = { appGraph.prefsStore.setOrbTopSafeMode(false) },
                    )

                    AvoidPolicyOption(
                        selected = uiPrefs.orbTopSafeMode,
                        title = "右上角标题栏安全停靠",
                        subtitle = "常驻顶部标题留白区（与内容零交叉），底部画面完整留白",
                        onClick = { appGraph.prefsStore.setOrbTopSafeMode(true) },
                    )
                }
            }
        }

        item(key = "replay_onboarding") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.primaryContainer,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "启动动画与新手引导",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "重温一次开屏动画与 4 步使用引导，随时调整单手导航与功能模块。",
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onReplayOnboarding,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "重温初次启动动画与新手引导",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        item(key = "privacy_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "端侧零服务器隐私架构",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "CAS 凭据、教务课表与一卡通读数均保留在本机 Room 与 Keystore 加密存储，不经任何第三方中转服务器。",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            Spacer(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(88.dp),
            )
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
            Text(subtitle, fontSize = 11.5.sp, lineHeight = 16.sp, color = scheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AvoidPolicyOption(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) scheme.primaryContainer.copy(alpha = 0.65f) else scheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
                Text(subtitle, fontSize = 11.5.sp, color = scheme.onSurfaceVariant)
            }
            if (selected) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = scheme.primary)
            }
        }
    }
}

@Composable
private fun MinuteStepperRow(
    label: String,
    minutes: Int,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, color = scheme.onSurface)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDecrease, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Remove, contentDescription = "减少", modifier = Modifier.size(16.dp))
            }
            Text(
                text = "$minutes 分钟",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            IconButton(onClick = onIncrease, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "增加", modifier = Modifier.size(16.dp))
            }
        }
    }
}

private fun iconForPlugin(id: String): ImageVector = when (id) {
    "query_schedule" -> Icons.Rounded.CalendarMonth
    "query_empty_classrooms" -> Icons.Rounded.MeetingRoom
    "set_adaptive_alarm" -> Icons.Rounded.Alarm
    "manage_todo" -> Icons.Rounded.TaskAlt
    "query_dorm_electricity" -> Icons.Rounded.Bolt
    "campus_radar" -> Icons.Rounded.Radar
    else -> Icons.Rounded.AutoAwesome
}

private fun samplePromptForPlugin(id: String): String = when (id) {
    "query_schedule" -> "帮我查一下今天的课表安排以及明天早上有没有课"
    "query_empty_classrooms" -> "帮我查询当前时间点主校区有哪些空教室适合自习"
    "set_adaptive_alarm" -> "帮我依据明早第一节课与洗漱通勤参数计算自适应闹钟"
    "manage_todo" -> "列出我目前所有未完成待办事项，按截止紧急程度排序"
    "query_dorm_electricity" -> "查一下我宿舍当前的照明与空调电费余额，以及预计还能用几天"
    "campus_radar" -> "用官网资讯雷达查一下近期和我专业匹配的学科竞赛通知"
    PluginCreatorPlugin.ID -> "请帮我创造一个郑大绩点计算插件，输入百分制成绩和学分即可计算绩点。"
    else -> "介绍一下你当前启用的校园工具插件"
}
