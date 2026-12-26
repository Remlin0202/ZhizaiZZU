package com.zzu.zhizai

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.util.Log
import com.zzu.zhizai.widget.WidgetUpdater
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.prefs.AppFeature
import com.zzu.zhizai.ui.assistant.AssistantBallOverlay
import com.zzu.zhizai.ui.assistant.MorphAssistantWindow
import com.zzu.zhizai.ui.assistant.OrbAvoidMode
import com.zzu.zhizai.ui.components.DockLayoutMode
import com.zzu.zhizai.ui.components.DockTab
import com.zzu.zhizai.ui.components.FloatingDockOverlay
import com.zzu.zhizai.ui.components.resolveVisibleDockTabs
import com.zzu.zhizai.ui.onboarding.DailySplashTransition
import com.zzu.zhizai.ui.onboarding.FirstLaunchSplashOverlay
import com.zzu.zhizai.ui.onboarding.ONBOARDING_STEP_COUNT
import com.zzu.zhizai.ui.onboarding.OnboardingTutorialOverlay
import com.zzu.zhizai.ui.screens.CasLoginDialog
import com.zzu.zhizai.ui.screens.HomeScreen
import com.zzu.zhizai.ui.screens.MineSubpage
import com.zzu.zhizai.ui.screens.MineSubpageHost
import com.zzu.zhizai.ui.screens.NewsRadarScreen
import com.zzu.zhizai.ui.screens.SettingsScreen
import com.zzu.zhizai.ui.theme.ZhizaiTheme
import kotlinx.coroutines.launch

internal data class PredictiveBackVisual(
    val scale: Float,
    val cornerRadius: Dp,
    val translationXFactor: Float,
    val translationY: Float,
    val alpha: Float,
    val pivotX: Float = 0.5f,
    val underlayScale: Float = 1f,
    val underlayTranslationXFactor: Float = 0f,
    val scrimAlpha: Float = 0f,
)

/** 清洗部分 OEM ROM 在预测性返回中可能下发的 NaN / 无限 / 越界进度值 */
internal fun sanitizePredictiveBackProgress(raw: Float, fallback: Float = 0f): Float {
    if (raw.isFinite() && raw >= 0f) return raw.coerceAtMost(1f)
    return if (fallback.isFinite()) fallback.coerceIn(0f, 1f) else 0f
}

/** 将 Android 14+/15/16 边缘返回进度映射为跟手缩放/圆角/位移及底层透出参数 */
internal fun computePredictiveBackVisual(
    progress: Float,
    swipeFromRight: Boolean,
    touchDeltaY: Float = 0f,
    isOverlay: Boolean = true,
): PredictiveBackVisual {
    val p = sanitizePredictiveBackProgress(progress, 0f)
    val safeDeltaY = if (touchDeltaY.isFinite()) touchDeltaY else 0f
    val minScale = if (isOverlay) 0.84f else 0.86f
    val maxCorner = 28f
    val dir = if (swipeFromRight) -1f else 1f
    val maxShiftFactor = if (isOverlay) 0.20f else 0.34f
    return PredictiveBackVisual(
        scale = 1f - (1f - minScale) * p,
        cornerRadius = (maxCorner * p).dp,
        translationXFactor = dir * maxShiftFactor * p,
        translationY = safeDeltaY.coerceIn(-48f, 48f) * p,
        alpha = 1f - 0.06f * p,
        pivotX = if (swipeFromRight) 0.25f else 0.75f,
        underlayScale = 0.94f + 0.06f * p,
        underlayTranslationXFactor = -dir * 0.08f * (1f - p),
        scrimAlpha = 0.18f * (1f - p),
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
        super.onCreate(savedInstanceState)
        handleWidgetIntent(intent)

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
        val data = intent?.data
        if (data != null && data.scheme == "zhizaizzu" && data.host == "dida") {
            val code = data.getQueryParameter("code")
            if (!code.isNullOrBlank()) {
                val appGraph = (application as ZhizaiApplication).appGraph
                lifecycleScope.launch {
                    val res = appGraph.didaSyncRepo.completePendingOAuthCallback(code)
                    val msg = res.fold(
                        onSuccess = { "滴答清单已连接：$it" },
                        onFailure = { "滴答清单授权失败：${it.localizedMessage ?: "请重试"}" },
                    )
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
            intent.data = null
            return
        }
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

    val radarEnabled = uiPrefs.isFeatureEnabled(AppFeature.RADAR)
    val assistantEnabled = uiPrefs.isFeatureEnabled(AppFeature.ASSISTANT)
    val todoEnabled = uiPrefs.isFeatureEnabled(AppFeature.TODO)
    val visibleDockTabs = remember(radarEnabled) { resolveVisibleDockTabs(radarEnabled) }

    var selectedTab by remember { mutableStateOf(DockTab.TODAY) }
    var activeSubpage by remember { mutableStateOf<MineSubpage?>(null) }
    var requestedHomeSegment by remember { mutableStateOf<Int?>(null) }
    var homeSegmentNonce by remember { mutableLongStateOf(0L) }

    var assistantOpen by remember { mutableStateOf(false) }

    LaunchedEffect(radarEnabled) {
        if (!radarEnabled && selectedTab == DockTab.RADAR) {
            selectedTab = DockTab.TODAY
        }
    }

    LaunchedEffect(assistantEnabled) {
        if (!assistantEnabled && assistantOpen) {
            assistantOpen = false
        }
    }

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
                    requestedHomeSegment = if (todoEnabled) 1 else 0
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

    var dockWidthPx by remember { mutableIntStateOf(0) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var orbCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    var orbSlotCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    var orbVisualSizePx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(assistantOpen) {
        appGraph.agentEngine.setWindowVisible(assistantOpen)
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

    // 统一单桥接 OnBackPressedCallback（对齐 Han1meViewer / Android 16 规范）：
    // 根页「今日」与每日 480ms 非阻塞片头期间保持 isEnabled = false，确保系统 Back-to-Home 原生动画不被拦截；
    // 仅在浮窗/二级页/非今日 Tab/全量片头与引导页启用，并清洗 OEM 可能下发的 NaN progress。
    val canInterceptBack = (showIntroSplash && splashIsFullIntro) ||
        showOnboardingTutorial ||
        assistantOpen ||
        activeSubpage != null ||
        selectedTab != DockTab.TODAY

    val latestShowIntroSplash by rememberUpdatedState(showIntroSplash)
    val latestSplashIsFullIntro by rememberUpdatedState(splashIsFullIntro)
    val latestShowOnboarding by rememberUpdatedState(showOnboardingTutorial)
    val latestOnboardingStep by rememberUpdatedState(onboardingStep)
    val latestAssistantOpen by rememberUpdatedState(assistantOpen)
    val latestActiveSubpage by rememberUpdatedState(activeSubpage)
    val latestSelectedTab by rememberUpdatedState(selectedTab)
    val latestPredictiveEnabled by rememberUpdatedState(uiPrefs.predictiveBackEnabled)
    val latestFinishOnboarding by rememberUpdatedState(finishOnboarding)

    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val backCallback = remember {
        object : OnBackPressedCallback(false) {
            private var lastGoodProgress = 0f
            private var anchorY: Float? = null

            private fun isPreviewableLayer(): Boolean =
                !(latestShowIntroSplash && latestSplashIsFullIntro) &&
                    !latestShowOnboarding &&
                    (latestAssistantOpen || latestActiveSubpage != null || latestSelectedTab != DockTab.TODAY)

            private fun resetGesture() {
                lastGoodProgress = 0f
                anchorY = null
                backProgress = 0f
                backTouchDeltaY = 0f
            }

            override fun handleOnBackStarted(backEvent: BackEventCompat) {
                anchorY = backEvent.touchY.takeIf { it.isFinite() }
                lastGoodProgress = 0f
                Log.d("PredictiveBack", "onBackStarted progress=${backEvent.progress} edge=${backEvent.swipeEdge}")
                if (latestPredictiveEnabled && isPreviewableLayer()) {
                    val p = sanitizePredictiveBackProgress(backEvent.progress, 0f)
                    lastGoodProgress = p
                    backSwipeFromRight = backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT
                    backProgress = p
                    backTouchDeltaY = 0f
                }
            }

            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                if (!latestPredictiveEnabled || !isPreviewableLayer()) return
                val p = sanitizePredictiveBackProgress(backEvent.progress, lastGoodProgress)
                lastGoodProgress = p
                backProgress = p
                backSwipeFromRight = backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT
                val safeTouchY = backEvent.touchY.takeIf { it.isFinite() }
                if (safeTouchY != null) {
                    val startY = anchorY ?: safeTouchY.also { anchorY = it }
                    val factor = if (latestAssistantOpen) 0.25f else 0.2f
                    backTouchDeltaY = (safeTouchY - startY) * factor
                }
            }

            override fun handleOnBackCancelled() {
                Log.d("PredictiveBack", "onBackCancelled")
                resetGesture()
            }

            override fun handleOnBackPressed() {
                resetGesture()
                when {
                    latestShowIntroSplash && latestSplashIsFullIntro -> {
                        showIntroSplash = false
                        showOnboardingTutorial = true
                    }
                    latestShowOnboarding -> {
                        if (latestOnboardingStep > 0) {
                            onboardingStep -= 1
                        } else {
                            latestFinishOnboarding(false)
                        }
                    }
                    latestAssistantOpen -> assistantOpen = false
                    latestActiveSubpage != null -> activeSubpage = null
                    latestSelectedTab != DockTab.TODAY -> selectedTab = DockTab.TODAY
                }
            }
        }
    }

    SideEffect {
        backCallback.isEnabled = canInterceptBack
    }

    DisposableEffect(backDispatcher, backCallback) {
        backDispatcher?.addCallback(backCallback)
        onDispose {
            backCallback.remove()
        }
    }

    val openMorphWithPrompt: (String) -> Unit = { prompt ->
        if (!uiPrefs.isFeatureEnabled(AppFeature.ASSISTANT)) {
            appGraph.prefsStore.setFeatureEnabled(AppFeature.ASSISTANT, true)
        }
        appGraph.agentEngine.consumePendingReminder()
        initialChatPrompt = prompt
        promptNonce += 1L
        autoSendInitial = true
        assistantOpen = true
    }

    val openMorphInCreativeMode: (String) -> Unit = { prompt ->
        appGraph.agentEngine.setCreativeMode(true)
        openMorphWithPrompt(prompt)
    }

    val openMorphPlain: () -> Unit = {
        if (assistantEnabled) {
            appGraph.agentEngine.consumePendingReminder()
            initialChatPrompt = null
            autoSendInitial = false
            assistantOpen = true
        }
    }

    val allPlugins by appGraph.pluginRegistry.pluginsFlow.collectAsStateWithLifecycle()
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
    val reserveTopOrbSpace = assistantEnabled && uiPrefs.orbTopSafeMode && !assistantOpen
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

    val effectiveBackProgress = if (uiPrefs.predictiveBackEnabled) backProgress else 0f
    val subpageBackProgress = if (!assistantOpen && activeSubpage != null) effectiveBackProgress else 0f
    val tabBackProgress = if (!assistantOpen && activeSubpage == null && selectedTab != DockTab.TODAY) effectiveBackProgress else 0f
    val subpageBackVisual = computePredictiveBackVisual(
        progress = subpageBackProgress,
        swipeFromRight = backSwipeFromRight,
        touchDeltaY = backTouchDeltaY,
        isOverlay = false,
    )
    val tabBackVisual = computePredictiveBackVisual(
        progress = tabBackProgress,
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
        // 当在「雷达/我的」一级页侧滑返回时，底层实时透出「今日」首页，实现真·预见式返回预览
        if (activeSubpage == null && selectedTab != DockTab.TODAY && tabBackProgress > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = tabBackVisual.underlayScale
                        scaleY = tabBackVisual.underlayScale
                        translationX = containerSize.width * tabBackVisual.underlayTranslationXFactor
                    },
            ) {
                HomeScreen(
                    appGraph = appGraph,
                    reserveTopOrbSpace = tabReserveTopOrbSpace,
                    requestedSegment = requestedHomeSegment,
                    segmentRequestNonce = homeSegmentNonce,
                    onNavigateToChat = openMorphWithPrompt,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = tabBackVisual.scrimAlpha)),
            )
        }

        // 主 Tab 页面层：始终挂载在底层，二级详情页侧滑返回时可真实透出底下的「我的」页
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (dailyIntroActive) {
                        alpha = dailySplashTransition.homeContentAlpha
                        scaleX = dailySplashTransition.homeContentScale
                        scaleY = dailySplashTransition.homeContentScale
                        translationY = dailySplashTransition.homeContentOffsetDp.dp.toPx()
                    } else if (subpageBackProgress > 0.001f) {
                        scaleX = subpageBackVisual.underlayScale
                        scaleY = subpageBackVisual.underlayScale
                        translationX = containerSize.width * subpageBackVisual.underlayTranslationXFactor
                    } else if (tabBackProgress > 0.001f) {
                        scaleX = tabBackVisual.scale
                        scaleY = tabBackVisual.scale
                        translationX = containerSize.width * tabBackVisual.translationXFactor
                        translationY = tabBackVisual.translationY
                        alpha = tabBackVisual.alpha
                        transformOrigin = TransformOrigin(tabBackVisual.pivotX, 0.5f)
                        shadowElevation = 18.dp.toPx() * tabBackProgress
                    }
                }
                .clip(
                    if (tabBackProgress > 0.001f) {
                        RoundedCornerShape(tabBackVisual.cornerRadius)
                    } else {
                        RoundedCornerShape(0.dp)
                    },
                ),
        ) {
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

        // 二级详情页层：叠于主 Tab 之上，侧滑返回时卡片跟随手指缩放位移并显露底层「我的」
        val currentSubpage = activeSubpage
        if (currentSubpage != null) {
            if (subpageBackProgress > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = subpageBackVisual.scrimAlpha)),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (subpageBackProgress > 0.001f) {
                            scaleX = subpageBackVisual.scale
                            scaleY = subpageBackVisual.scale
                            translationX = containerSize.width * subpageBackVisual.translationXFactor
                            translationY = subpageBackVisual.translationY
                            alpha = subpageBackVisual.alpha
                            transformOrigin = TransformOrigin(subpageBackVisual.pivotX, 0.5f)
                            shadowElevation = 20.dp.toPx() * subpageBackProgress
                        }
                    }
                    .clip(
                        if (subpageBackProgress > 0.001f) {
                            RoundedCornerShape(subpageBackVisual.cornerRadius)
                        } else {
                            RoundedCornerShape(0.dp)
                        },
                    ),
            ) {
                MineSubpageHost(
                    appGraph = appGraph,
                    subpage = currentSubpage,
                    reserveTopOrbSpace = reserveTopOrbSpace,
                    onBack = { activeSubpage = null },
                    onTryPlugin = openMorphWithPrompt,
                    onLaunchCreativeMode = openMorphInCreativeMode,
                    onReplayOnboarding = replayOnboarding,
                )
            }
        }

        // 悬浮胶囊 Dock（支持按需隐藏雷达页与四向单手停靠）
        FloatingDockOverlay(
            visible = activeSubpage == null && !assistantOpen && !showOnboardingTutorial && (!showIntroSplash || dailyIntroActive),
            selectedTab = selectedTab,
            dockLayout = uiPrefs.dockLayout,
            reserveCenterBuddySlot = assistantEnabled && !uiPrefs.orbTopSafeMode,
            visibleTabs = visibleDockTabs,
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
        if (assistantEnabled) {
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
                predictiveBackProgress = if (assistantOpen) effectiveBackProgress else 0f,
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
        }

        // 「智友」伴侣球：绘制于对话浮窗之上，打开时保持 Rive 动画飞入左上角头像槽位
        val mountAssistantBall = assistantEnabled && !showOnboardingTutorial && (!showIntroSplash || dailyIntroActive)
        if (mountAssistantBall) {
            AssistantBallOverlay(
                appGraph = appGraph,
                chatOpen = assistantOpen,
                dockLayout = uiPrefs.dockLayout,
                dockWidthPx = dockWidthPx,
                avoidMode = avoidMode,
                isListScrolling = false,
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
                disabledFeatures = uiPrefs.disabledFeatures,
                onToggleFeature = { feature, enabled ->
                    appGraph.prefsStore.setFeatureEnabled(feature, enabled)
                },
                onStepChange = { step -> onboardingStep = step.coerceIn(0, ONBOARDING_STEP_COUNT - 1) },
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
