package com.zzu.zhizai

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.zzu.zhizai.core.agent.AgentEngine
import com.zzu.zhizai.core.agent.LlmClient
import com.zzu.zhizai.core.plugin.CampusPlugin
import com.zzu.zhizai.core.plugin.PluginRegistry
import com.zzu.zhizai.core.plugin.PluginResult
import com.zzu.zhizai.data.model.UserProfile
import com.zzu.zhizai.data.prefs.AppFeature
import com.zzu.zhizai.data.prefs.UiPrefs
import com.zzu.zhizai.ui.assistant.BallMood
import com.zzu.zhizai.ui.assistant.OrbAvoidMode
import com.zzu.zhizai.ui.components.DockLayoutMode
import com.zzu.zhizai.ui.components.DockTab
import com.zzu.zhizai.ui.components.resolveVisibleDockTabs
import com.zzu.zhizai.ui.screens.resolveVisibleHomeSegments
import com.zzu.zhizai.ui.assistant.clampedDragOffset
import com.zzu.zhizai.ui.assistant.computeBallBottomGap
import com.zzu.zhizai.ui.assistant.computeBallScale
import com.zzu.zhizai.ui.assistant.computeMorphWindowGeometry
import com.zzu.zhizai.ui.assistant.computeTransformedSlotCenter
import com.zzu.zhizai.ui.assistant.computeOrbPlacement
import com.zzu.zhizai.ui.assistant.cubicEaseInOut
import com.zzu.zhizai.ui.assistant.resolveTapMood
import com.zzu.zhizai.ui.assistant.sampleSwayOffsetRatio
import com.zzu.zhizai.ui.assistant.snapHorizontalEdgeOffset
import com.zzu.zhizai.ui.onboarding.ONBOARDING_STEP_COUNT
import com.zzu.zhizai.ui.onboarding.computeDailySplashTransition
import com.zzu.zhizai.ui.onboarding.computeSplashChoreography
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantBallAndAgentStateTest {

    @Test
    fun `ball bottom gap and scale prevent overlapping navigation and chat send button`() {
        assertEquals(92.dp, computeBallBottomGap(chatOverlayOpen = false, inChatTab = false, imeVisible = false))
        assertEquals(200.dp, computeBallBottomGap(chatOverlayOpen = false, inChatTab = true, imeVisible = false))
        assertEquals(128.dp, computeBallBottomGap(chatOverlayOpen = false, inChatTab = true, imeVisible = true))
        assertEquals(128.dp, computeBallBottomGap(chatOverlayOpen = true, inChatTab = false, imeVisible = false))
        assertEquals(128.dp, computeBallBottomGap(chatOverlayOpen = true, inChatTab = true, imeVisible = true))

        assertEquals(1f, computeBallScale(chatOverlayOpen = false, inChatTab = false), 0.001f)
        assertEquals(0.72f, computeBallScale(chatOverlayOpen = true, inChatTab = false), 0.001f)
        assertEquals(0.72f, computeBallScale(chatOverlayOpen = false, inChatTab = true), 0.001f)
    }

    @Test
    fun `clampedDragOffset and sampleSwayOffsetRatio obey safe bounds and envelopes`() {
        assertEquals(
            Offset(-300f, -500f),
            clampedDragOffset(Offset(-450f, -900f), maxDragX = -300f, maxDragY = -500f),
        )
        assertEquals(
            Offset(0f, 0f),
            clampedDragOffset(Offset(40f, 90f), maxDragX = -300f, maxDragY = -500f),
        )
        assertEquals(
            Offset(0f, 0f),
            clampedDragOffset(Offset(-20f, -30f), maxDragX = 0f, maxDragY = 0f),
        )

        assertEquals(Offset.Zero, sampleSwayOffsetRatio(BallMood.IDLE, 0.5f))
        assertEquals(Offset.Zero, sampleSwayOffsetRatio(BallMood.CLICK, 0f))
        assertEquals(Offset.Zero, sampleSwayOffsetRatio(BallMood.CLICK, 1f))

        val lookMid = sampleSwayOffsetRatio(BallMood.LOOK_AROUND, 0.5f)
        assertTrue(lookMid.x > 0.03f)
        assertTrue(lookMid.y < -0.01f)

        assertEquals(
            Offset(-300f, -220f),
            snapHorizontalEdgeOffset(Offset(-210f, -220f), maxDragX = -300f, maxDragY = -500f),
        )
        assertEquals(
            Offset(0f, -220f),
            snapHorizontalEdgeOffset(Offset(-80f, -220f), maxDragX = -300f, maxDragY = -500f),
        )
    }

    @Test
    fun `predictive back visual maps gesture progress and edge direction cleanly`() {
        val rest = computePredictiveBackVisual(progress = 0f, swipeFromRight = false)
        assertEquals(1f, rest.scale, 0.001f)
        assertEquals(0.dp, rest.cornerRadius)
        assertEquals(0f, rest.translationXFactor, 0.001f)
        assertEquals(0.94f, rest.underlayScale, 0.001f)
        assertEquals(0.18f, rest.scrimAlpha, 0.001f)

        val midLeft = computePredictiveBackVisual(progress = 0.5f, swipeFromRight = false, isOverlay = true)
        assertEquals(0.92f, midLeft.scale, 0.001f)
        assertEquals(14.dp, midLeft.cornerRadius)
        assertTrue(midLeft.translationXFactor > 0f)
        assertEquals(0.75f, midLeft.pivotX, 0.001f)
        assertEquals(0.97f, midLeft.underlayScale, 0.001f)
        assertEquals(0.09f, midLeft.scrimAlpha, 0.001f)

        val midRight = computePredictiveBackVisual(progress = 0.5f, swipeFromRight = true, isOverlay = false)
        assertEquals(0.93f, midRight.scale, 0.001f)
        assertEquals(14.dp, midRight.cornerRadius)
        assertTrue(midRight.translationXFactor < 0f)
        assertEquals(0.25f, midRight.pivotX, 0.001f)
    }

    @Test
    fun `sanitizePredictiveBackProgress guards NaN and out-of-range OEM values`() {
        assertEquals(0.42f, sanitizePredictiveBackProgress(Float.NaN, fallback = 0.42f), 0.001f)
        assertEquals(0.42f, sanitizePredictiveBackProgress(Float.POSITIVE_INFINITY, fallback = 0.42f), 0.001f)
        assertEquals(0.42f, sanitizePredictiveBackProgress(Float.NEGATIVE_INFINITY, fallback = 0.42f), 0.001f)
        assertEquals(0.42f, sanitizePredictiveBackProgress(-0.5f, fallback = 0.42f), 0.001f)
        assertEquals(1f, sanitizePredictiveBackProgress(1.8f, fallback = 0.42f), 0.001f)
        assertEquals(0f, sanitizePredictiveBackProgress(Float.NaN, fallback = Float.NaN), 0.001f)

        val nanVisual = computePredictiveBackVisual(
            progress = Float.NaN,
            swipeFromRight = false,
            touchDeltaY = Float.NaN,
            isOverlay = false,
        )
        assertTrue(nanVisual.scale.isFinite())
        assertTrue(nanVisual.translationXFactor.isFinite())
        assertTrue(nanVisual.translationY.isFinite())
        assertTrue(nanVisual.alpha.isFinite())
        assertTrue(nanVisual.underlayScale.isFinite())
        assertTrue(nanVisual.underlayTranslationXFactor.isFinite())
        assertTrue(nanVisual.scrimAlpha.isFinite())
        assertEquals(1f, nanVisual.scale, 0.001f)
        assertEquals(0f, nanVisual.translationXFactor, 0.001f)
        assertEquals(0f, nanVisual.translationY, 0.001f)
    }

    @Test
    fun `computeTouchXFallbackProgress handles left right backward and NaN drags`() {
        // 右侧返回：span = 1440 * 0.45 = 648px，位移 324px => 0.5
        assertEquals(
            0.5f,
            computeTouchXFallbackProgress(
                touchX = 1076f,
                anchorX = 1400f,
                containerWidthPx = 1440,
                swipeFromRight = true,
            ),
            0.001f,
        )
        // 左侧返回：位移 324px => 0.5
        assertEquals(
            0.5f,
            computeTouchXFallbackProgress(
                touchX = 364f,
                anchorX = 40f,
                containerWidthPx = 1440,
                swipeFromRight = false,
            ),
            0.001f,
        )
        // 反向拖动归零
        assertEquals(
            0f,
            computeTouchXFallbackProgress(
                touchX = 1420f,
                anchorX = 1400f,
                containerWidthPx = 1440,
                swipeFromRight = true,
            ),
            0.001f,
        )
        // NaN / null / 异常宽度归零
        assertEquals(0f, computeTouchXFallbackProgress(Float.NaN, 1400f, 1440, true), 0.001f)
        assertEquals(0f, computeTouchXFallbackProgress(1000f, null, 1440, true), 0.001f)
        assertEquals(0f, computeTouchXFallbackProgress(1000f, 1400f, 0, true), 0.001f)
    }

    @Test
    fun `agent engine updates historyFlow and resets isThinking even without api key`() = runBlocking {
        val engine = AgentEngine(
            llmClient = LlmClient(baseUrl = "https://api.deepseek.com", apiKey = "", model = "deepseek-chat"),
            pluginRegistry = PluginRegistry(),
            userProfileProvider = { UserProfile() },
        )

        assertFalse(engine.isThinking.value)
        assertTrue(engine.historyFlow.value.isEmpty())

        val reply = engine.sendMessage("明天有课吗？")
        assertEquals("assistant", reply.role)
        assertFalse(engine.isThinking.value)
        assertEquals("", engine.statusText.value)
        assertEquals(2, engine.historyFlow.value.size)

        engine.clearHistory()
        assertTrue(engine.historyFlow.value.isEmpty())
    }

    @Test
    fun `cubicEaseInOut follows smooth clamped S-curve for rive crossfades`() {
        assertEquals(0f, cubicEaseInOut(-0.2f), 0.0001f)
        assertEquals(0f, cubicEaseInOut(0f), 0.0001f)
        assertEquals(0.5f, cubicEaseInOut(0.5f), 0.0001f)
        assertEquals(1f, cubicEaseInOut(1f), 0.0001f)
        assertEquals(1f, cubicEaseInOut(1.5f), 0.0001f)

        assertTrue(cubicEaseInOut(0.25f) < 0.25f)
        assertTrue(cubicEaseInOut(0.75f) > 0.75f)
    }

    @Test
    fun `computeOrbPlacement adapts to all dock layouts, narrow screens, scrolling, and top safe slot`() {
        val centered = computeOrbPlacement(
            morphOpen = false,
            avoidMode = OrbAvoidMode.SMART_DOCK_BUDDY,
            dockLayout = DockLayoutMode.BOTTOM_CENTER,
            dockWidthDp = 240.dp,
            containerWidthDp = 411.dp,
            isListScrolling = false,
            inSubpage = false,
        )
        assertFalse(centered.dockAtTop)
        assertEquals(10.dp, centered.endMargin)
        assertEquals(0.dp, centered.bottomMargin)
        assertEquals(0.dp, centered.retreatShiftX)

        val centeredNarrow = computeOrbPlacement(
            morphOpen = false,
            avoidMode = OrbAvoidMode.SMART_DOCK_BUDDY,
            dockLayout = DockLayoutMode.BOTTOM_CENTER,
            dockWidthDp = 250.dp,
            containerWidthDp = 320.dp,
            isListScrolling = false,
            inSubpage = false,
        )
        assertFalse(centeredNarrow.dockAtTop)
        assertEquals(68.dp, centeredNarrow.bottomMargin)

        val rightHanded = computeOrbPlacement(
            morphOpen = false,
            avoidMode = OrbAvoidMode.SMART_DOCK_BUDDY,
            dockLayout = DockLayoutMode.BOTTOM_RIGHT,
            dockWidthDp = 230.dp,
            containerWidthDp = 411.dp,
            isListScrolling = false,
            inSubpage = false,
        )
        assertFalse(rightHanded.dockAtTop)
        assertEquals(250.dp, rightHanded.endMargin)

        val rightVertical = computeOrbPlacement(
            morphOpen = false,
            avoidMode = OrbAvoidMode.SMART_DOCK_BUDDY,
            dockLayout = DockLayoutMode.RIGHT_VERTICAL,
            dockWidthDp = 0.dp,
            containerWidthDp = 411.dp,
            isListScrolling = false,
            inSubpage = false,
        )
        assertFalse(rightVertical.dockAtTop)
        assertEquals(10.dp, rightVertical.endMargin)
        assertEquals(4.dp, rightVertical.bottomMargin)

        val rightVerticalScrolling = computeOrbPlacement(
            morphOpen = false,
            avoidMode = OrbAvoidMode.SMART_DOCK_BUDDY,
            dockLayout = DockLayoutMode.RIGHT_VERTICAL,
            dockWidthDp = 0.dp,
            containerWidthDp = 411.dp,
            isListScrolling = true,
            inSubpage = false,
        )
        assertEquals(0.dp, rightVerticalScrolling.retreatShiftX)
        assertEquals(4.dp, rightVerticalScrolling.bottomMargin)
        assertEquals(1f, rightVerticalScrolling.restingAlpha, 0.001f)

        val leftVertical = computeOrbPlacement(
            morphOpen = false,
            avoidMode = OrbAvoidMode.SMART_DOCK_BUDDY,
            dockLayout = DockLayoutMode.LEFT_VERTICAL,
            dockWidthDp = 0.dp,
            containerWidthDp = 411.dp,
            isListScrolling = false,
            inSubpage = false,
        )
        assertFalse(leftVertical.dockAtTop)
        assertEquals(10.dp, leftVertical.endMargin)
        assertEquals(0.dp, leftVertical.bottomMargin)

        val scrolling = computeOrbPlacement(
            morphOpen = false,
            avoidMode = OrbAvoidMode.SMART_DOCK_BUDDY,
            dockLayout = DockLayoutMode.BOTTOM_CENTER,
            dockWidthDp = 240.dp,
            containerWidthDp = 411.dp,
            isListScrolling = true,
            inSubpage = false,
        )
        assertEquals(0.dp, scrolling.retreatShiftX)
        assertEquals(1f, scrolling.restingAlpha, 0.001f)
        assertEquals(0.dp, scrolling.bottomMargin)

        val topSafe = computeOrbPlacement(
            morphOpen = false,
            avoidMode = OrbAvoidMode.TOP_SAFE_DOCK,
            dockLayout = DockLayoutMode.RIGHT_VERTICAL,
            dockWidthDp = 230.dp,
            containerWidthDp = 411.dp,
            isListScrolling = true,
            inSubpage = false,
        )
        assertTrue(topSafe.dockAtTop)
        assertEquals(12.dp, topSafe.endMargin)
        assertTrue(topSafe.topMargin > 0.dp)
    }

    @Test
    fun `computeMorphWindowGeometry interpolates cleanly from orb origin to top floating card`() {
        val orb = Offset(960f, 2080f)
        val winCenter = Offset(540f, 880f)
        val winSize = IntSize(1020, 1600)

        val start = computeMorphWindowGeometry(
            morphFraction = 0f,
            orbCenter = orb,
            windowCenter = winCenter,
            windowSize = winSize,
            orbDiameterPx = 180f,
        )
        assertEquals(420f, start.translationX, 0.5f)
        assertEquals(1200f, start.translationY, 0.5f)
        assertEquals(180f / 1020f, start.scaleX, 0.001f)
        assertEquals(180f / 1600f, start.scaleY, 0.001f)
        assertEquals(0f, start.alpha, 0.001f)

        val end = computeMorphWindowGeometry(
            morphFraction = 1f,
            orbCenter = orb,
            windowCenter = winCenter,
            windowSize = winSize,
            orbDiameterPx = 180f,
            predictiveScale = 0.9f,
            predictiveShiftX = -20f,
            predictiveShiftY = 12f,
            predictiveAlpha = 0.85f,
        )
        assertEquals(0.9f, end.scaleX, 0.001f)
        assertEquals(0.9f, end.scaleY, 0.001f)
        assertEquals(-20f, end.translationX, 0.001f)
        assertEquals(12f, end.translationY, 0.001f)
        assertEquals(0.85f, end.alpha, 0.001f)

        val settledSlot = computeTransformedSlotCenter(
            windowCenter = Offset(500f, 700f),
            windowSize = IntSize(900, 1200),
            slotLocalOffsetInSurface = Offset(96f, 84f),
            scaleX = 1f,
            scaleY = 1f,
            translationX = 0f,
            translationY = 0f,
        )
        assertEquals(146f, settledSlot.x, 0.01f)
        assertEquals(184f, settledSlot.y, 0.01f)

        val scaledSlot = computeTransformedSlotCenter(
            windowCenter = Offset(500f, 700f),
            windowSize = IntSize(900, 1200),
            slotLocalOffsetInSurface = Offset(96f, 84f),
            scaleX = 0.9f,
            scaleY = 0.9f,
            translationX = 10f,
            translationY = -20f,
        )
        assertEquals(500f + 10f + (146f - 500f) * 0.9f, scaledSlot.x, 0.01f)
        assertEquals(700f - 20f + (184f - 700f) * 0.9f, scaledSlot.y, 0.01f)
    }

    @Test
    fun `plugin registry respects disabled predicate and engine emits pendingReminder while hidden`() = runBlocking {
        val disabledIds = mutableSetOf("demo_tool")
        val registry = PluginRegistry(isDisabledPredicate = { it in disabledIds })
        registry.register(
            object : CampusPlugin {
                override val id: String = "demo_tool"
                override val name: String = "示例工具"
                override val description: String = "测试插件禁用与激活门控"
                override val parameterSchema: JsonObject = buildJsonObject { put("type", "object") }
                override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
                    return PluginResult(success = true, textResult = "ok")
                }

                override fun toToolDefinition(): JsonObject = buildJsonObject { put("type", "function") }
            },
        )

        assertFalse(registry.isPluginEnabled("demo_tool"))
        assertEquals(0, registry.exportToolsDefinition().size)
        val blocked = registry.dispatchToolCall("demo_tool", emptyMap())
        assertFalse(blocked.success)

        disabledIds.clear()
        assertTrue(registry.isPluginEnabled("demo_tool"))
        assertEquals(1, registry.exportToolsDefinition().size)
        val allowed = registry.dispatchToolCall("demo_tool", emptyMap())
        assertTrue(allowed.success)

        val engine = AgentEngine(
            llmClient = LlmClient(baseUrl = "https://api.deepseek.com", apiKey = "", model = "deepseek-chat"),
            pluginRegistry = registry,
            userProfileProvider = { UserProfile() },
        )
        engine.setWindowVisible(false)
        engine.sendMessage("测试后台提醒")
        assertNotNull(engine.pendingReminder.value)

        engine.setWindowVisible(true)
        assertNull(engine.pendingReminder.value)

        engine.setWindowVisible(false)
        engine.sendMessage("再次后台触发")
        assertNotNull(engine.pendingReminder.value)
        engine.consumePendingReminder()
        assertNull(engine.pendingReminder.value)
    }

    @Test
    fun `first launch splash choreography stages emblem reveal blink sparkle and title`() {
        val start = computeSplashChoreography(-0.1f)
        assertEquals(0.84f, start.emblemScale, 0.001f)
        assertEquals(0f, start.zzuReveal, 0.001f)
        assertEquals(0f, start.sparkleScale, 0.001f)
        assertEquals(0f, start.blinkFraction, 0.001f)
        assertEquals(0f, start.titleAlpha, 0.001f)

        val drawing = computeSplashChoreography(0.28f)
        assertEquals(1f, drawing.emblemScale, 0.001f)
        assertTrue(drawing.zzuReveal in 0.4f..0.7f)
        assertTrue(drawing.sparkleScale > 0f)
        assertEquals(0f, drawing.blinkFraction, 0.001f)
        assertEquals(0f, drawing.titleAlpha, 0.001f)

        val blinkPeak = computeSplashChoreography(0.53f)
        assertEquals(1f, blinkPeak.zzuReveal, 0.001f)
        assertEquals(1f, blinkPeak.sparkleScale, 0.02f)
        assertTrue(blinkPeak.blinkFraction > 0.95f)
        assertTrue(blinkPeak.headBobDp < -5.0f)

        val settled = computeSplashChoreography(1.2f)
        assertEquals(1f, settled.emblemScale, 0.001f)
        assertEquals(1f, settled.emblemAlpha, 0.001f)
        assertEquals(1f, settled.zzuReveal, 0.001f)
        assertEquals(1f, settled.sparkleScale, 0.001f)
        assertEquals(0f, settled.blinkFraction, 0.001f)
        assertEquals(0f, settled.headBobDp, 0.001f)
        assertEquals(1f, settled.titleAlpha, 0.001f)
        assertEquals(0f, settled.titleOffsetDp, 0.001f)
    }

    @Test
    fun `daily splash transition starts solid wakes with blink and flies orb onto settled home`() {
        val frame0 = computeDailySplashTransition(0f)
        assertEquals(1f, frame0.backdropAlpha, 0.001f)
        assertEquals(1f, frame0.emblemAlpha, 0.001f)
        assertEquals(1f, frame0.emblemScale, 0.001f)
        assertEquals(0f, frame0.flightFraction, 0.001f)
        assertEquals(0f, frame0.homeContentAlpha, 0.001f)
        assertEquals(0f, frame0.targetOrbAlpha, 0.001f)

        val wakePeak = computeDailySplashTransition(0.10f)
        assertEquals(1f, wakePeak.backdropAlpha, 0.001f)
        assertTrue(wakePeak.blinkFraction > 0.95f)
        assertTrue(wakePeak.emblemScale > 1.04f)
        assertTrue(wakePeak.haloAlpha > 0.25f)
        assertEquals(0f, wakePeak.flightFraction, 0.001f)

        val midFlight = computeDailySplashTransition(0.55f)
        assertTrue(midFlight.flightFraction in 0.4f..0.9f)
        assertTrue(midFlight.arcLiftDp < -5f)
        assertTrue(midFlight.cornerRadiusRatio > 0.35f)
        assertTrue(midFlight.extrasAlpha < 0.05f)
        assertTrue(midFlight.backdropAlpha < 0.65f)
        assertTrue(midFlight.homeContentAlpha > 0.1f)

        val crossDissolve = computeDailySplashTransition(0.86f)
        assertTrue(crossDissolve.targetOrbAlpha > 0.4f)
        assertTrue(crossDissolve.emblemAlpha > 0.4f)
        assertTrue(crossDissolve.emblemAlpha + crossDissolve.targetOrbAlpha >= 0.95f)

        val settled = computeDailySplashTransition(1.0f)
        assertEquals(0f, settled.backdropAlpha, 0.001f)
        assertEquals(0f, settled.emblemAlpha, 0.001f)
        assertEquals(0.50f, settled.cornerRadiusRatio, 0.001f)
        assertEquals(1f, settled.flightFraction, 0.001f)
        assertEquals(0f, settled.arcLiftDp, 0.01f)
        assertEquals(1f, settled.homeContentAlpha, 0.001f)
        assertEquals(1f, settled.homeContentScale, 0.001f)
        assertEquals(0f, settled.homeContentOffsetDp, 0.001f)
        assertEquals(1f, settled.dockAlpha, 0.001f)
        assertEquals(1f, settled.targetOrbAlpha, 0.001f)
    }

    @Test
    fun `process launch state plays cold start splash once and skips warm activity reopens`() {
        ProcessLaunchState.resetForTest()
        assertTrue(ProcessLaunchState.consumeColdLaunchSplash())
        assertFalse(ProcessLaunchState.consumeColdLaunchSplash())
        assertFalse(ProcessLaunchState.consumeColdLaunchSplash())

        ProcessLaunchState.resetForTest()
        assertTrue(ProcessLaunchState.consumeColdLaunchSplash())
    }

    @Test
    fun `resolveTapMood skips sad click animation when api is configured`() {
        assertEquals(BallMood.IDLE, resolveTapMood(BallMood.IDLE, isThinking = false, apiConfigured = true))
        assertEquals(BallMood.IDLE, resolveTapMood(BallMood.LOOK_AROUND, isThinking = false, apiConfigured = true))
        assertEquals(BallMood.IDLE, resolveTapMood(BallMood.CLICK, isThinking = false, apiConfigured = true))

        assertEquals(BallMood.THINKING_START, resolveTapMood(BallMood.THINKING_START, isThinking = true, apiConfigured = true))
        assertEquals(BallMood.THINKING_LOOP, resolveTapMood(BallMood.THINKING_LOOP, isThinking = true, apiConfigured = true))

        assertEquals(BallMood.CLICK, resolveTapMood(BallMood.IDLE, isThinking = false, apiConfigured = false))
        assertEquals(BallMood.CLICK, resolveTapMood(BallMood.LOOK_AROUND, isThinking = false, apiConfigured = false))
        assertEquals(BallMood.THINKING_LOOP, resolveTapMood(BallMood.THINKING_LOOP, isThinking = true, apiConfigured = false))
    }

    @Test
    fun `llm client isConfiguredFlow reacts to api key updates`() {
        val client = LlmClient(baseUrl = "https://api.deepseek.com/v1", apiKey = "", model = "deepseek-chat")
        assertFalse(client.isConfiguredFlow.value)

        client.updateConfig("https://api.deepseek.com/v1", "sk-test-key", "deepseek-chat")
        assertTrue(client.isConfiguredFlow.value)

        client.updateConfig("https://api.deepseek.com/v1", "   ", "deepseek-chat")
        assertFalse(client.isConfiguredFlow.value)
    }

    @Test
    fun `feature toggles control dock tabs home segments and UiPrefs helpers`() {
        assertEquals(listOf(DockTab.TODAY, DockTab.RADAR, DockTab.MINE), resolveVisibleDockTabs(radarEnabled = true))
        assertEquals(listOf(DockTab.TODAY, DockTab.MINE), resolveVisibleDockTabs(radarEnabled = false))

        assertEquals(listOf(0, 1, 2), resolveVisibleHomeSegments(todoEnabled = true))
        assertEquals(listOf(0, 2), resolveVisibleHomeSegments(todoEnabled = false))

        val defaultPrefs = UiPrefs()
        assertTrue(AppFeature.entries.all { defaultPrefs.isFeatureEnabled(it) })

        val trimmedPrefs = defaultPrefs.copy(
            disabledFeatures = setOf(AppFeature.RADAR.key, AppFeature.DIDA_SYNC.key),
        )
        assertFalse(trimmedPrefs.isFeatureEnabled(AppFeature.RADAR))
        assertFalse(trimmedPrefs.isFeatureEnabled(AppFeature.DIDA_SYNC))
        assertTrue(trimmedPrefs.isFeatureEnabled(AppFeature.ASSISTANT))
        assertTrue(trimmedPrefs.isFeatureEnabled(AppFeature.TODO))
        assertEquals(4, ONBOARDING_STEP_COUNT)
    }
}
