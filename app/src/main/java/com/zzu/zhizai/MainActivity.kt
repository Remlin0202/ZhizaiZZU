package com.zzu.zhizai

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import com.zzu.zhizai.widget.WidgetUpdater
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import com.zzu.zhizai.ui.onboarding.DailySplashTransition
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

/**
 * 进程级冷启动标记：仅在应用进程真正冷启动的首次进入播放片头动画；
 * 返回桌面后再次点开、通知回跳或配置变更（进程仍在后台）不重复播放片头，避免阻塞操作。
 */
internal object ProcessLaunchState {
    @Volatile
    private var coldSplashConsumed = false

    fun consumeColdLaunchSplash(): Boolean {
        if (coldSplashConsumed) return false
        coldSplashConsumed = true
        return true
    }

    fun resetForTest() {
        coldSplashConsumed = false
    }
}

class MainActivity : ComponentActivity() {

    private var pendingWidgetDest by mutableStateOf<String?>(null)
    private var widgetDestNonce by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleWidgetIntent(intent)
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
            LaunchedEffect(uiPrefs.dynamicColorEnabled) {
                appGraph.notifyWidgetsUpdated()
            }
            ZhizaiTheme(dynamicColor = uiPrefs.dynamicColorEnabled) {
                MainAppScaffold(
                    appGraph = appGraph,
                    widgetDest = pendingWidgetDest,
                    widgetDestNonce = widgetDestNonce,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
    }

    private fun handleWidgetIntent(intent: Intent?) {
        val dest = intent?.getStringExtra(WidgetUpdater.EXTRA_DEST)?.takeIf { it.isNotBlank() } ?: return
        pendingWidgetDest = dest
        widgetDestNonce += 1L
        intent.removeExtra(WidgetUpdater.EXTRA_DEST)
    }
}

@Composable
fun MainAppScaffold(
    appGraph: AppGraph,
    widgetDest: String? = null,
    widgetDestNonce: Long = 0L,
) {
    val scheme = MaterialTheme.colorScheme
    val uiPrefs by appGraph.prefsStore.uiPrefsFlow.collectAsStateWithLifecycle()
    val pendingReminder by appGraph.agentEngine.pendingReminder.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(DockTab.TODAY) }
    var activeSubpage by remember { mutableStateOf<MineSubpage?>(null) }
    var requestedHomeSegment by remember { mutableStateOf<Int?>(null) }
    var homeSegmentNonce by remember { mutableLongStateOf(0L) }

    var assistantOpen by remember { mutableStateOf(false) }

    LaunchedEffect(widgetDestNonce) {
        if (widgetDestNonce > 0L && !widgetDest.isNullOrBlank()) {
            assistantOpen = false
            activeSubpage = null
            when (widgetDest) {
                WidgetUpdater.DEST_TODAY -> {
                    selectedTab = DockTab.TODAY
                    requestedHomeSegment = 0
                    homeSegmentNonce += 1L
                }
                WidgetUpdater.DEST_TODO -> {
                    selectedTab = DockTab.TODAY
                    requestedHomeSegment = 1
                    homeSegmentNonce += 1L
                }
                WidgetUpdater.DEST_SCHEDULE -> {
                    selectedTab = DockTab.TODAY
                    requestedHomeSegment = 2
                    homeSegmentNonce += 1L
                }
                WidgetUpdater.DEST_ENERGY,
                WidgetUpdater.DEST_CARD -> {
                    selectedTab = DockTab.MINE
                }
            }
        }
    }
    var initialChatPrompt by remember { mutableStateOf<String?>(null) }
    var promptNonce by remember { mutableLongStateOf(0L) }
    var autoSendInitial by remember { mutableStateOf(false) }

    val initialOnboardingCompleted = remember(appGraph) { uiPrefs.onboardingCompleted }
    val coldLaunchSplash = remember { ProcessLaunchState.consumeColdLaunchSplash() }
    var showIntroSplash by remember { mutableStateOf(coldLaunchSplash) }
    var splashIsFullIntro by remember { mutableStateOf(!initialOnboardingCompleted) }
    var showOnboardingTutorial by remember { mutableStateOf(!initialOnboardingCompleted && !coldLaunchSplash) }
    var onboardingStep by remember { mutableIntStateOf(0) }
    var showCasDialogAfterOnboarding by remember { mutableStateOf(false) }
    var dailySplashTransition by remember(splashIsFullIntro, showIntroSplash) {
        mutableStateOf(
            if (showIntroSplash && !splashIsFullIntro) {
                DailySplashTransition.Initial
            } else {
                DailySplashTransition.Settled
            },
        )
    }
    val dailyIntroActive = showIntroSplash && !splashIsFullIntro
    val blockingIntroActive = (showIntroSplash && splashIsFullIntro) || showOnboardingTutorial ||
        (dailyIntroActive && dailySplashTransition.backdropAlpha > 0.45f)

    var dockWidthPx by remember { mutableIntStateOf(0) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var orbCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    var orbSlotCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    var orbVisualSizePx by remember { mutableFloatStateOf(0f) }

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
        targetValue = if (activeSubpage == null && uiPrefs.dockLayout == DockLayoutMode.LEFT_VERTICAL) 58.dp else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "leftDockInset",
    )
    val rightDockInset by animateDpAsState(
        targetValue = if (activeSubpage == null && uiPrefs.dockLayout == DockLayoutMode.RIGHT_VERTICAL) 58.dp else 0.dp,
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
                    if (dailyIntroActive) {
                        alpha = dailySplashTransition.homeContentAlpha
                        scaleX = dailySplashTransition.homeContentScale
                        scaleY = dailySplashTransition.homeContentScale
                        translationY = dailySplashTransition.homeContentOffsetDp.dp.toPx()
                    } else if (!assistantOpen && backProgress > 0.001f) {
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
                            requestedSegment = requestedHomeSegment,
                            segmentRequestNonce = homeSegmentNonce,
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

        // 悬浮胶囊三核 Dock（支持底部居中/底右/竖直靠右/竖直靠左；日常二次启动随幕布透出渐入）
        FloatingDockOverlay(
            visible = activeSubpage == null && !assistantOpen && !showOnboardingTutorial && (!showIntroSplash || dailyIntroActive),
            selectedTab = selectedTab,
            dockLayout = uiPrefs.dockLayout,
            reserveCenterBuddySlot = !uiPrefs.orbTopSafeMode,
            onSelectTab = { tab ->
                activeSubpage = null
                selectedTab = tab
            },
            onCycleDockLayout = cycleDockLayout,
            onDockWidthChanged = { dockWidthPx = it },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (dailyIntroActive) {
                        alpha = dailySplashTransition.dockAlpha
                    }
                },
        )

        // 从伴侣球唤起的顶部 3/4 悬浮AI窗口（置于小球底层，飞行期间小球始终在其之上平滑归位左上角）
        MorphAssistantWindow(
            appGraph = appGraph,
            visible = assistantOpen,
            initialPrompt = initialChatPrompt,
            promptNonce = promptNonce,
            autoSendInitial = autoSendInitial,
            orbCenterInWindow = orbCenterInWindow,
            orbVisualSizePx = orbVisualSizePx,
            containerSize = containerSize,
            enabledPluginCount = enabledPluginCount,
            totalPluginCount = allPlugins.size,
            predictiveBackProgress = if (assistantOpen) backProgress else 0f,
            predictiveSwipeFromRight = backSwipeFromRight,
            predictiveTouchDeltaY = backTouchDeltaY,
            onOrbSlotCenterInWindow = { slot -> orbSlotCenterInWindow = slot },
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

        // 「智友」伴侣球：绘制于对话浮窗之上，打开时保持 Rive 动画飞入左上角头像槽位
        val mountAssistantBall = !showOnboardingTutorial && (!showIntroSplash || dailyIntroActive)
        if (mountAssistantBall) {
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
                externalVisibilityAlpha = if (dailyIntroActive) dailySplashTransition.targetOrbAlpha else 1f,
                skipAppearAnimation = !splashIsFullIntro,
                chatSlotCenterInWindow = orbSlotCenterInWindow,
                onOrbCenterInWindow = { center -> orbCenterInWindow = center },
                onOrbVisualSizePx = { sizePx -> orbVisualSizePx = sizePx },
                onReminderTap = openMorphPlain,
                onTap = openMorphPlain,
            )
        }

        AnimatedVisibility(
            visible = showOnboardingTutorial,
            enter = fadeIn(tween(160)) + scaleIn(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
                initialScale = 0.97f,
            ),
            exit = fadeOut(tween(220, easing = FastOutSlowInEasing)),
            label = "onboardingTutorialVisibility",
        ) {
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
                targetOrbCenterInWindow = orbCenterInWindow,
                targetOrbSizePx = orbVisualSizePx,
                onDailyTransitionUpdate = { transition ->
                    dailySplashTransition = transition
                },
                onBeginExitToOnboarding = {
                    if (splashIsFullIntro) {
                        showOnboardingTutorial = true
                    }
                },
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
