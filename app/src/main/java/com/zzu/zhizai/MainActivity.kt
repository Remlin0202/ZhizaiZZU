package com.zzu.zhizai

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.ui.assistant.AssistantBallOverlay
import com.zzu.zhizai.ui.assistant.MorphAssistantWindow
import com.zzu.zhizai.ui.assistant.OrbAvoidMode
import com.zzu.zhizai.ui.components.DockLayoutMode
import com.zzu.zhizai.ui.components.DockTab
import com.zzu.zhizai.ui.components.FloatingDockOverlay
import com.zzu.zhizai.ui.onboarding.FirstLaunchSplashOverlay
import com.zzu.zhizai.ui.onboarding.OnboardingTutorialOverlay
import com.zzu.zhizai.ui.screens.CasLoginDialog
import com.zzu.zhizai.ui.screens.HomeScreen
import com.zzu.zhizai.ui.screens.MineSubpage
import com.zzu.zhizai.ui.screens.MineSubpageHost
import com.zzu.zhizai.ui.screens.NewsRadarScreen
import com.zzu.zhizai.ui.screens.SettingsScreen
import com.zzu.zhizai.ui.theme.ZhizaiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

internal data class PredictiveBackVisual(
    val scale: Float,
    val cornerRadius: Dp,
    val translationXFactor: Float,
    val translationY: Float,
    val alpha: Float,
)

/** 将 Android 14+ 边缘返回进度映射为跟手缩放/圆角/位移参数 */
internal fun computePredictiveBackVisual(
    progress: Float,
    swipeFromRight: Boolean,
    touchDeltaY: Float = 0f,
    isOverlay: Boolean = true,
): PredictiveBackVisual {
    val p = progress.coerceIn(0f, 1f)
    val minScale = if (isOverlay) 0.86f else 0.92f
    val maxCorner = if (isOverlay) 28f else 22f
    val dir = if (swipeFromRight) -1f else 1f
    val maxShiftFactor = if (isOverlay) 0.08f else 0.05f
    return PredictiveBackVisual(
        scale = 1f - (1f - minScale) * p,
        cornerRadius = (maxCorner * p).dp,
        translationXFactor = dir * maxShiftFactor * p,
        translationY = touchDeltaY.coerceIn(-48f, 48f) * p,
        alpha = 1f - 0.10f * p,
    )
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT,
            ),
        )

        val appGraph = (application as ZhizaiApplication).appGraph

        setContent {
            val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()
            ZhizaiTheme(dynamicColor = uiPrefs.dynamicColorEnabled) {
                MainAppScaffold(appGraph = appGraph)
            }
        }
    }
}

@Composable
fun MainAppScaffold(appGraph: AppGraph) {
    val scheme = MaterialTheme.colorScheme
    val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()
    val pendingReminder by appGraph.agentEngine.pendingReminder.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(DockTab.TODAY) }
    var activeSubpage by remember { mutableStateOf<MineSubpage?>(null) }

    var assistantOpen by remember { mutableStateOf(false) }
    var initialChatPrompt by remember { mutableStateOf<String?>(null) }
    var promptNonce by remember { mutableLongStateOf(0L) }
    var autoSendInitial by remember { mutableStateOf(false) }

    val initialOnboardingCompleted = remember(appGraph) { uiPrefs.onboardingCompleted }
    var showIntroSplash by remember { mutableStateOf(true) }
    var splashIsFullIntro by remember { mutableStateOf(!initialOnboardingCompleted) }
    var showOnboardingTutorial by remember { mutableStateOf(false) }
    var onboardingStep by remember { mutableIntStateOf(0) }
    var showCasDialogAfterOnboarding by remember { mutableStateOf(false) }
    val blockingIntroActive = showIntroSplash || showOnboardingTutorial

    var dockWidthPx by remember { mutableIntStateOf(0) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var orbCenterInWindow by remember { mutableStateOf(Offset.Zero) }

    // 根级滚动监测：滚动中「智友」伴侣球自动半贴边让位，停稳 850ms 后丝滑回位
    var scrollPulse by remember { mutableLongStateOf(0L) }
    var isListScrolling by remember { mutableStateOf(false) }

    LaunchedEffect(scrollPulse) {
        if (scrollPulse > 0L) {
            isListScrolling = true
            delay(850)
            isListScrolling = false
        }
    }

    LaunchedEffect(assistantOpen) {
        appGraph.agentEngine.setWindowVisible(assistantOpen)
    }

    val nestedScrollDetector = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (kotlin.math.abs(available.y) > 1.5f) {
                    scrollPulse += 1L
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (kotlin.math.abs(consumed.y) > 1.5f) {
                    scrollPulse += 1L
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (kotlin.math.abs(available.y) > 120f) {
                    scrollPulse += 1L
                }
                return Velocity.Zero
            }
        }
    }

    var backProgress by remember { mutableFloatStateOf(0f) }
    var backSwipeFromRight by remember { mutableStateOf(false) }
    var backTouchDeltaY by remember { mutableFloatStateOf(0f) }

    val finishOnboarding: (Boolean) -> Unit = { launchCasLogin ->
        appGraph.prefsStore.setOnboardingCompleted(true)
        showOnboardingTutorial = false
        onboardingStep = 0
        if (launchCasLogin) {
            showCasDialogAfterOnboarding = true
        }
    }

    val replayOnboarding: () -> Unit = {
        assistantOpen = false
        onboardingStep = 0
        splashIsFullIntro = true
        showOnboardingTutorial = false
        showIntroSplash = true
    }

    // 第 0 层系统返回：片头跳过 / 引导步进回退
    BackHandler(enabled = showIntroSplash) {
        showIntroSplash = false
        if (splashIsFullIntro) {
            showOnboardingTutorial = true
        }
    }
    BackHandler(enabled = !showIntroSplash && showOnboardingTutorial) {
        if (onboardingStep > 0) {
            onboardingStep -= 1
        } else {
            finishOnboarding(false)
        }
    }

    // 第 1 层预见式返回：收起 3/4「智友」悬浮形态窗
    PredictiveBackHandler(enabled = !blockingIntroActive && assistantOpen) { backEvents: Flow<BackEventCompat> ->
        var anchorY: Float? = null
        try {
            backEvents.collect { event ->
                if (anchorY == null) anchorY = event.touchY
                backProgress = event.progress
                backSwipeFromRight = event.swipeEdge == BackEventCompat.EDGE_RIGHT
                backTouchDeltaY = ((event.touchY - (anchorY ?: event.touchY)) * 0.25f)
            }
            backProgress = 0f
            backTouchDeltaY = 0f
            assistantOpen = false
        } catch (_: CancellationException) {
            backProgress = 0f
            backTouchDeltaY = 0f
        }
    }

    // 第 2 层预见式返回：二级详情页回到「我的」
    PredictiveBackHandler(enabled = !blockingIntroActive && !assistantOpen && activeSubpage != null) { backEvents: Flow<BackEventCompat> ->
        var anchorY: Float? = null
        try {
            backEvents.collect { event ->
                if (anchorY == null) anchorY = event.touchY
                backProgress = event.progress
                backSwipeFromRight = event.swipeEdge == BackEventCompat.EDGE_RIGHT
                backTouchDeltaY = ((event.touchY - (anchorY ?: event.touchY)) * 0.2f)
            }
            backProgress = 0f
            backTouchDeltaY = 0f
            activeSubpage = null
        } catch (_: CancellationException) {
            backProgress = 0f
            backTouchDeltaY = 0f
        }
    }

    // 第 3 层预见式返回：非「今日」核心 Tab 滑回「今日」
    PredictiveBackHandler(
        enabled = !blockingIntroActive && !assistantOpen && activeSubpage == null && selectedTab != DockTab.TODAY,
    ) { backEvents: Flow<BackEventCompat> ->
        var anchorY: Float? = null
        try {
            backEvents.collect { event ->
                if (anchorY == null) anchorY = event.touchY
                backProgress = event.progress
                backSwipeFromRight = event.swipeEdge == BackEventCompat.EDGE_RIGHT
                backTouchDeltaY = ((event.touchY - (anchorY ?: event.touchY)) * 0.2f)
            }
            backProgress = 0f
            backTouchDeltaY = 0f
            selectedTab = DockTab.TODAY
        } catch (_: CancellationException) {
            backProgress = 0f
            backTouchDeltaY = 0f
        }
    }

    val openMorphWithPrompt: (String) -> Unit = { prompt ->
        appGraph.agentEngine.consumePendingReminder()
        initialChatPrompt = prompt
        promptNonce += 1L
        autoSendInitial = true
        assistantOpen = true
    }

    val openMorphPlain: () -> Unit = {
        appGraph.agentEngine.consumePendingReminder()
        initialChatPrompt = null
        autoSendInitial = false
        assistantOpen = true
    }

    val allPlugins = remember(appGraph) { appGraph.pluginRegistry.getAllPlugins() }
    val enabledPluginCount = allPlugins.count { it.id !in uiPrefs.disabledPluginIds }

    val context = LocalContext.current
    val cycleDockLayout: () -> Unit = {
        val next = uiPrefs.dockLayout.nextMode()
        appGraph.prefsStore.setDockLayout(next)
        Toast.makeText(context, "导航栏：${next.label}", Toast.LENGTH_SHORT).show()
    }

    val avoidMode = if (uiPrefs.orbTopSafeMode) {
        OrbAvoidMode.TOP_SAFE_DOCK
    } else {
        OrbAvoidMode.SMART_DOCK_BUDDY
    }
    val reserveTopOrbSpace = uiPrefs.orbTopSafeMode && !assistantOpen
    val tabReserveTopOrbSpace = reserveTopOrbSpace && uiPrefs.dockLayout != DockLayoutMode.RIGHT_VERTICAL
    val leftDockInset by animateDpAsState(
        targetValue = if (activeSubpage == null && uiPrefs.dockLayout == DockLayoutMode.LEFT_VERTICAL) 56.dp else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "leftDockInset",
    )
    val rightDockInset by animateDpAsState(
        targetValue = if (activeSubpage == null && uiPrefs.dockLayout == DockLayoutMode.RIGHT_VERTICAL) 56.dp else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "rightDockInset",
    )

    val pageBackVisual = computePredictiveBackVisual(
        progress = if (!assistantOpen) backProgress else 0f,
        swipeFromRight = backSwipeFromRight,
        touchDeltaY = backTouchDeltaY,
        isOverlay = false,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .onSizeChanged { containerSize = it },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(nestedScrollDetector)
                .graphicsLayer {
                    if (!assistantOpen && backProgress > 0.001f) {
                        scaleX = pageBackVisual.scale
                        scaleY = pageBackVisual.scale
                        translationX = containerSize.width * pageBackVisual.translationXFactor
                        translationY = pageBackVisual.translationY
                        alpha = pageBackVisual.alpha
                    }
                }
                .clip(
                    if (!assistantOpen && backProgress > 0.001f) {
                        RoundedCornerShape(pageBackVisual.cornerRadius)
                    } else {
                        RoundedCornerShape(0.dp)
                    },
                ),
        ) {
            val currentSubpage = activeSubpage
            if (currentSubpage != null) {
                MineSubpageHost(
                    appGraph = appGraph,
                    subpage = currentSubpage,
                    reserveTopOrbSpace = reserveTopOrbSpace,
                    onBack = { activeSubpage = null },
                    onTryPlugin = openMorphWithPrompt,
                    onReplayOnboarding = replayOnboarding,
                )
            } else {
                Crossfade(
                    targetState = selectedTab,
                    animationSpec = tween(durationMillis = 200),
                    label = "dockTabCrossfade",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = leftDockInset, end = rightDockInset),
                ) { tab ->
                    when (tab) {
                        DockTab.TODAY -> HomeScreen(
                            appGraph = appGraph,
                            reserveTopOrbSpace = tabReserveTopOrbSpace,
                            onNavigateToChat = openMorphWithPrompt,
                        )
                        DockTab.RADAR -> NewsRadarScreen(
                            appGraph = appGraph,
                            reserveTopOrbSpace = tabReserveTopOrbSpace,
                            onOpenAiPrompt = openMorphWithPrompt,
                        )
                        DockTab.MINE -> SettingsScreen(
                            appGraph = appGraph,
                            reserveTopOrbSpace = tabReserveTopOrbSpace,
                            onOpenSubpage = { activeSubpage = it },
                            onOpenAiPrompt = openMorphWithPrompt,
                        )
                    }
                }
            }
        }

        // 悬浮胶囊三核 Dock（支持底部居中/底右/竖直靠右/竖直靠左；二级详情页或AI浮窗时自动隐退）
        FloatingDockOverlay(
            visible = activeSubpage == null && !assistantOpen && !blockingIntroActive,
            selectedTab = selectedTab,
            dockLayout = uiPrefs.dockLayout,
            reserveCenterBuddySlot = !uiPrefs.orbTopSafeMode,
            onSelectTab = { tab ->
                activeSubpage = null
                selectedTab = tab
            },
            onCycleDockLayout = cycleDockLayout,
            onDockWidthChanged = { dockWidthPx = it },
            modifier = Modifier.fillMaxSize(),
        )

        // 「智友」自动取色防遮挡伴侣球（含后台完成后主动提醒气泡；片头/引导浮层开启时暂缓挂载以避免 TextureView 穿透）
        if (!blockingIntroActive) {
            AssistantBallOverlay(
                appGraph = appGraph,
                chatOpen = assistantOpen,
                dockLayout = uiPrefs.dockLayout,
                dockWidthPx = dockWidthPx,
                avoidMode = avoidMode,
                isListScrolling = isListScrolling,
                inSubpage = activeSubpage != null,
                pendingReminder = pendingReminder,
                containerSize = containerSize,
                onOrbCenterInWindow = { center -> orbCenterInWindow = center },
                onReminderTap = openMorphPlain,
                onTap = openMorphPlain,
            )
        }

        // 从伴侣球原位连续形变展开的顶部 3/4 悬浮AI窗口
        MorphAssistantWindow(
            appGraph = appGraph,
            visible = assistantOpen,
            initialPrompt = initialChatPrompt,
            promptNonce = promptNonce,
            autoSendInitial = autoSendInitial,
            orbCenterInWindow = orbCenterInWindow,
            containerSize = containerSize,
            enabledPluginCount = enabledPluginCount,
            totalPluginCount = allPlugins.size,
            predictiveBackProgress = if (assistantOpen) backProgress else 0f,
            predictiveSwipeFromRight = backSwipeFromRight,
            predictiveTouchDeltaY = backTouchDeltaY,
            onDismiss = { assistantOpen = false },
            onOpenPluginHub = {
                assistantOpen = false
                selectedTab = DockTab.MINE
                activeSubpage = MineSubpage.PLUGINS
            },
            onOpenLlmSettings = {
                assistantOpen = false
                selectedTab = DockTab.MINE
                activeSubpage = MineSubpage.LLM
            },
        )

        if (showOnboardingTutorial) {
            OnboardingTutorialOverlay(
                currentStep = onboardingStep,
                currentDockLayout = uiPrefs.dockLayout,
                onStepChange = { step -> onboardingStep = step.coerceIn(0, 2) },
                onSelectDockLayout = { mode -> appGraph.prefsStore.setDockLayout(mode) },
                onFinish = { finishOnboarding(false) },
                onFinishAndLoginCas = { finishOnboarding(true) },
            )
        }

        if (showIntroSplash) {
            FirstLaunchSplashOverlay(
                isFullIntro = splashIsFullIntro,
                onComplete = {
                    showIntroSplash = false
                    if (splashIsFullIntro) {
                        showOnboardingTutorial = true
                    }
                },
            )
        }

        if (showCasDialogAfterOnboarding) {
            CasLoginDialog(
                appGraph = appGraph,
                onDismiss = { showCasDialogAfterOnboarding = false },
                onLoginAndSyncSuccess = { summary ->
                    showCasDialogAfterOnboarding = false
                    Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                },
            )
        }
    }
}
