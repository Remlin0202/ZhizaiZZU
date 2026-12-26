package com.zzu.zhizai.ui.assistant

import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.zzu.zhizai.ui.components.DockLayoutMode
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.controllers.RiveFileController
import app.rive.runtime.kotlin.core.Alignment as RiveAlignment
import app.rive.runtime.kotlin.core.Direction
import app.rive.runtime.kotlin.core.Fit
import app.rive.runtime.kotlin.core.Loop
import app.rive.runtime.kotlin.core.PlayableInstance
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * “智友”悬浮小球的情绪状态。
 *
 * 与 `assistant_ball.riv` 线性动画一一对应：
 * IDLE → idle（常驻循环，自带眨眼与中性姿态）、LOOK_AROUND → lookAround、
 * CLICK → click、THINKING_START → start_thinking、THINKING_LOOP → thinking（循环）。
 *
 * 所有状态切入均走 180ms Cubic Mix 连续混音（见 [BallRiveController.playWithMix]），
 * 旧动画保留参与叠加混合直至混音到达 1.0 后再移除，彻底消除跳帧与丢眼。
 */
enum class BallMood {
    IDLE,
    LOOK_AROUND,
    CLICK,
    THINKING_START,
    THINKING_LOOP,
}

enum class OrbAvoidMode {
    SMART_DOCK_BUDDY,
    TOP_SAFE_DOCK,
}

internal data class OrbRestingPlacement(
    val dockAtTop: Boolean,
    val endMargin: Dp,
    val bottomMargin: Dp,
    val topMargin: Dp,
    val restingScale: Float,
    val retreatShiftX: Dp,
    val restingAlpha: Float,
)

private const val ARTBOARD_NAME = "Artboard 1"
private const val HANDOFF_ANIM = "start_thinking"
private const val IDLE_ANIM = "idle"
private const val LOOK_AROUND_PERCENT = 24
private const val IDLE_LOOP_TIMEOUT_MS = 30_000L
internal const val RIVE_MIX_DURATION_MS = 180L

private val CLICK_SWAY = floatArrayOf(
    0.000f, +0.156f, +0.347f, +0.481f, +0.637f, +0.852f,
    +0.979f, +0.888f, +0.448f, -0.166f, -0.586f, -0.656f,
    -0.338f, +0.243f, +0.773f, +0.982f, +0.934f, +0.661f,
    +0.153f, -0.414f, -0.372f, +0.082f, +0.296f, +0.384f,
    +0.349f, +0.161f, +0.020f, +0.001f, +0.001f, +0.001f,
    +0.001f, +0.001f, 0.000f,
)

private val LOOK_AROUND_SWAY = floatArrayOf(
    0.000f, +0.076f, +0.209f, +0.477f, +0.761f, +0.896f,
    +0.945f, +0.951f, +0.951f, +0.951f, +0.951f, +0.951f,
    +0.979f, +0.997f, +0.997f, +0.979f, +0.951f, +0.951f,
    +0.951f, +0.930f, +0.816f, +0.542f, +0.237f, +0.070f,
    0.000f,
)

private data class SwaySpec(
    val durationMs: Int,
    val axisDeg: Float,
    val amplitude: Float,
    val curve: FloatArray,
    val speed: Float = 1f,
) {
    fun sample(progress: Float): Float {
        if (curve.size < 2) return 0f
        val p = progress.coerceIn(0f, 1f)
        val pos = p * (curve.size - 1)
        val lo = pos.toInt().coerceIn(0, curve.size - 2)
        val f = pos - lo
        return curve[lo] * (1f - f) + curve[lo + 1] * f
    }
}

private val SWAY_SPECS = mapOf(
    BallMood.CLICK to SwaySpec(
        durationMs = 2_500,
        axisDeg = 0f,
        amplitude = 0.06f,
        curve = CLICK_SWAY,
    ),
    BallMood.LOOK_AROUND to SwaySpec(
        durationMs = 5_000,
        axisDeg = 30f,
        amplitude = 0.06f,
        curve = LOOK_AROUND_SWAY,
        speed = 0.8f,
    ),
)

/** 小球基准尺寸固定，所有状态/让位切换只做 scale 与 offset，避免 TextureView 重建 Surface */
private val BALL_BASE_SIZE = 84.dp

private const val TAG = "AssistantBall"

object RiveRuntime {
    @Volatile
    var ready: Boolean = false
}

/** 180ms Cubic Ease-In-Out 动画混合曲线（Rive Mix 参数 0f..1f） */
internal fun cubicEaseInOut(raw: Float): Float {
    val t = raw.coerceIn(0f, 1f)
    return if (t < 0.5f) {
        4f * t * t * t
    } else {
        val inv = -2f * t + 2f
        1f - (inv * inv * inv) / 2f
    }
}

/**
 * 基于 `LinearAnimationInstance.mix` 的无跳帧 Rive 控制器。
 *
 * 切换动作时不直接清空整个 Artboard，而是保留旧动画并把新动画追加到活跃列表末尾，
 * 在 180ms 内按 Cubic 曲线将新动画权重从 0 推到 1，结束后再移除旧动画实例。
 */
@Suppress("DEPRECATION")
internal class BallRiveController {

    private var view: RiveAnimationView? = null
    private var animScope: CoroutineScope? = null
    private var activeMixJob: Job? = null

    @Volatile
    private var awaitedName: String? = null

    var poseDirty: Boolean = false
        private set

    private val stopChannel = Channel<String>(Channel.CONFLATED)
    private val stops = stopChannel.receiveAsFlow()

    private val loopChannel = Channel<String>(Channel.CONFLATED)

    suspend fun awaitLoopEnd(timeoutMs: Long): String? =
        withTimeoutOrNull(timeoutMs) { loopChannel.receive() }

    private val listener = object : RiveFileController.Listener {
        override fun notifyPlay(animation: PlayableInstance) = Unit
        override fun notifyPause(animation: PlayableInstance) = Unit
        override fun notifyStateChanged(stateMachineName: String, stateName: String) = Unit

        override fun notifyLoop(animation: PlayableInstance) {
            loopChannel.trySend(animation.name)
        }

        override fun notifyStop(animation: PlayableInstance) {
            if (animation.name == awaitedName) {
                awaitedName = null
                stopChannel.trySend(animation.name)
            }
        }
    }

    fun bind(riveView: RiveAnimationView, scope: CoroutineScope) {
        animScope = scope
        if (view === riveView) return
        view?.let { runCatching { it.unregisterListener(listener) } }
        view = riveView
        runCatching { riveView.registerListener(listener) }
            .onFailure { Log.w(TAG, "注册 Rive 监听失败", it) }
    }

    fun release() {
        activeMixJob?.cancel()
        activeMixJob = null
        view?.let { runCatching { it.unregisterListener(listener) } }
        view = null
        animScope = null
        awaitedName = null
    }

    private var capabilitiesLogged = false

    var lastClipDurationMs: Long? = null
        private set

    fun playWithMix(
        name: String,
        loop: Loop,
        direction: Direction = Direction.AUTO,
        mixDurationMs: Long = RIVE_MIX_DURATION_MS,
    ): Boolean {
        val riveView = view ?: return false
        val artboard = runCatching { riveView.controller.activeArtboard }.getOrNull()
        val animationNames = runCatching { artboard?.animationNames ?: emptyList() }
            .getOrDefault(emptyList())
        val stateMachineNames = runCatching { artboard?.stateMachineNames ?: emptyList() }
            .getOrDefault(emptyList())

        if (!capabilitiesLogged && artboard != null) {
            capabilitiesLogged = true
            val clipMeta = animationNames.joinToString { animName ->
                runCatching {
                    val inst = artboard.animation(animName)
                    "$animName(dur=${inst.duration},eff=${inst.effectiveDuration},fps=${inst.fps})"
                }.getOrDefault(animName)
            }
            Log.i(TAG, "Rive 资源就绪 artboard=${artboard.name} animations=[$clipMeta] sm=$stateMachineNames")
        }

        val resolvedName = animationNames.firstOrNull { it.equals(name, ignoreCase = true) }

        return runCatching {
            when {
                artboard == null || resolvedName != null -> {
                    val targetName = resolvedName ?: name
                    activeMixJob?.cancel()

                    val previousNames = riveView.controller.animations
                        .map { it.name }
                        .distinct()
                        .filterNot { it.equals(targetName, ignoreCase = true) }

                    // 如果目标循环动画已经作为唯一活跃且正在播放的动画运行，保持当前循环进度不打断
                    val existingTarget = riveView.controller.animations
                        .firstOrNull { it.name.equals(targetName, ignoreCase = true) }
                    val isAlreadyPlayingTarget = riveView.controller.playingAnimations
                        .any { it.name.equals(targetName, ignoreCase = true) }
                    if (loop == Loop.LOOP &&
                        direction == Direction.AUTO &&
                        previousNames.isEmpty() &&
                        existingTarget != null &&
                        isAlreadyPlayingTarget
                    ) {
                        existingTarget.mix = 1f
                        return true
                    }

                    // 如果目标动画已经在队列里（如快速连点），仅重置同名实例，确保新实例排到队列尾端做混音覆盖
                    if (existingTarget != null) {
                        riveView.stop(targetName)
                    }

                    riveView.play(targetName, loop = loop, direction = direction)

                    val newInstance = riveView.controller.animations
                        .lastOrNull { it.name.equals(targetName, ignoreCase = true) }
                        ?: riveView.controller.playingAnimations
                            .lastOrNull { it.name.equals(targetName, ignoreCase = true) }

                    lastClipDurationMs = runCatching {
                        val inst = newInstance ?: artboard?.animation(targetName)
                        val fullSeconds = inst?.let {
                            if (it.duration > 0 && it.fps > 0) it.duration.toFloat() / it.fps.toFloat()
                            else it.effectiveDurationInSeconds
                        }
                        fullSeconds?.let { (it * 1_000f).toLong().coerceAtLeast(1L) }
                    }.getOrNull()

                    val scope = animScope
                    if (newInstance != null && previousNames.isNotEmpty() && mixDurationMs > 0L && scope != null) {
                        val initialMix = 0.02f
                        newInstance.mix = initialMix
                        activeMixJob = scope.launch {
                            val startMs = SystemClock.uptimeMillis()
                            while (true) {
                                val elapsed = SystemClock.uptimeMillis() - startMs
                                if (elapsed >= mixDurationMs) break
                                val eased = cubicEaseInOut(elapsed.toFloat() / mixDurationMs.toFloat())
                                newInstance.mix = (initialMix + (1f - initialMix) * eased).coerceIn(0f, 1f)
                                delay(16L)
                            }
                            newInstance.mix = 1f
                            previousNames.forEach { oldName ->
                                runCatching { riveView.stop(oldName) }
                            }
                        }
                    } else {
                        newInstance?.mix = 1f
                        previousNames.forEach { oldName ->
                            runCatching { riveView.stop(oldName) }
                        }
                    }
                    true
                }

                stateMachineNames.isNotEmpty() -> {
                    val stateMachine = stateMachineNames.first()
                    riveView.play(stateMachine, loop = Loop.LOOP, direction = Direction.AUTO, isStateMachine = true)
                    riveView.fireState(stateMachine, name)
                    true
                }

                else -> {
                    Log.w(TAG, "找不到动画 $name（可用：$animationNames）")
                    false
                }
            }
        }.onFailure { Log.w(TAG, "混音播放动画 $name 失败", it) }
            .getOrDefault(false)
    }

    fun stopAll() {
        activeMixJob?.cancel()
        activeMixJob = null
        awaitedName = null
        view?.let { runCatching { it.stop() } }
    }

    /** 回到常驻 idle 循环：通过 180ms Cubic Mix 连续融入，不断开渲染线程 */
    suspend fun toIdle(mixDurationMs: Long = RIVE_MIX_DURATION_MS) {
        if (view == null) {
            withTimeoutOrNull(1_000) {
                while (view == null) delay(16)
            }
        }
        if (view == null) return

        if (playWithMix(IDLE_ANIM, Loop.LOOP, mixDurationMs = mixDurationMs)) {
            poseDirty = false
            return
        }
        if (poseDirty) settleIfDirtyFallback() else stopAll()
    }

    fun resetToDefault() {
        val riveView = view ?: return
        activeMixJob?.cancel()
        awaitedName = null
        while (stopChannel.tryReceive().isSuccess) { /* drain */ }
        runCatching {
            riveView.reset()
            if (riveView.controller.activeArtboard?.name != ARTBOARD_NAME) {
                riveView.controller.selectArtboard(ARTBOARD_NAME)
            }
        }.onSuccess {
            poseDirty = false
        }
    }

    fun markPoseDirty() {
        poseDirty = true
    }

    val hasActiveAnimation: Boolean
        get() = runCatching { view?.controller?.animations?.isNotEmpty() == true }
            .getOrDefault(false)

    private suspend fun rewindToNeutral(timeoutMs: Long = 1_200L): Boolean {
        val riveView = view ?: return false
        awaitedName = null
        playWithMix(HANDOFF_ANIM, Loop.ONESHOT, Direction.BACKWARDS, mixDurationMs = 0L)
        runCatching {
            val instance = riveView.controller.animations.firstOrNull { it.name == HANDOFF_ANIM }
            val end = instance?.endTime ?: 0f
            if (instance != null && end > 0f) instance.time(end * 0.35f)
        }
        while (stopChannel.tryReceive().isSuccess) { /* drain */ }
        awaitedName = HANDOFF_ANIM
        var completed = false
        try {
            completed = withTimeoutOrNull(timeoutMs) { stops.first() } != null
        } finally {
            if (!completed) poseDirty = true
        }
        return completed
    }

    private suspend fun settleIfDirtyFallback() {
        if (!poseDirty) return
        val rewound = runCatching { rewindToNeutral() }.getOrDefault(false)
        if (!rewound) resetToDefault()
        poseDirty = false
    }

    suspend fun playAndWait(
        name: String,
        loop: Loop,
        timeoutMs: Long,
        direction: Direction = Direction.AUTO,
    ): Boolean {
        awaitedName = null
        playWithMix(name, loop, direction)
        return awaitPlayEnd(name, timeoutMs)
    }

    fun start(name: String, loop: Loop, direction: Direction = Direction.AUTO): Boolean {
        awaitedName = null
        return playWithMix(name, loop, direction)
    }

    suspend fun awaitPlayEnd(name: String, timeoutMs: Long): Boolean {
        while (stopChannel.tryReceive().isSuccess) { /* drain */ }
        awaitedName = name
        var completed = false
        try {
            completed = withTimeoutOrNull(timeoutMs) { stops.first() } != null
        } finally {
            if (!completed) poseDirty = true
        }
        return completed
    }
}

private suspend fun driveSway(
    progress: Animatable<Float, AnimationVector1D>,
    spec: SwaySpec,
    actualClipMs: Long?,
) {
    val expectedClipMs = spec.durationMs * spec.speed
    if (actualClipMs != null && abs(actualClipMs - expectedClipMs) > expectedClipMs * 0.15f) {
        Log.w(
            TAG,
            "动画实测 ${actualClipMs}ms、包络基准 ${expectedClipMs.toLong()}ms 相差超过 15%",
        )
    }
    progress.snapTo(0f)
    progress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = spec.durationMs, easing = LinearEasing),
    )
}

internal fun computeOrbPlacement(
    morphOpen: Boolean,
    avoidMode: OrbAvoidMode,
    dockLayout: DockLayoutMode,
    dockWidthDp: Dp,
    containerWidthDp: Dp = 411.dp,
    isListScrolling: Boolean,
    inSubpage: Boolean,
): OrbRestingPlacement = when {
    avoidMode == OrbAvoidMode.TOP_SAFE_DOCK -> OrbRestingPlacement(
        dockAtTop = true,
        endMargin = 12.dp,
        bottomMargin = 0.dp,
        topMargin = 4.dp,
        restingScale = 0.68f,
        retreatShiftX = 0.dp,
        restingAlpha = 1f,
    )
    inSubpage -> OrbRestingPlacement(
        dockAtTop = false,
        endMargin = 10.dp,
        bottomMargin = 0.dp,
        topMargin = 0.dp,
        restingScale = 0.68f,
        retreatShiftX = 0.dp,
        restingAlpha = 1f,
    )
    dockLayout == DockLayoutMode.BOTTOM_RIGHT -> OrbRestingPlacement(
        dockAtTop = false,
        endMargin = (dockWidthDp + 20.dp).coerceAtLeast(220.dp),
        bottomMargin = 0.dp,
        topMargin = 0.dp,
        restingScale = 0.68f,
        retreatShiftX = 0.dp,
        restingAlpha = 1f,
    )
    dockLayout == DockLayoutMode.RIGHT_VERTICAL -> OrbRestingPlacement(
        dockAtTop = false,
        endMargin = 10.dp,
        bottomMargin = 4.dp,
        topMargin = 0.dp,
        restingScale = 0.68f,
        retreatShiftX = 0.dp,
        restingAlpha = 1f,
    )
    dockLayout == DockLayoutMode.LEFT_VERTICAL -> OrbRestingPlacement(
        dockAtTop = false,
        endMargin = 10.dp,
        bottomMargin = 0.dp,
        topMargin = 0.dp,
        restingScale = 0.68f,
        retreatShiftX = 0.dp,
        restingAlpha = 1f,
    )
    else -> {
        // BOTTOM_CENTER 胶囊向右让出 62dp 伴侣槽；若窄屏下右隙仍不足，轻柔抬到胶囊右上方
        val rightEdgeGap = 62.dp + ((containerWidthDp - 76.dp - dockWidthDp) / 2f).coerceAtLeast(0.dp)
        val liftAboveBottomDock = dockWidthDp > 0.dp && rightEdgeGap < 82.dp
        OrbRestingPlacement(
            dockAtTop = false,
            endMargin = 10.dp,
            bottomMargin = if (liftAboveBottomDock) 68.dp else 0.dp,
            topMargin = 0.dp,
            restingScale = 0.68f,
            retreatShiftX = 0.dp,
            restingAlpha = 1f,
        )
    }
}

/** 保留既有安全间隙工具函数以兼容单元测试及拖拽边界计算 */
internal fun computeBallBottomGap(
    chatOverlayOpen: Boolean,
    inChatTab: Boolean,
    imeVisible: Boolean,
): Dp = when {
    chatOverlayOpen -> 128.dp
    inChatTab && imeVisible -> 128.dp
    inChatTab -> 200.dp
    else -> 92.dp
}

internal fun computeBallScale(
    chatOverlayOpen: Boolean,
    inChatTab: Boolean,
): Float = if (chatOverlayOpen || inChatTab) 0.72f else 1f

internal fun clampedDragOffset(
    offset: Offset,
    maxDragX: Float,
    maxDragY: Float,
): Offset = Offset(
    x = offset.x.coerceIn(maxDragX.coerceAtMost(0f), 0f),
    y = offset.y.coerceIn(maxDragY.coerceAtMost(0f), 0f),
)

internal fun snapHorizontalEdgeOffset(
    offset: Offset,
    maxDragX: Float,
    maxDragY: Float,
): Offset {
    val clamped = clampedDragOffset(offset, maxDragX, maxDragY)
    val snappedX = if (maxDragX < 0f && clamped.x < maxDragX * 0.5f) maxDragX else 0f
    return clamped.copy(x = snappedX)
}

internal fun resolveTapMood(
    currentMood: BallMood,
    isThinking: Boolean,
    apiConfigured: Boolean,
): BallMood = when {
    isThinking -> currentMood
    !apiConfigured -> BallMood.CLICK
    else -> BallMood.IDLE
}

internal fun sampleSwayOffsetRatio(mood: BallMood, progress: Float): Offset {
    val spec = SWAY_SPECS[mood] ?: return Offset.Zero
    if (progress <= 0f || progress >= 1f) return Offset.Zero
    val amp = spec.amplitude * spec.sample(progress)
    val rad = spec.axisDeg * PI.toFloat() / 180f
    return Offset(
        x = amp * cos(rad),
        y = -amp * sin(rad),
    )
}

/**
 * 与 Rive 实体伴侣球同源的纯矢量绘图：深调护盾球体 + 同源浅色外环 + 标志性微弯白色长眸。
 * 用于悬浮窗顶栏头像、引导演练小球以及 Rive 兜底状态，确保全应用形象一致。
 */
internal fun DrawScope.drawCompanionOrb(
    primaryColor: Color,
    primaryContainerColor: Color,
    orbRadius: Float,
    center: Offset = Offset(size.width / 2f, size.height / 2f),
    eyeOpenFraction: Float = 1f,
    eyeShiftXFraction: Float = 0f,
    showRimGlow: Boolean = true,
) {
    val deepCore = lerp(primaryColor, Color(0xFF10141B), 0.42f)
    val midCore = lerp(primaryColor, Color(0xFF171D28), 0.24f)
    val highlight = lerp(primaryColor, primaryContainerColor, 0.20f)
    val rimTint = lerp(primaryColor, primaryContainerColor, 0.48f)

    if (showRimGlow) {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.70f to primaryContainerColor.copy(alpha = 0.34f),
                    1.00f to Color.Transparent,
                ),
                center = center,
                radius = orbRadius * 1.16f,
            ),
            radius = orbRadius * 1.16f,
            center = center,
        )
    }

    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.00f to highlight,
                0.55f to midCore,
                1.00f to deepCore,
            ),
            center = Offset(center.x - orbRadius * 0.25f, center.y - orbRadius * 0.25f),
            radius = orbRadius * 1.38f,
        ),
        radius = orbRadius,
        center = center,
    )

    val rimStroke = (orbRadius * 0.085f).coerceAtLeast(1.1f)
    drawCircle(
        color = rimTint.copy(alpha = 0.65f),
        radius = orbRadius - rimStroke * 0.4f,
        center = center,
        style = Stroke(width = rimStroke),
    )

    // 对齐实拍图 Rive 常驻中性表情：两道微向上斜的白色微弧长眸（无多余面部块）
    val openScale = eyeOpenFraction.coerceIn(0.18f, 1f)
    val shiftX = orbRadius * eyeShiftXFraction
    val strokeW = (orbRadius * 0.145f).coerceAtLeast(1.6f)
    val eyeStroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun drawCurvedEye(
        startRelX: Float,
        startRelY: Float,
        ctrlRelX: Float,
        ctrlRelY: Float,
        endRelX: Float,
        endRelY: Float,
    ) {
        val sx = center.x + shiftX + orbRadius * startRelX
        val sy = center.y + orbRadius * startRelY
        val cx = center.x + shiftX + orbRadius * ctrlRelX
        val cy = center.y + orbRadius * ctrlRelY
        val ex = center.x + shiftX + orbRadius * endRelX
        val ey = center.y + orbRadius * endRelY
        val midY = 0.25f * sy + 0.50f * cy + 0.25f * ey
        val p = Path().apply {
            moveTo(sx, midY + (sy - midY) * openScale)
            quadraticTo(cx, midY + (cy - midY) * openScale, ex, midY + (ey - midY) * openScale)
        }
        drawPath(path = p, color = Color(0xFFF7FAFF), style = eyeStroke)
    }

    drawCurvedEye(
        startRelX = -0.18f,
        startRelY = -0.28f,
        ctrlRelX = -0.22f,
        ctrlRelY = -0.09f,
        endRelX = -0.10f,
        endRelY = 0.10f,
    )
    drawCurvedEye(
        startRelX = 0.13f,
        startRelY = -0.32f,
        ctrlRelX = 0.09f,
        ctrlRelY = -0.13f,
        endRelX = 0.21f,
        endRelY = 0.06f,
    )
}

/**
 * 轻量同源“智友”头像，直接使用原版 `assistant_ball.riv` 资源并跟随壁纸 Material You 色板染色；
 * 仅在 Rive 运行时不可用（如预览/JVM 测试）时回退至纯 Canvas 绘制。
 */
@Suppress("DEPRECATION")
@Composable
fun ZhiyouMiniAvatar(
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    if (RiveRuntime.ready) {
        Box(
            modifier = modifier
                .size(size)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    RiveAnimationView(context).apply {
                        isClickable = false
                        isFocusable = false
                        val loaded = runCatching {
                            setRiveResource(
                                resId = R.raw.assistant_ball,
                                artboardName = ARTBOARD_NAME,
                                animationName = IDLE_ANIM,
                                stateMachineName = null,
                                autoplay = true,
                                fit = Fit.CONTAIN,
                                alignment = RiveAlignment.CENTER,
                            )
                        }.onFailure { Log.w(TAG, "MiniAvatar 按名称加载 Artboard 失败，回退默认", it) }.isSuccess

                        if (!loaded) {
                            runCatching {
                                setRiveResource(resId = R.raw.assistant_ball, autoplay = true)
                            }.onFailure { Log.e(TAG, "MiniAvatar 加载 Rive 资源失败", it) }
                        }
                    }
                },
                onRelease = { view ->
                    runCatching { view.stop() }
                },
            )
            // 与主悬浮球一致的 Material You 染色：仅置换蓝球色相/饱和度，白色眼睛保持锐利纯白
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = scheme.primary,
                    radius = this.size.minDimension * 0.45f,
                    blendMode = BlendMode.Color,
                )
            }
        }
    } else {
        Canvas(
            modifier = modifier
                .size(size)
                .clip(CircleShape),
        ) {
            drawCompanionOrb(
                primaryColor = scheme.primary,
                primaryContainerColor = scheme.primaryContainer,
                orbRadius = this.size.minDimension * 0.45f,
                showRimGlow = false,
            )
        }
    }
}

/**
 * 自动避让与壁纸同源配色的「智友」伴侣球。
 *
 * - 支持壁纸 Material You 同源低饱和护盾衬底与渐变光环；
 * - 支持 Dock 同排停靠（居中靠右 / 单手Dock左侧）、滚动时智能贴边隐退、以及右上角固定停靠；
 * - 内置 180ms Cubic Mix 无跳帧动画过渡；
 * - 后台执行期间展示进度圈，任务完成且浮窗未打开时在球旁弹出可点击结果提醒胶囊。
 */
@Suppress("DEPRECATION")
@Composable
fun AssistantBallOverlay(
    appGraph: AppGraph,
    chatOpen: Boolean,
    dockLayout: DockLayoutMode,
    dockWidthPx: Int,
    avoidMode: OrbAvoidMode,
    isListScrolling: Boolean,
    inSubpage: Boolean,
    pendingReminder: String?,
    containerSize: IntSize,
    modifier: Modifier = Modifier,
    externalVisibilityAlpha: Float = 1f,
    skipAppearAnimation: Boolean = false,
    chatSlotCenterInWindow: Offset = Offset.Zero,
    onOrbCenterInWindow: (Offset) -> Unit = {},
    onOrbVisualSizePx: (Float) -> Unit = {},
    onReminderTap: () -> Unit = {},
    onTap: () -> Unit,
) {
    val controller = remember { BallRiveController() }
    val coroutineScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val isThinking by appGraph.agentEngine.isThinking.collectAsStateWithLifecycle()
    val agentStatus by appGraph.agentEngine.statusText.collectAsStateWithLifecycle()
    val apiConfigured by appGraph.llmClient.isConfiguredFlow.collectAsStateWithLifecycle()

    var mood by remember { mutableStateOf(BallMood.IDLE) }
    var clickNonce by remember { mutableIntStateOf(0) }
    var resumeNonce by remember { mutableIntStateOf(0) }
    val dragOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var appeared by remember { mutableStateOf(skipAppearAnimation) }
    val clampedExternalAlpha = externalVisibilityAlpha.coerceIn(0f, 1f)
    val latestExternalAlpha by rememberUpdatedState(clampedExternalAlpha)

    val swayPhase = remember { Animatable(0f, Float.VectorConverter) }

    val runAmbient = (!inSubpage && !chatOpen && clampedExternalAlpha > 0.05f) || isThinking
    val ambientStates = rememberOrbAmbientStates(active = runAmbient)
    val ambientAngleState = ambientStates.ambientAngle
    val orbitAngleState = ambientStates.orbitAngle
    val haloPulseState = ambientStates.haloPulse
    val calmWeightState = animateFloatAsState(
        targetValue = if (mood == BallMood.CLICK || mood == BallMood.LOOK_AROUND) 0.18f else 1f,
        animationSpec = tween(220),
        label = "calmWeight",
    )
    val pressSquishX = remember { Animatable(1f) }
    val pressSquishY = remember { Animatable(1f) }
    val hopOffsetDp = remember { Animatable(0f) }
    val dragLeanDeg = remember { Animatable(0f) }
    val clickRipple = remember { Animatable(0f) }
    var wasThinking by remember { mutableStateOf(false) }

    val dockWidthDp = with(density) { dockWidthPx.toDp() }
    val containerWidthDp = if (containerSize.width > 0) {
        with(density) { containerSize.width.toDp() }
    } else {
        411.dp
    }
    val placement = computeOrbPlacement(
        morphOpen = chatOpen,
        avoidMode = avoidMode,
        dockLayout = dockLayout,
        dockWidthDp = dockWidthDp,
        containerWidthDp = containerWidthDp,
        isListScrolling = isListScrolling,
        inSubpage = inSubpage,
    )

    val animatedEndMarginState = animateDpAsState(
        targetValue = placement.endMargin,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "orbEndMargin",
    )
    val animatedBottomMarginState = animateDpAsState(
        targetValue = placement.bottomMargin,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "orbBottomMargin",
    )
    val animatedTopMarginState = animateDpAsState(
        targetValue = placement.topMargin,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "orbTopMargin",
    )
    val animatedRetreatShiftXState = animateDpAsState(
        targetValue = placement.retreatShiftX,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "orbRetreatX",
    )
    val animatedRestingScaleState = animateFloatAsState(
        targetValue = placement.restingScale,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "orbScale",
    )
    val animatedRestingAlphaState = animateFloatAsState(
        targetValue = placement.restingAlpha,
        animationSpec = tween(190, easing = FastOutSlowInEasing),
        label = "orbAlpha",
    )
    val flight = remember { Animatable(if (chatOpen) 1f else 0f) }
    val latestChatSlotCenter by rememberUpdatedState(chatSlotCenterInWindow)
    var restingOrbCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(chatOpen) {
        flight.animateTo(
            targetValue = if (chatOpen) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (chatOpen) 300 else 250,
                easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f),
            ),
        )
    }
    val appearScaleState = animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "ballAppear",
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumeNonce++
                Lifecycle.Event.ON_STOP -> controller.markPoseDirty()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(skipAppearAnimation) {
        if (skipAppearAnimation) {
            appeared = true
        } else if (!appeared) {
            delay(100)
            appeared = true
        }
    }

    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val statusTopPx = WindowInsets.statusBars.getTop(density)
    val ballSizePx = with(density) { BALL_BASE_SIZE.toPx() }
    val maxDragX = -(containerSize.width - ballSizePx - with(density) { 24.dp.toPx() }).coerceAtLeast(0f)
    val maxDragY = -(containerSize.height - ballSizePx - navBottomPx - statusTopPx - with(density) { 40.dp.toPx() }).coerceAtLeast(0f)

    // 停靠模式或列表滚动切换时，自动弹性回位，不阻塞控件
    LaunchedEffect(dockLayout, avoidMode, isListScrolling, chatOpen, inSubpage) {
        if (dragOffset.value != Offset.Zero) {
            dragOffset.animateTo(
                targetValue = Offset.Zero,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    LaunchedEffect(isThinking) {
        if (isThinking) {
            wasThinking = true
            mood = BallMood.THINKING_START
        } else {
            if (wasThinking) {
                wasThinking = false
                launch {
                    clickRipple.snapTo(0f)
                    clickRipple.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                    clickRipple.snapTo(0f)
                }
                launch {
                    hopOffsetDp.animateTo(-7f, tween(110, easing = FastOutSlowInEasing))
                    hopOffsetDp.animateTo(
                        0f,
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    )
                }
            }
            if (mood == BallMood.THINKING_START || mood == BallMood.THINKING_LOOP) {
                mood = BallMood.IDLE
            }
        }
    }

    LaunchedEffect(apiConfigured) {
        if (apiConfigured && mood == BallMood.CLICK) {
            mood = if (appGraph.agentEngine.isThinking.value) BallMood.THINKING_LOOP else BallMood.IDLE
        }
    }

    LaunchedEffect(mood, clickNonce, resumeNonce) {
        when (mood) {
            BallMood.IDLE -> {
                swayPhase.snapTo(0f)
                controller.toIdle()
                while (true) {
                    if (controller.awaitLoopEnd(IDLE_LOOP_TIMEOUT_MS) == null) {
                        delay(Random.nextLong(6_000L, 14_000L))
                    }
                    if (mood != BallMood.IDLE || appGraph.agentEngine.isThinking.value) {
                        return@LaunchedEffect
                    }
                    if (Random.nextInt(100) < LOOK_AROUND_PERCENT) {
                        mood = BallMood.LOOK_AROUND
                        return@LaunchedEffect
                    }
                }
            }

            BallMood.LOOK_AROUND -> {
                controller.start("lookAround", Loop.ONESHOT)
                val swayJob = SWAY_SPECS[BallMood.LOOK_AROUND]?.let { spec ->
                    launch { driveSway(swayPhase, spec, controller.lastClipDurationMs) }
                }
                controller.awaitPlayEnd("lookAround", 8_000)
                swayJob?.cancelAndJoin()
                swayPhase.snapTo(0f)
                if (mood == BallMood.LOOK_AROUND) {
                    mood = if (appGraph.agentEngine.isThinking.value) {
                        BallMood.THINKING_LOOP
                    } else {
                        BallMood.IDLE
                    }
                }
            }

            BallMood.CLICK -> {
                controller.start("click", Loop.ONESHOT)
                val swayJob = SWAY_SPECS[BallMood.CLICK]?.let { spec ->
                    launch { driveSway(swayPhase, spec, controller.lastClipDurationMs) }
                }
                controller.awaitPlayEnd("click", 5_000)
                swayJob?.cancelAndJoin()
                swayPhase.snapTo(0f)
                if (mood == BallMood.CLICK) {
                    mood = if (appGraph.agentEngine.isThinking.value) {
                        BallMood.THINKING_LOOP
                    } else {
                        BallMood.IDLE
                    }
                }
            }

            BallMood.THINKING_START -> {
                controller.playAndWait("start_thinking", Loop.ONESHOT, 2_500)
                if (mood == BallMood.THINKING_START) mood = BallMood.THINKING_LOOP
            }

            BallMood.THINKING_LOOP -> {
                controller.playWithMix("thinking", Loop.LOOP)
                awaitCancellation()
            }
        }
    }

    // 气泡优先级：后台任务完成提醒 > 思考中进度状态（片头飞落尚未就位前暂不弹出）
    val showReminderPill = !pendingReminder.isNullOrBlank() && !chatOpen && appeared && clampedExternalAlpha > 0.92f
    val latestApiConfigured by rememberUpdatedState(apiConfigured)
    val latestIsThinking by rememberUpdatedState(isThinking)
    val latestMood by rememberUpdatedState(mood)
    val latestShowReminderPill by rememberUpdatedState(showReminderPill)
    val latestOnReminderTap by rememberUpdatedState(onReminderTap)
    val latestOnTap by rememberUpdatedState(onTap)
    val bubbleText = when {
        clampedExternalAlpha <= 0.92f -> null
        showReminderPill -> pendingReminder
        isThinking && !chatOpen && agentStatus.isNotBlank() -> agentStatus
        else -> null
    }

    val insetModifier = if (placement.dockAtTop) {
        Modifier.windowInsetsPadding(WindowInsets.statusBars)
    } else {
        Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .align(if (placement.dockAtTop) Alignment.TopEnd else Alignment.BottomEnd)
                .then(insetModifier)
                .offset {
                    val endPx = animatedEndMarginState.value.toPx()
                    val yMarginPx = if (placement.dockAtTop) {
                        animatedTopMarginState.value.toPx()
                    } else {
                        -animatedBottomMarginState.value.toPx()
                    }
                    IntOffset(
                        (dragOffset.value.x + animatedRetreatShiftXState.value.toPx() - endPx).roundToInt(),
                        (dragOffset.value.y + yMarginPx).roundToInt(),
                    )
                },
        ) {
        // 提醒 / 思考状态气泡：位于球体左侧，不推挤锚点布局
        Box(
            modifier = Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val gapPx = 6.dp.roundToPx()
                val ballPx = ballSizePx.roundToInt()
                layout(0, 0) {
                    val x = -placeable.width - gapPx + (ballPx * 0.14f).roundToInt()
                    val y = (ballPx - placeable.height) / 2
                    placeable.placeRelative(x, y)
                }
            }
        ) {
            AnimatedVisibility(
                visible = bubbleText != null && appeared && !chatOpen,
                enter = fadeIn(tween(200)) + scaleIn(
                    tween(220),
                    initialScale = 0.88f,
                    transformOrigin = TransformOrigin(1f, 0.5f),
                ),
                exit = fadeOut(tween(150)) + scaleOut(
                    tween(150),
                    targetScale = 0.88f,
                    transformOrigin = TransformOrigin(1f, 0.5f),
                ),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                    color = if (showReminderPill) MaterialTheme.colorScheme.inverseSurface else MaterialTheme.colorScheme.secondaryContainer,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .widthIn(max = 200.dp)
                        .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                        .clickable(enabled = showReminderPill) { onReminderTap() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (showReminderPill) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                            )
                        }
                        Text(
                            text = bubbleText.orEmpty(),
                            color = if (showReminderPill) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSecondaryContainer,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(BALL_BASE_SIZE)
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInWindow()
                    val restingCenter = Offset(
                        pos.x + coords.size.width / 2f,
                        pos.y + coords.size.height / 2f,
                    )
                    restingOrbCenterInWindow = restingCenter
                    onOrbCenterInWindow(restingCenter)
                    onOrbVisualSizePx(coords.size.width * placement.restingScale * 0.90f)
                },
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = "智能伙伴智友"
                    stateDescription = when {
                        isThinking -> "后台处理中"
                        showReminderPill -> "有新结果待查看"
                        else -> "待机，点击展开浮窗"
                    }
                }
                .graphicsLayer {
                    val isWobbleActive = !inSubpage && !chatOpen && clampedExternalAlpha > 0.05f
                    val ambientAngle = if (isWobbleActive) ambientAngleState.value else 0f
                    val calmWeight = if (isWobbleActive) calmWeightState.value else 0f
                    val haloPulse = if (isWobbleActive || isThinking) haloPulseState.value else 0f
                    val appearScale = appearScaleState.value
                    val f = flight.value.coerceIn(0f, 1f)
                    val floatDamp = 1f - f * 0.85f
                    val breathScale = 1f + (0.015f * sin(ambientAngle) * calmWeight +
                        (if (isThinking) 0.025f * haloPulse else 0f)) * floatDamp
                    val dockedScale = 32f / 84f
                    val baseScale = lerp(animatedRestingScaleState.value, dockedScale, f)
                    val finalScale = appearScale * baseScale * breathScale
                    scaleX = finalScale * lerp(pressSquishX.value, 1f, f)
                    scaleY = finalScale * lerp(pressSquishY.value, 1f, f)
                    alpha = appearScale * lerp(animatedRestingAlphaState.value, 1f, f) * clampedExternalAlpha

                    val targetCenter = if (latestChatSlotCenter != Offset.Zero) {
                        latestChatSlotCenter
                    } else {
                        Offset(
                            x = (12 + 16 + 16).dp.toPx(),
                            y = statusTopPx + (8 + 29).dp.toPx(),
                        )
                    }
                    val deltaX = if (restingOrbCenterInWindow != Offset.Zero) {
                        targetCenter.x - restingOrbCenterInWindow.x
                    } else {
                        0f
                    }
                    val deltaY = if (restingOrbCenterInWindow != Offset.Zero) {
                        targetCenter.y - restingOrbCenterInWindow.y
                    } else {
                        0f
                    }

                    val floatX = sin(ambientAngle + 0.65f) * 0.9.dp.toPx() * calmWeight * floatDamp
                    val floatY = sin(ambientAngle) * 2.2.dp.toPx() * calmWeight * floatDamp
                    val floatRot = sin(ambientAngle + 0.6f) * 2.0f * calmWeight * floatDamp
                    val sway = sampleSwayOffsetRatio(mood, swayPhase.value)

                    translationX = deltaX * f + floatX + ballSizePx * sway.x * lerp(1f, 0.38f, f)
                    translationY = deltaY * f + floatY + hopOffsetDp.value.dp.toPx() * floatDamp +
                        ballSizePx * sway.y * lerp(1f, 0.38f, f)
                    rotationZ = dragLeanDeg.value * floatDamp + floatRot

                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
        ) {
            // 与壁纸同源的 Material You 低饱和护盾光环 + 后台思考进度弧（隐藏时跳过绘制降低合成开销）
            if (clampedExternalAlpha > 0.005f) {
                MascotBackdropHalo(
                    isThinking = isThinking,
                    hasReminder = showReminderPill,
                    mood = mood,
                    haloPulseProvider = { haloPulseState.value },
                    orbitAngleProvider = { orbitAngleState.value },
                    rippleProgressProvider = { clickRipple.value },
                    modifier = Modifier.matchParentSize(),
                )
            }

            val dynamicOrbTint = MaterialTheme.colorScheme.primary
            if (RiveRuntime.ready) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            RiveAnimationView(context).apply {
                                isClickable = false
                                isFocusable = false
                                val loaded = runCatching {
                                    setRiveResource(
                                        resId = R.raw.assistant_ball,
                                        artboardName = ARTBOARD_NAME,
                                        animationName = null,
                                        stateMachineName = null,
                                        autoplay = false,
                                        fit = Fit.CONTAIN,
                                        alignment = RiveAlignment.CENTER,
                                    )
                                }.onFailure { Log.w(TAG, "按名称加载 Artboard 失败，回退默认", it) }.isSuccess

                                if (!loaded) {
                                    runCatching {
                                        setRiveResource(resId = R.raw.assistant_ball, autoplay = false)
                                    }.onFailure { Log.e(TAG, "加载 Rive 资源失败", it) }
                                }
                                visibility = if (latestExternalAlpha > 0.005f) {
                                    android.view.View.VISIBLE
                                } else {
                                    android.view.View.INVISIBLE
                                }
                                alpha = latestExternalAlpha
                                controller.bind(this, coroutineScope)
                            }
                        },
                        update = { view ->
                            val targetAlpha = clampedExternalAlpha
                            val targetVis = if (targetAlpha > 0.005f) {
                                android.view.View.VISIBLE
                            } else {
                                android.view.View.INVISIBLE
                            }
                            if (view.visibility != targetVis) {
                                view.visibility = targetVis
                                if (targetVis == android.view.View.INVISIBLE) {
                                    runCatching { view.pause() }
                                } else {
                                    runCatching { view.play() }
                                }
                            }
                            if (kotlin.math.abs(view.alpha - targetAlpha) > 0.005f) {
                                view.alpha = targetAlpha
                            }
                        },
                        onRelease = { controller.release() },
                    )
                    // 跟随系统壁纸 Material You 低饱和取色：仅置换蓝球色相/饱和度，白色眼睛与手势保持高对比纯白
                    if (clampedExternalAlpha > 0.005f) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = dynamicOrbTint,
                                radius = size.minDimension * 0.45f,
                                blendMode = BlendMode.Color,
                            )
                        }
                    }
                }
            } else {
                FallbackMascotOrb(
                    mood = mood,
                    isThinking = isThinking,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 手势层：支持轻点展开 3/4 浮窗与轻度自由拖拽（松手贴边，状态切换自动归位）
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(chatOpen, maxDragX, maxDragY) {
                        if (chatOpen) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (latestExternalAlpha < 0.95f) return@awaitEachGesture
                            coroutineScope.launch { pressSquishX.animateTo(1.09f, tween(90)) }
                            coroutineScope.launch { pressSquishY.animateTo(0.89f, tween(90)) }
                            var dragged = false
                            var travelled = Offset.Zero
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val delta = change.position - change.previousPosition
                                if (!dragged) {
                                    travelled += delta
                                    if (travelled.getDistance() > viewConfiguration.touchSlop) dragged = true
                                }
                                if (dragged) {
                                    change.consume()
                                    val next = clampedDragOffset(dragOffset.value + delta, maxDragX, maxDragY)
                                    val lean = (-delta.x * 0.42f).coerceIn(-14f, 14f)
                                    coroutineScope.launch {
                                        dragOffset.snapTo(next)
                                        dragLeanDeg.snapTo(lean)
                                    }
                                }
                            }
                            coroutineScope.launch {
                                pressSquishX.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                            }
                            coroutineScope.launch {
                                pressSquishY.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                            }
                            coroutineScope.launch {
                                dragLeanDeg.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
                            }

                            if (dragged) {
                                val snapped = snapHorizontalEdgeOffset(dragOffset.value, maxDragX, maxDragY)
                                coroutineScope.launch {
                                    dragOffset.animateTo(
                                        targetValue = snapped,
                                        animationSpec = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow),
                                    )
                                }
                            } else {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                coroutineScope.launch {
                                    clickRipple.snapTo(0f)
                                    clickRipple.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                                    clickRipple.snapTo(0f)
                                }
                                coroutineScope.launch {
                                    hopOffsetDp.animateTo(-8f, tween(95, easing = FastOutSlowInEasing))
                                    hopOffsetDp.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                                }
                                val nextMood = resolveTapMood(
                                    currentMood = latestMood,
                                    isThinking = latestIsThinking,
                                    apiConfigured = latestApiConfigured,
                                )
                                mood = nextMood
                                if (nextMood == BallMood.CLICK) {
                                    clickNonce++
                                }
                                if (latestShowReminderPill) latestOnReminderTap() else latestOnTap()
                            }
                        }
                    }
            )
        }
        }
        }
    }
}

/**
 * 与 Material You 壁纸同源的低饱和度衬盘与光环：
 * 深调基底保证白眼/思考手指锐利可辨，外圈与弧线色相自动跟随系统壁纸主题。
 */
@Composable
private fun MascotBackdropHalo(
    isThinking: Boolean,
    hasReminder: Boolean,
    mood: BallMood,
    haloPulseProvider: () -> Float,
    orbitAngleProvider: () -> Float,
    rippleProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val deepCore = remember(scheme.primary) { lerp(scheme.primary, Color(0xFF10141B), 0.56f) }
    val midCore = remember(scheme.primary) { lerp(scheme.primary, Color(0xFF171D28), 0.36f) }
    val rimTint = remember(scheme.primary, scheme.primaryContainer) { lerp(scheme.primary, scheme.primaryContainer, 0.42f) }

    Canvas(modifier = modifier) {
        val haloPulse = haloPulseProvider()
        val orbitAngle = orbitAngleProvider()
        val rippleProgress = rippleProgressProvider()
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.45f
        val thinkingBoost = if (isThinking) 1f else 0f
        val moodHighlight = if (mood == BallMood.CLICK || mood == BallMood.LOOK_AROUND) 0.08f else 0f

        // 外层同源柔和光晕
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.56f to scheme.primaryContainer.copy(alpha = 0.42f + 0.14f * thinkingBoost),
                    0.88f to scheme.primary.copy(alpha = 0.14f + 0.08f * haloPulse * thinkingBoost),
                    1.00f to Color.Transparent,
                ),
                center = center,
                radius = size.minDimension * 0.56f,
            ),
            radius = size.minDimension * 0.56f,
            center = center,
        )

        // 核心同源深调衬盘，保证高对比白色眼睛/手势轮廓
        val coreAlpha = 0.64f + 0.16f * thinkingBoost + moodHighlight
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to deepCore.copy(alpha = (coreAlpha + 0.08f).coerceAtMost(0.88f)),
                    0.70f to midCore.copy(alpha = coreAlpha),
                    0.96f to scheme.primary.copy(alpha = (coreAlpha - 0.18f).coerceAtLeast(0.28f)),
                    1.00f to rimTint.copy(alpha = 0.16f),
                ),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )

        // 精细同源边缘轮廓
        drawCircle(
            color = rimTint.copy(alpha = 0.55f + 0.25f * thinkingBoost + (if (hasReminder) 0.2f else 0f)),
            radius = radius - 0.8.dp.toPx(),
            center = center,
            style = Stroke(width = 1.6.dp.toPx()),
        )

        // 后台思考运行进度弧
        if (isThinking) {
            val waveR = radius * (1.01f + 0.12f * haloPulse)
            drawCircle(
                color = scheme.primary.copy(alpha = 0.30f * (1f - haloPulse * 0.6f)),
                radius = waveR,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )
            rotate(degrees = orbitAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.00f to Color.Transparent,
                        0.50f to scheme.primary.copy(alpha = 0.90f),
                        0.85f to scheme.primaryContainer.copy(alpha = 0.95f),
                        1.00f to Color.Transparent,
                        center = center,
                    ),
                    startAngle = 0f,
                    sweepAngle = 215f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius - 2.dp.toPx(), center.y - radius - 2.dp.toPx()),
                    size = Size((radius + 2.dp.toPx()) * 2f, (radius + 2.dp.toPx()) * 2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }

        if (rippleProgress in 0.01f..0.99f) {
            val rippleR = radius * (0.94f + 0.26f * rippleProgress)
            drawCircle(
                color = scheme.primary.copy(alpha = 0.52f * (1f - rippleProgress)),
                radius = rippleR,
                center = center,
                style = Stroke(width = 2.2.dp.toPx()),
            )
        }
    }
}

private class OrbAmbientStates(
    val ambientAngle: State<Float>,
    val orbitAngle: State<Float>,
    val haloPulse: State<Float>,
)

private val ZeroFloatState: State<Float> = mutableFloatStateOf(0f)

@Composable
private fun rememberOrbAmbientStates(active: Boolean): OrbAmbientStates {
    if (!active) {
        return remember {
            OrbAmbientStates(
                ambientAngle = ZeroFloatState,
                orbitAngle = ZeroFloatState,
                haloPulse = ZeroFloatState,
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "ballAmbient")
    val ambientAngle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambientAngle",
    )
    val orbitAngle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbitAngle",
    )
    val haloPulse = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "haloPulse",
    )
    return remember(ambientAngle, orbitAngle, haloPulse) {
        OrbAmbientStates(ambientAngle, orbitAngle, haloPulse)
    }
}

/** Rive 运行时不可用时的纯 Compose 同源低饱和兜底“智友”球 */
@Composable
private fun FallbackMascotOrb(
    mood: BallMood,
    isThinking: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val infinite = rememberInfiniteTransition(label = "fallbackOrb")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val bob by infinite.animateFloat(
        initialValue = -2f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bob",
    )

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f + bob.dp.toPx())
        val radius = size.minDimension * 0.42f
        val eyeOpen = when {
            isThinking -> 0.55f
            mood == BallMood.CLICK -> 0.65f
            else -> 1f - 0.14f * pulse
        }
        val eyeShift = if (mood == BallMood.LOOK_AROUND) 0.10f else 0f
        drawCompanionOrb(
            primaryColor = scheme.primary,
            primaryContainerColor = scheme.primaryContainer,
            orbRadius = radius,
            center = center,
            eyeOpenFraction = eyeOpen,
            eyeShiftXFraction = eyeShift,
            showRimGlow = false,
        )
        if (isThinking) {
            val handAngle = -20f + 16f * pulse
            rotate(degrees = handAngle, pivot = center) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(center.x - radius * 1.06f, center.y - radius * 0.14f),
                    size = Size(radius * 0.28f, radius * 0.14f),
                    cornerRadius = CornerRadius(radius * 0.07f, radius * 0.07f),
                )
            }
        }
    }
}
