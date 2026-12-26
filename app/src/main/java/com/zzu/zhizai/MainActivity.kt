package com.zzu.zhizai

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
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
import com.zzu.zhizai.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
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

/** 当 OEM（如 Flyme 12）的 BackEvent.progress 始终返回 0.0 时，用 touchX 位移回退估算跟手进度 */
internal fun computeTouchXFallbackProgress(
    touchX: Float,
    anchorX: Float?,
    containerWidthPx: Int,
    swipeFromRight: Boolean,
): Float {
    if (!touchX.isFinite() || anchorX == null || !anchorX.isFinite() || containerWidthPx <= 0) return 0f
    val delta = if (swipeFromRight) anchorX - touchX else touchX - anchorX
    if (delta <= 0f) return 0f
    val span = (containerWidthPx * 0.45f).coerceAtLeast(180f)
    return (delta / span).coerceIn(0f, 1f)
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

private sealed interface MainRoute {
    data object RootTabs : MainRoute
    data class Subpage(val subpage: MineSubpage) : MainRoute
}

class MainActivity : AppCompatActivity() {

    private var pendingWidgetDest by mutableStateOf<String?>(null)
    private var widgetDestNonce by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // 主动触发 navigationEventDispatcher 初始化，确保 OnBackInvokedDefaultInput 及时注册
        navigationEventDispatcher
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        handleWidgetIntent(intent)

        val appGraph = (application as ZhizaiApplication).appGraph

        setContent {
            val dynamicColorEnabled by remember(appGraph) {
                appGraph.prefsStore.uiPrefsFlow
                    .map { it.dynamicColorEnabled }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = appGraph.prefsStore.uiPrefsFlow.value.dynamicColorEnabled)
            LaunchedEffect(dynamicColorEnabled) {
                appGraph.notifyWidgetsUpdated()
            }
            ZhizaiTheme(dynamicColor = dynamicColorEnabled) {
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
    val prefsStore = appGraph.prefsStore
    val initialPrefs = remember(appGraph) { prefsStore.uiPrefsFlow.value }
    val radarEnabled by remember(appGraph) {
        prefsStore.uiPrefsFlow.map { it.isFeatureEnabled(AppFeature.RADAR) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialPrefs.isFeatureEnabled(AppFeature.RADAR))
    val assistantEnabled by remember(appGraph) {
        prefsStore.uiPrefsFlow.map { it.isFeatureEnabled(AppFeature.ASSISTANT) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialPrefs.isFeatureEnabled(AppFeature.ASSISTANT))
    val todoEnabled by remember(appGraph) {
        prefsStore.uiPrefsFlow.map { it.isFeatureEnabled(AppFeature.TODO) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialPrefs.isFeatureEnabled(AppFeature.TODO))
    val dockLayout by remember(appGraph) {
        prefsStore.uiPrefsFlow.map { it.dockLayout }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialPrefs.dockLayout)
    val orbTopSafeMode by remember(appGraph) {
        prefsStore.uiPrefsFlow.map { it.orbTopSafeMode }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialPrefs.orbTopSafeMode)
    val predictiveBackEnabled by remember(appGraph) {
        prefsStore.uiPrefsFlow.map { it.predictiveBackEnabled }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialPrefs.predictiveBackEnabled)
    val pendingReminder by appGraph.agentEngine.pendingReminder.collectAsStateWithLifecycle()

    val visibleDockTabs = remember(radarEnabled) { resolveVisibleDockTabs(radarEnabled) }

    var selectedTab by remember { mutableStateOf(DockTab.TODAY) }
    val visitedTabs = remember { mutableStateListOf(DockTab.TODAY) }
    LaunchedEffect(selectedTab) {
        if (selectedTab !in visitedTabs) {
            visitedTabs.add(selectedTab)
        }
    }
    val navBackStack = remember { mutableStateListOf<MainRoute>(MainRoute.RootTabs) }
    val activeSubpage = (navBackStack.lastOrNull() as? MainRoute.Subpage)?.subpage
    val openSubpage: (MineSubpage) -> Unit = { subpage ->
        val top = navBackStack.lastOrNull()
        if (top is MainRoute.Subpage) {
            if (top.subpage != subpage) {
                navBackStack[navBackStack.lastIndex] = MainRoute.Subpage(subpage)
            }
        } else {
            navBackStack.add(MainRoute.Subpage(subpage))
        }
    }
    val popToRootTabs: () -> Unit = {
        while (navBackStack.size > 1) {
            navBackStack.removeAt(navBackStack.lastIndex)
        }
    }
    val popOneSubpage: () -> Unit = {
        if (navBackStack.size > 1) {
            navBackStack.removeAt(navBackStack.lastIndex)
        }
    }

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
            popToRootTabs()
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

    val initialOnboardingCompleted = remember(appGraph) { initialPrefs.onboardingCompleted }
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

    // 非 NavDisplay 层（浮窗/引导/非今日 Tab）的预测性返回：
    // 二级页在栈上时（navBackStack.size > 1）完全交给 NavDisplay 处理；
    // 根页「今日」且无浮层时全部禁用，确保系统原生 Back-to-Home 回调完整生效。
    val canInterceptRootBack = (showIntroSplash && splashIsFullIntro) ||
        showOnboardingTutorial ||
        assistantOpen ||
        selectedTab != DockTab.TODAY

    val latestShowIntroSplash by rememberUpdatedState(showIntroSplash)
    val latestSplashIsFullIntro by rememberUpdatedState(splashIsFullIntro)
    val latestShowOnboarding by rememberUpdatedState(showOnboardingTutorial)
    val latestOnboardingStep by rememberUpdatedState(onboardingStep)
    val latestAssistantOpen by rememberUpdatedState(assistantOpen)
    val latestSelectedTab by rememberUpdatedState(selectedTab)
    val latestPredictiveEnabled by rememberUpdatedState(predictiveBackEnabled)
    val latestFinishOnboarding by rememberUpdatedState(finishOnboarding)

    PredictiveBackHandler(enabled = navBackStack.size == 1 && canInterceptRootBack) { progressFlow ->
        val previewable = !(latestShowIntroSplash && latestSplashIsFullIntro) &&
            !latestShowOnboarding &&
            (latestAssistantOpen || latestSelectedTab != DockTab.TODAY)
        var anchorY: Float? = null
        var lastGoodProgress = 0f
        try {
            progressFlow.collect { backEvent ->
                val p = sanitizePredictiveBackProgress(backEvent.progress, lastGoodProgress)
                lastGoodProgress = p
                if (latestPredictiveEnabled && previewable) {
                    backProgress = p
                    backSwipeFromRight = backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT
                    val safeY = backEvent.touchY.takeIf { it.isFinite() }
                    if (safeY != null) {
                        val startY = anchorY ?: safeY.also { anchorY = it }
                        val factor = if (latestAssistantOpen) 0.25f else 0.2f
                        backTouchDeltaY = (safeY - startY) * factor
                    }
                }
            }
            backProgress = 0f
            backTouchDeltaY = 0f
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
                latestSelectedTab != DockTab.TODAY -> selectedTab = DockTab.TODAY
            }
        } catch (_: CancellationException) {
            backProgress = 0f
            backTouchDeltaY = 0f
        }
    }

    val openMorphWithPrompt: (String) -> Unit = { prompt ->
        if (!prefsStore.uiPrefsFlow.value.isFeatureEnabled(AppFeature.ASSISTANT)) {
            prefsStore.setFeatureEnabled(AppFeature.ASSISTANT, true)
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

    val allPlugins by remember(appGraph, assistantOpen) {
        if (assistantOpen) appGraph.pluginRegistry.pluginsFlow else emptyFlow()
    }.collectAsStateWithLifecycle(initialValue = appGraph.pluginRegistry.pluginsFlow.value)
    val disabledPluginIds by remember(appGraph, assistantOpen) {
        if (assistantOpen) {
            prefsStore.uiPrefsFlow.map { it.disabledPluginIds }.distinctUntilChanged()
        } else {
            emptyFlow()
        }
    }.collectAsStateWithLifecycle(initialValue = prefsStore.uiPrefsFlow.value.disabledPluginIds)
    val enabledPluginCount = allPlugins.count { it.id !in disabledPluginIds }

    val context = LocalContext.current
    val cycleDockLayout: () -> Unit = {
        val next = dockLayout.nextMode()
        prefsStore.setDockLayout(next)
        Toast.makeText(context, "导航栏：${next.label}", Toast.LENGTH_SHORT).show()
    }

    val avoidMode = if (orbTopSafeMode) {
        OrbAvoidMode.TOP_SAFE_DOCK
    } else {
        OrbAvoidMode.SMART_DOCK_BUDDY
    }
    val reserveTopOrbSpace = assistantEnabled && orbTopSafeMode && !assistantOpen
    val tabReserveTopOrbSpace = reserveTopOrbSpace && dockLayout != DockLayoutMode.RIGHT_VERTICAL
    val leftDockInset by animateDpAsState(
        targetValue = if (activeSubpage == null && dockLayout == DockLayoutMode.LEFT_VERTICAL) 58.dp else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "leftDockInset",
    )
    val rightDockInset by animateDpAsState(
        targetValue = if (activeSubpage == null && dockLayout == DockLayoutMode.RIGHT_VERTICAL) 58.dp else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "rightDockInset",
    )

    val effectiveBackProgress = if (predictiveBackEnabled) backProgress else 0f
    val tabBackProgress = if (!assistantOpen && activeSubpage == null && selectedTab != DockTab.TODAY) effectiveBackProgress else 0f
    val tabBackVisual = computePredictiveBackVisual(
        progress = tabBackProgress,
        swipeFromRight = backSwipeFromRight,
        touchDeltaY = backTouchDeltaY,
        isOverlay = false,
    )

    // Navigation 3 1.2.2 的 rememberDecoratedNavEntries 会缓存 entry，动态参数统一通过 State 引用透传
    val selectedTabState = rememberUpdatedState(selectedTab)
    val tabReserveTopOrbSpaceState = rememberUpdatedState(tabReserveTopOrbSpace)
    val leftDockInsetState = rememberUpdatedState(leftDockInset)
    val rightDockInsetState = rememberUpdatedState(rightDockInset)
    val dailyIntroActiveState = rememberUpdatedState(dailyIntroActive)
    val dailySplashTransitionState = rememberUpdatedState(dailySplashTransition)
    val tabBackProgressState = rememberUpdatedState(tabBackProgress)
    val tabBackVisualState = rememberUpdatedState(tabBackVisual)
    val requestedHomeSegmentState = rememberUpdatedState(requestedHomeSegment)
    val homeSegmentNonceState = rememberUpdatedState(homeSegmentNonce)
    val reserveTopOrbSpaceState = rememberUpdatedState(reserveTopOrbSpace)
    val activeSubpageState = rememberUpdatedState(activeSubpage)
    val predictiveBackEnabledState = rememberUpdatedState(predictiveBackEnabled)
    val openSubpageState = rememberUpdatedState(openSubpage)
    val popOneSubpageState = rememberUpdatedState(popOneSubpage)
    val openMorphWithPromptState = rememberUpdatedState(openMorphWithPrompt)
    val openMorphInCreativeModeState = rememberUpdatedState(openMorphInCreativeMode)
    val replayOnboardingState = rememberUpdatedState(replayOnboarding)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .onSizeChanged { containerSize = it },
    ) {
        NavDisplay(
            backStack = navBackStack,
            onBack = { popOneSubpageState.value() },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
            ),
            transitionSpec = {
                (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it } +
                    fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -(it * 0.18f).toInt() } +
                        fadeOut(tween(180)))
            },
            popTransitionSpec = {
                (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -(it * 0.18f).toInt() } +
                    fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it } +
                        fadeOut(tween(200)))
            },
            predictivePopTransitionSpec = { _ ->
                if (predictiveBackEnabledState.value) {
                    (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { -(it * 0.22f).toInt() } +
                        fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                            scaleOut(tween(280, easing = FastOutSlowInEasing), targetScale = 0.88f) +
                            fadeOut(tween(260)))
                } else {
                    ContentTransform(EnterTransition.None, ExitTransition.None)
                }
            },
            entryProvider = entryProvider {
                entry<MainRoute.RootTabs> {
                    val curTab = selectedTabState.value
                    val curTabReserve = tabReserveTopOrbSpaceState.value
                    val curTabBackP = tabBackProgressState.value
                    val curTabBackV = tabBackVisualState.value
                    val curDailyActive = dailyIntroActiveState.value
                    val curDaily = dailySplashTransitionState.value

                    Box(modifier = Modifier.fillMaxSize()) {
                        if (activeSubpageState.value == null && curTab != DockTab.TODAY && curTabBackP > 0.001f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = curTabBackV.underlayScale
                                        scaleY = curTabBackV.underlayScale
                                        translationX = containerSize.width * curTabBackV.underlayTranslationXFactor
                                    },
                            ) {
                                HomeScreen(
                                    appGraph = appGraph,
                                    reserveTopOrbSpace = curTabReserve,
                                    requestedSegment = requestedHomeSegmentState.value,
                                    segmentRequestNonce = homeSegmentNonceState.value,
                                    onNavigateToChat = openMorphWithPromptState.value,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = curTabBackV.scrimAlpha)),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (curDailyActive) {
                                        alpha = curDaily.homeContentAlpha
                                        scaleX = curDaily.homeContentScale
                                        scaleY = curDaily.homeContentScale
                                        translationY = curDaily.homeContentOffsetDp.dp.toPx()
                                    } else if (curTabBackP > 0.001f) {
                                        scaleX = curTabBackV.scale
                                        scaleY = curTabBackV.scale
                                        translationX = containerSize.width * curTabBackV.translationXFactor
                                        translationY = curTabBackV.translationY
                                        alpha = curTabBackV.alpha
                                        transformOrigin = TransformOrigin(curTabBackV.pivotX, 0.5f)
                                        shadowElevation = 18.dp.toPx() * curTabBackP
                                    } else {
                                        alpha = 1f
                                    }
                                }
                                .clip(
                                    if (curTabBackP > 0.001f) {
                                        RoundedCornerShape(curTabBackV.cornerRadius)
                                    } else {
                                        RoundedCornerShape(0.dp)
                                    },
                                ),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        start = leftDockInsetState.value,
                                        end = rightDockInsetState.value,
                                    ),
                            ) {
                                // 保留已访问 Tab 的组合状态与列表滚动位置，隐藏 Tab 零测量/零绘制/零点击拦截，彻底消除切回「今日」的冷重建掉帧
                                visitedTabs.forEach { tab ->
                                    val isSelected = tab == curTab
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .layout { measurable, constraints ->
                                                if (!isSelected) {
                                                    layout(0, 0) {}
                                                } else {
                                                    val placeable = measurable.measure(constraints)
                                                    layout(placeable.width, placeable.height) {
                                                        placeable.place(0, 0)
                                                    }
                                                }
                                            },
                                    ) {
                                        when (tab) {
                                            DockTab.TODAY -> HomeScreen(
                                                appGraph = appGraph,
                                                reserveTopOrbSpace = curTabReserve,
                                                requestedSegment = requestedHomeSegmentState.value,
                                                segmentRequestNonce = homeSegmentNonceState.value,
                                                onNavigateToChat = openMorphWithPromptState.value,
                                            )
                                            DockTab.RADAR -> NewsRadarScreen(
                                                appGraph = appGraph,
                                                reserveTopOrbSpace = curTabReserve,
                                                onOpenAiPrompt = openMorphWithPromptState.value,
                                            )
                                            DockTab.MINE -> SettingsScreen(
                                                appGraph = appGraph,
                                                reserveTopOrbSpace = curTabReserve,
                                                isOccluded = (curTab != DockTab.MINE) || activeSubpageState.value != null,
                                                onOpenSubpage = { openSubpageState.value(it) },
                                                onOpenAiPrompt = openMorphWithPromptState.value,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                entry<MainRoute.Subpage> { route ->
                    MineSubpageHost(
                        appGraph = appGraph,
                        subpage = route.subpage,
                        reserveTopOrbSpace = reserveTopOrbSpaceState.value,
                        onBack = { popOneSubpageState.value() },
                        onTryPlugin = openMorphWithPromptState.value,
                        onLaunchCreativeMode = openMorphInCreativeModeState.value,
                        onReplayOnboarding = replayOnboardingState.value,
                    )
                }
            },
        )

        // 悬浮胶囊 Dock（支持按需隐藏雷达页与四向单手停靠）
        FloatingDockOverlay(
            visible = activeSubpage == null && !assistantOpen && !showOnboardingTutorial && (!showIntroSplash || dailyIntroActive),
            selectedTab = selectedTab,
            dockLayout = dockLayout,
            reserveCenterBuddySlot = assistantEnabled && !orbTopSafeMode,
            visibleTabs = visibleDockTabs,
            onSelectTab = { tab ->
                popToRootTabs()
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
                    openSubpage(MineSubpage.PLUGINS)
                },
                onOpenLlmSettings = {
                    assistantOpen = false
                    selectedTab = DockTab.MINE
                    openSubpage(MineSubpage.LLM)
                },
            )
        }

        // 「智友」伴侣球：在「功能模块开关」页内暂时关闭时保持挂载但隐藏，避免 RiveAnimationView 销毁重建造成 ~400ms 卡顿
        val keepOrbMountedForToggle = activeSubpage == MineSubpage.FEATURES
        val mountAssistantBall = (assistantEnabled || keepOrbMountedForToggle) &&
            !showOnboardingTutorial &&
            (!showIntroSplash || dailyIntroActive)
        if (mountAssistantBall) {
            AssistantBallOverlay(
                appGraph = appGraph,
                chatOpen = assistantOpen,
                dockLayout = dockLayout,
                dockWidthPx = dockWidthPx,
                avoidMode = avoidMode,
                isListScrolling = false,
                inSubpage = activeSubpage != null,
                pendingReminder = pendingReminder,
                containerSize = containerSize,
                externalVisibilityAlpha = when {
                    !assistantEnabled -> 0f
                    dailyIntroActive -> dailySplashTransition.targetOrbAlpha
                    else -> 1f
                },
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
            val onboardingDisabledFeatures by remember(appGraph) {
                prefsStore.uiPrefsFlow.map { it.disabledFeatures }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = prefsStore.uiPrefsFlow.value.disabledFeatures)
            OnboardingTutorialOverlay(
                currentStep = onboardingStep,
                currentDockLayout = dockLayout,
                disabledFeatures = onboardingDisabledFeatures,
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
