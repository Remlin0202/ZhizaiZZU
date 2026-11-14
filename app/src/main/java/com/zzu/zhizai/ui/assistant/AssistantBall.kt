package com.zzu.zhizai.ui.assistant

import android.util.Log
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.controllers.RiveFileController
import app.rive.runtime.kotlin.core.Alignment as RiveAlignment
import app.rive.runtime.kotlin.core.Direction
import app.rive.runtime.kotlin.core.Fit
import app.rive.runtime.kotlin.core.LinearAnimationInstance
import app.rive.runtime.kotlin.core.Loop
import app.rive.runtime.kotlin.core.PlayableInstance
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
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
 * “灵犀”悬浮小球的情绪状态。
 *
 * 与 Rive 文件里的动画名一一对应：
 * IDLE → idle（常驻循环，中性姿态）、LOOK_AROUND → lookAround、
 * CLICK → click、THINKING_START → start_thinking、THINKING_LOOP → thinking（循环）。
 *
 * 为什么 IDLE 也必须有动画：Rive 渲染器在「没有任何动画实例」时会主动 `stopThread()`
 * 停掉渲染线程，TextureView 只剩上一帧缓冲，容易冻结成残缺画面（典型症状：圆盘还在、
 * 眼睛没了）。常驻的 idle 循环既能保证渲染线程持续出帧，也顺手把姿态按回中性帧。
 *
 * 为什么没有“退出动画”状态：美术没有为各段动画做退场过渡，所有表情播完 / 被打断
 * 都直接跳回 IDLE，由 idle 的第 0 帧（中性姿态）接住。这也意味着 idle 必须给
 * 每一个会被表情改动过的属性都打上关键帧，否则会残留上一个表情的值。
 */
enum class BallMood {
    IDLE,
    LOOK_AROUND,
    CLICK,
    THINKING_START,
    THINKING_LOOP,
}

/** Rive 文件内的 Artboard 名称（见 app/src/main/res/raw/assistant_ball.riv） */
private const val ARTBOARD_NAME = "Artboard 1"

/**
 * 用来「倒放复位」的动画。
 *
 * 逐帧核对过这个 .riv 的首末帧：
 * - lookAround / click 的末帧本身就是中性姿态，播完可以直接停；
 * - 只有 start_thinking 的末帧是「钩状眼 + 抬手」，而它的**首帧才是中性姿态**，
 *   并且它是唯一同时打了眼睛和抬手骨骼的动画，所以倒放它能把两者一起还原。
 *   （新资产可以直接跳 idle，这条路径只用于“表情被点击/思考打断”的过渡）
 */
private const val HANDOFF_ANIM = "start_thinking"

/**
 * 常驻待机动画（循环播放，每一帧都是中性姿态）。
 *
 * 美术侧约定，缺一不可：
 * 1. 首末帧一致，循环起来看不出接缝；
 * 2. **给所有会被表情改动的属性打关键帧**（至少眼睛骨骼 + 抬手骨骼），
 *    这样任何时刻切回 idle 都会立刻回到中性姿态，不再依赖"倒放复位"；
 * 3. 时长适中（1~4s）：太短会让眨眼/呼吸过于密集，太长则意味着两次 lookAround 之间
 *    的间隔被拉得很长——待机小表情是按“idle 走完一圈”的概率触发的，见 [LOOK_AROUND_PERCENT]。
 */
private const val IDLE_ANIM = "idle"

/** idle 每循环走完一圈，有多大概率插播一次 lookAround（百分比） */
private const val LOOK_AROUND_PERCENT = 20

/** 等一圈 idle 的上限：超过这个时间没收到循环事件，就退回定时随机，避免小球彻底不动 */
private const val IDLE_LOOP_TIMEOUT_MS = 30_000L

/**
 * `click` 的摇晃包络（33 点，覆盖 2.5s 全片，间距 78ms）。
 *
 * 来源是实测而不是拍脑袋：把资产按秒 scrub 成每帧一圈，统计“两眼连线倾角”随时间的曲线
 * （`.riveprobe/sway_frames.mjs` → `sheet5_click.png` / `measure5.log`），
 * 减去静止基线、按峰值归一化到 ±1 后再等距重采样。
 *
 * 实测节奏：0.45s 头摆向一侧 → 0.85s 甩向另一侧 → 1.2s 再摆 → 1.5s 再甩 →
 * 2.05s 之后回到中性并保持。尾部那几个 0 就是这么来的，摇晃会自然收手，不会拖尾。
 *
 * 符号约定：**正值 = 与摆头同向（屏幕上向右）**，所以这里的数字是实测倾角取反后的结果——
 * 头往右摆时小球也往右偏，看起来才是被头带着晃，而不是反着顶。
 */
private val CLICK_SWAY = floatArrayOf(
    0.000f, +0.156f, +0.347f, +0.481f, +0.637f, +0.852f,
    +0.979f, +0.888f, +0.448f, -0.166f, -0.586f, -0.656f,
    -0.338f, +0.243f, +0.773f, +0.982f, +0.934f, +0.661f,
    +0.153f, -0.414f, -0.372f, +0.082f, +0.296f, +0.384f,
    +0.349f, +0.161f, +0.020f, +0.001f, +0.001f, +0.001f,
    +0.001f, +0.001f, 0.000f,
)

/**
 * `lookAround` 的摇晃包络（25 点，覆盖 4.0s 全片，间距 167ms）。
 *
 * 这段不是来回摆，而是“偏头看过去 → 停住 → 收回来”：0.5s 内偏到位，
 * 之后一直保持（包络走平在 +1），3.2s 起用 0.8s 收回中性。
 * 符号同上：头部朝右上偏，小球也朝右上偏（`axisDeg = 30`）。
 */
private val LOOK_AROUND_SWAY = floatArrayOf(
    0.000f, +0.076f, +0.209f, +0.477f, +0.761f, +0.896f,
    +0.945f, +0.951f, +0.951f, +0.951f, +0.951f, +0.951f,
    +0.979f, +0.997f, +0.997f, +0.979f, +0.951f, +0.951f,
    +0.951f, +0.930f, +0.816f, +0.542f, +0.237f, +0.070f,
    0.000f,
)

/**
 * “摇头联动”参数：面部摆头时，整个小球跟着做低幅晃动。
 *
 * 为什么用位移而不是旋转：小球本体是一整块纯色圆，圆自己旋转在视觉上几乎看不出来
 * （只有眼睛会倾斜），而一点点位移立刻能读出“在摇”——这才是想要的活力感。
 *
 * 为什么用包络表而不是正弦：正弦假设“匀速来回”，可资产里 click 前 2s 摆得很急、
 * 最后 0.5s 已经不动了；lookAround 则是“偏头-保持-收回”。按正弦摇会和脸错拍
 * （表现就是“先剧烈抖两下、然后小球才开始摇头”），照实测曲线走才真正同频。
 */
private data class SwaySpec(
    /** 片段**播放**时长（毫秒），与包络的时间跨度一致；美术改时长后要重新采样包络 */
    val durationMs: Int,
    /** 摇晃方向：0 = 水平；正值 = 逆时针向上抬（lookAround 的摆头平面是水平上抬 30°） */
    val axisDeg: Float,
    /** 幅度，占小球尺寸的比例 */
    val amplitude: Float,
    /** 归一化到 ±1 的位移包络，首尾必须为 0 */
    val curve: FloatArray,
    /**
     * 资产里这段动画的 `speed`。Rive 的 `speed` 会乘在播放速率上：
     * `durationMs` 是**播放**时长，动画自身的时间轴长度 = `durationMs * speed`。
     * `lookAround` 在资产里 speed = 0.8，所以 240 帧（4.0s 动画时间）实际要播 5.0s。
     * 注意 `LinearAnimationInstance.getEffectiveDurationInSeconds()` **不含** speed 倍率，
     * 交叉校验时要用 `durationMs * speed` 去比。
     */
    val speed: Float = 1f,
) {
    /** 线性插值取包络上 `progress`（0~1）处的值 */
    fun sample(progress: Float): Float {
        if (curve.size < 2) return 0f
        val p = progress.coerceIn(0f, 1f)
        val pos = p * (curve.size - 1)
        val lo = pos.toInt().coerceIn(0, curve.size - 2)
        val f = pos - lo
        return curve[lo] * (1f - f) + curve[lo + 1] * f
    }
}

/** 各表情对应的摇晃参数（只有带“摆头”动作的两段表情才有） */
private val SWAY_SPECS = mapOf(
    BallMood.CLICK to SwaySpec(
        durationMs = 2_500,
        axisDeg = 0f,
        amplitude = 0.06f,
        curve = CLICK_SWAY,
    ),
    BallMood.LOOK_AROUND to SwaySpec(
        // 240 帧 @60fps = 4.0s 动画时间，但资产里 speed = 0.8 ⇒ 实际播 5.0s
        durationMs = 5_000,
        axisDeg = 30f,
        amplitude = 0.06f,
        curve = LOOK_AROUND_SWAY,
        speed = 0.8f,
    ),
)

/** 小球基准尺寸：固定不变，切换对话页时只做缩放，避免 TextureView 重建 Surface */
private val BALL_SIZE = 92.dp

private const val TAG = "AssistantBall"

/**
 * Rive 原生库加载结果。
 * 若某些设备/模拟器加载 so 失败，悬浮球降级为透明占位，避免整个 App 启动即崩溃。
 */
object RiveRuntime {
    @Volatile
    var ready: Boolean = false
}

/**
 * 对 legacy [RiveAnimationView] 的极薄封装，只负责五件事：
 * 1. 绑定/解绑视图与停止事件监听；
 * 2. 播放指定线性动画（先清掉旧实例，避免多段动画叠加）；
 * 3. 把“动画自然播完”转换成挂起调用，方便上层用协程串起状态机；
 * 4. 用常驻 `idle` 循环承载“静置”状态（见 [toIdle]，**不要让 artboard 进入无动画状态**）；
 * 5. 维护“姿态是否脏”，在打断表情时用**倒放动画**做一次过渡复位。
 *
 * 之所以用 legacy API 而不是 app.rive 包下的新 Compose API：新 API 只暴露状态机，
 * 没有线性动画的播放入口，而本项目的 5 段表情都是线性动画。
 */
@Suppress("DEPRECATION")
internal class BallRiveController {

    private var view: RiveAnimationView? = null

    /** 当前正在等待“播完”回调的动画名，用于过滤掉 stop() 产生的陈旧事件（会被渲染线程读） */
    @Volatile
    private var awaitedName: String? = null

    /**
     * 姿态是否脏。
     *
     * Rive 的线性动画是「逐帧往 artboard 上写属性」的，stop() 只是移除动画实例，
     * 不会把属性复位。因此循环动画停在中间帧时，抬手/睁眼这类属性会一直保留在界面上
     * （典型症状：思考结束后“托手”动作留在原地、眼睛变成钩状看起来像没渲染）。
     * 这里记录“姿态可能残留”，下一次播放前倒放动画复位。
     *
     * 注：现在正常的“回中性姿态”由常驻 idle 循环负责（见 [toIdle]），
     * 这套倒放机构只在打断表情时做一次过渡，以及没有 idle 的旧资产里兜底。
     */
    var poseDirty: Boolean = false
        private set

    /** 用 CONFLATED 通道传递“播完”事件，避免陈旧事件堆积导致状态机提前推进 */
    private val stopChannel = Channel<String>(Channel.CONFLATED)
    private val stops = stopChannel.receiveAsFlow()

    /**
     * 循环动画“走完一圈”的事件流。
     *
     * 待机小表情靠它驱动：`idle` 每转完一圈就收到一次，上层据此掷 [LOOK_AROUND_PERCENT]
     * 决定要不要插播 `lookAround`。用事件而不是定时器，节奏才能贴着美术给的 idle 时长。
     */
    private val loopChannel = Channel<String>(Channel.CONFLATED)

    /** 等下一圈循环结束；超时返回 null（例如资产被改成状态机，不会再收到循环事件） */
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

    fun bind(riveView: RiveAnimationView) {
        if (view === riveView) return
        view?.let { runCatching { it.unregisterListener(listener) } }
        view = riveView
        runCatching { riveView.registerListener(listener) }
            .onFailure { Log.w(TAG, "注册 Rive 监听失败", it) }
    }

    fun release() {
        view?.let { runCatching { it.unregisterListener(listener) } }
        view = null
        awaitedName = null
    }

    /** 是否已经把文件内的动画/状态机清单打印到日志（便于首次联调排查） */
    private var capabilitiesLogged = false

    /**
     * 最近一次 [play] 启动的动画片段时长（毫秒），读不到为 null。
     *
     * 摇晃联动要和面部摆头同节拍，而每段表情的时长是美术定的、随时会改，
     * 所以不写死：`play()` 是同步的，返回时新实例已经进了 `controller.animations`，
     * 直接从实例上读实际时长即可。
     */
    var lastClipDurationMs: Long? = null
        private set

    /**
     * 播放一段动画；[loop] 传 [Loop.ONESHOT] 表示单次播放。
     *
     * 优先按“线性动画”播放；若 Rive 文件里没有同名动画（例如作者把表情做成了状态机的状态），
     * 则退化为状态机输入驱动，保证在两种建模方式下都能出画面。
     *
     * @return true 表示确实启动了动画实例（`idle` 的可用性判断依赖它）
     */
    fun play(name: String, loop: Loop, direction: Direction = Direction.AUTO): Boolean {
        val riveView = view ?: return false
        val artboard = runCatching { riveView.controller.activeArtboard }.getOrNull()
        val animationNames = runCatching { artboard?.animationNames ?: emptyList() }
            .getOrDefault(emptyList())
        val stateMachineNames = runCatching { artboard?.stateMachineNames ?: emptyList() }
            .getOrDefault(emptyList())

        if (!capabilitiesLogged && artboard != null) {
            capabilitiesLogged = true
            Log.i(
                TAG,
                "Rive 资源就绪 artboard=${artboard.name} " +
                    "animations=$animationNames stateMachines=$stateMachineNames"
            )
        }

        // 动画名大小写不敏感：美术可能导出成 "idle" / "Idle" / "IDLE"
        val resolvedName = animationNames.firstOrNull { it.equals(name, ignoreCase = true) }

        return runCatching {
            when {
                artboard == null || resolvedName != null -> {
                    riveView.stop() // 清掉旧实例，避免上一段动画继续叠加影响姿态
                    riveView.play(resolvedName ?: name, loop = loop, direction = direction)
                    // 顺带记下片段时长，供摇头联动对齐节拍（拿不到就保持 null，由调用方兜底）
                    lastClipDurationMs = runCatching {
                        riveView.controller.animations.firstOrNull()
                            ?.let { it as LinearAnimationInstance }
                            ?.effectiveDurationInSeconds
                            ?.let { (it * 1_000f).toLong().coerceAtLeast(1L) }
                    }.getOrNull()
                    true
                }

                stateMachineNames.isNotEmpty() -> {
                    val stateMachine = stateMachineNames.first()
                    riveView.play(
                        stateMachine,
                        loop = Loop.LOOP,
                        direction = Direction.AUTO,
                        isStateMachine = true
                    )
                    riveView.fireState(stateMachine, name)
                    true
                }

                else -> {
                    Log.w(TAG, "找不到动画 $name（文件内可用动画：$animationNames）")
                    false
                }
            }
        }.onFailure { Log.w(TAG, "播放动画 $name 失败", it) }
            .getOrDefault(false)
    }

    /**
     * 强制停掉所有动画实例（**仅在没有 idle 动画的旧资产里兜底**）。
     *
     * 正常路径不要用它：停成“无动画”之后渲染线程会停摆，画面可能冻成残帧。
     */
    fun stopAll() {
        awaitedName = null
        view?.let { runCatching { it.stop() } }
    }

    /**
     * 回到常驻 idle 循环（中性姿态）。
     *
     * 这是现在唯一“让小球安静下来”的方式：不让 Artboard 进入无动画状态，
     * 既避免渲染线程停摆造成的残帧（眼睛消失），也顺手把上一段表情留下的姿态按回中性帧。
     * 如果资产里还没有 idle 动画，退回旧逻辑（倒放复位 → 兜底重建），保证不崩。
     */
    suspend fun toIdle() {
        // Compose 首帧时序：LaunchedEffect 可能早于 AndroidView 的 factory 绑定，
        // 这里短暂等待一下，避免小球第一帧就错过 idle 起播（之后就再也没有机会了）。
        if (view == null) {
            withTimeoutOrNull(1_000) {
                while (view == null) delay(16)
            }
        }
        if (view == null) return

        if (play(IDLE_ANIM, Loop.LOOP)) {
            poseDirty = false
            return
        }
        Log.w(TAG, "资产里没有 $IDLE_ANIM 动画，退回 stopAll()：画面可能出现残帧")
        if (poseDirty) settleIfDirty() else stopAll()
    }

    /**
     * 把 Artboard 重建回文件里的默认姿态（**兜底手段**）。
     *
     * 注意：这不是首选方案。`RiveArtboardRenderer.advance()` 在没有任何动画播放时会主动
     * `stopThread()` 停掉渲染线程，`reset()` 内部是 stop → 重新 selectArtboard → start，
     * 之后往往只剩一帧能画出来；一旦这一帧没画成，TextureView 就冻在上一帧的残留姿态上。
     * 所以正常路径一律用 [rewindToNeutral]（靠动画本身出帧），这里只在拿不到动画实例时兜底。
     */
    fun resetToDefault() {
        val riveView = view ?: return
        awaitedName = null
        while (stopChannel.tryReceive().isSuccess) { /* drain */ }
        runCatching {
            riveView.reset()
            // reset() 内部是按「文件里的第一个 artboard」重建的，这里确保回到我们指定的画板
            if (riveView.controller.activeArtboard?.name != ARTBOARD_NAME) {
                riveView.controller.selectArtboard(ARTBOARD_NAME)
            }
        }.onSuccess {
            poseDirty = false
        }.onFailure {
            Log.w(TAG, "重建 Artboard 复位姿态失败", it)
        }
    }

    fun markPoseDirty() {
        poseDirty = true
    }

    /**
     * 当前是否有动画实例正在播放（含循环动画）。
     *
     * rive-android 11.x 中 `controller.animations` 只包含「活跃」实例：
     * oneshot 播完或被 stop() 后会立即从列表移除。
     *
     * 注意：引入常驻 idle 循环之后这里几乎恒为 true，不能再拿它判断“是否打断了表情”，
     * 判断依据请用情绪状态（`mood != BallMood.IDLE`）。
     */
    val hasActiveAnimation: Boolean
        get() = runCatching { view?.controller?.animations?.isNotEmpty() == true }
            .getOrDefault(false)

    /**
     * 把姿态“倒放”回中性帧。
     *
     * 思路：`start_thinking` 的首帧就是文件里的中性姿态，倒放它等价于把「抬手 + 钩状眼」
     * 沿原关键帧退回去。因为是真正的动画在播，渲染线程全程在出帧，不会出现
     * “复位了但没画出来”的冻屏问题。
     *
     * 实现要点（rive-android 11.x 语义，已逐字节码核对）：
     * - `controller.animations` 只含活跃实例，oneshot 播完/stop() 后即刻移除，
     *   所以**不能**指望找到之前播放过的旧实例（旧实现因此恒失败、恒退化为 reset() 冻帧）；
     * - `play(name, BACKWARDS)` 对不在活跃列表中的新实例会自动 `time = endTime`，
     *   即从末帧开始倒放，正是我们需要的行为；
     * - play() 在主线程同步返回后新实例已进入活跃列表，此时再把时间拨到 35% 处，
     *   跳过该动画后半段「抬手静止」区间，视觉效果是手直接利落放下、眼睛复原。
     *
     * @return true 表示倒放完成，姿态已回到中性帧
     */
    suspend fun rewindToNeutral(timeoutMs: Long = 1_200L): Boolean {
        val riveView = view ?: return false
        // 先清空等待目标，让 play() 内部 stop() 产生的陈旧 stop 事件被过滤掉
        awaitedName = null
        play(HANDOFF_ANIM, Loop.ONESHOT, Direction.BACKWARDS)
        // play() 同步返回后，新实例已在活跃列表中；把时间从末尾拨到 35% 处再倒放。
        // 最多有一帧按 endTime 渲染，而那一帧本就是当前冻结的残帧姿态，视觉无跳变。
        runCatching {
            val instance = riveView.controller.animations.firstOrNull { it.name == HANDOFF_ANIM }
            val end = instance?.endTime ?: 0f
            if (instance != null && end > 0f) instance.time(end * 0.35f)
        }.onFailure { Log.w(TAG, "调整倒放起点失败", it) }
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

    /** 姿态残留时还原到中性帧；还原不了才退回到重建 Artboard */
    suspend fun settleIfDirty() {
        if (!poseDirty) return
        val rewound = runCatching { rewindToNeutral() }.getOrDefault(false)
        if (!rewound) resetToDefault()
        poseDirty = false
    }

    /**
     * 播放一段单次动画并挂起等待它播完（或超时）。
     * 用于“start_thinking 播完 → 切到 thinking 循环”这类串行编排。
     *
     * @return true 表示自然播完；false 表示超时或被取消
     */
    suspend fun playAndWait(
        name: String,
        loop: Loop,
        timeoutMs: Long,
        direction: Direction = Direction.AUTO,
    ): Boolean {
        // 先清空等待目标，让 play() 内部 stop() 产生的陈旧 stop 事件被过滤掉
        awaitedName = null
        play(name, loop, direction)
        return awaitPlayEnd(name, timeoutMs)
    }

    /**
     * 起播一段动画，并清空“等待播完”的目标（等价于 [playAndWait] 的前半段）。
     *
     * 给“先起播、读时长、再 [awaitPlayEnd]”的调用方用（摇头联动就是这种用法）：
     * 先把 [awaitedName] 置空，才能过滤掉 play() 内部 stop() 产生的陈旧 stop 事件。
     */
    fun start(name: String, loop: Loop, direction: Direction = Direction.AUTO): Boolean {
        awaitedName = null
        return play(name, loop, direction)
    }

    /**
     * 等当前正在播的 [name] 自然播完（**不重新起播**）。
     *
     * 从 [playAndWait] 里拆出来是为了“边播边干别的”：摇头联动需要先把动画起播、
     * 读到片段时长、起一个摇摆协程，然后才在这里挂起收尾。
     *
     * @return true 表示自然播完；false 表示超时或被取消（姿态会停在中间帧，标记为脏）
     */
    suspend fun awaitPlayEnd(name: String, timeoutMs: Long): Boolean {
        while (stopChannel.tryReceive().isSuccess) { /* drain */ }
        awaitedName = name
        var completed = false
        try {
            completed = withTimeoutOrNull(timeoutMs) { stops.first() } != null
        } finally {
            // 超时或协程被取消（状态被更高优先级打断）时，动画实例还在半路，姿态一定残留
            if (!completed) poseDirty = true
        }
        return completed
    }
}

/**
 * 驱动一次摇晃：让进度在包络的时间跨度内从 0 线性走到 1。
 *
 * 用线性缓动而不是弹簧/缓出：位移波形本身已经是实测包络（见 [SWAY_SPECS]），
 * 节拍必须严格贴着动画片段走，任何额外的缓动都会让摇摆和摆头错位。
 *
 * @param spec 摇摆参数，`durationMs` 就是包络的时间跨度
 * @param actualClipMs 运行时读到的片段时长，仅用于发现“资产改了时长但包络没重采样”
 */
private suspend fun driveSway(
    progress: Animatable<Float, AnimationVector1D>,
    spec: SwaySpec,
    actualClipMs: Long?,
) {
    val expectedClipMs = spec.durationMs * spec.speed
    if (actualClipMs != null && abs(actualClipMs - expectedClipMs) > expectedClipMs * 0.15f) {
        Log.w(
            TAG,
            "动画实测 ${actualClipMs}ms、包络基准 ${expectedClipMs.toLong()}ms（播放 ${spec.durationMs}ms × speed ${spec.speed}）" +
                "相差超过 15%，节拍会错位——请重跑 .riveprobe/sway_frames.mjs 采样 CLICK_SWAY / LOOK_AROUND_SWAY",
        )
    }
    progress.snapTo(0f)
    progress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = spec.durationMs, easing = LinearEasing),
    )
}

/**
 * 右下角悬浮的“灵犀”小球。
 *
 * 交互约定：
 * - 静置时始终播常驻 `idle` 循环；idle 每转完一圈有 20% 概率插播一次 `lookAround`，播完回 idle；
 * - 点击播放 click 并回调 [onTap]（由宿主决定打开对话页还是引导配置 API Key）；
 * - AI 思考时先播 start_thinking，播完切 thinking 循环；思考结束**直接跳回 idle**（资产没有退场动画）；
 * - 可拖拽，但只允许在屏幕内、底栏上方活动；对话页展开时固定悬浮在输入区上方。
 */
@Suppress("DEPRECATION")
@Composable
fun AssistantBallOverlay(
    appGraph: AppGraph,
    chatOpen: Boolean,
    containerSize: IntSize,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
) {
    val controller = remember { BallRiveController() }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val isThinking by appGraph.agentEngine.isThinking.collectAsStateWithLifecycle()

    var mood by remember { mutableStateOf(BallMood.IDLE) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var appeared by remember { mutableStateOf(false) }

    // 摇头联动：这里只存“进度”（0→1），真正的位移在绘制阶段按正弦算（见下方 graphicsLayer），
    // 这样每帧只触发重绘、不触发重组，120Hz 上也不掉帧。
    val swayPhase = remember { Animatable(0f, Float.VectorConverter) }

    // 小球基准尺寸固定，切换对话页时只做缩放而不是改尺寸：
    // TextureView 尺寸变化会重建 Surface，若此时没有动画在播，容易出现空白/残缺帧（“眼睛渲染失败”）。
    val ballScale by animateFloatAsState(
        targetValue = if (chatOpen) 0.72f else 1f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "ballScale"
    )
    val bottomGap by animateDpAsState(
        targetValue = if (chatOpen) 150.dp else 92.dp,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "ballBottomGap"
    )
    val appearScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "ballAppear"
    )

    // 入场动画
    LaunchedEffect(Unit) {
        delay(120)
        appeared = true
    }

    // 对话页展开时，把拖拽偏移平滑收回，避免小球被“拖丢”在屏幕角落
    LaunchedEffect(chatOpen) {
        if (chatOpen) dragOffset = Offset.Zero
    }

    // 智能体思考状态 → 小球情绪
    LaunchedEffect(isThinking) {
        if (isThinking) {
            // 只有打断了一段正在播的表情才需要打脏；从 IDLE 进来时姿态本来就是中性帧，
            // 不用额外复位（否则首次思考会白白触发一次重建 Artboard）
            if (mood != BallMood.IDLE) controller.markPoseDirty()
            mood = BallMood.THINKING_START
        } else if (mood == BallMood.THINKING_START || mood == BallMood.THINKING_LOOP) {
            // 资产里没有思考的退场动画，所以直接跳回 idle：idle 第 0 帧就是中性姿态。
            // 仍先打脏标记——万一 idle 缺关键帧、或走的是没有 idle 的旧资产，兜底路径还能倒放复位。
            controller.markPoseDirty()
            mood = BallMood.IDLE
        }
    }

    // 情绪 → Rive 播放指令
    LaunchedEffect(mood) {
        when (mood) {
            BallMood.IDLE -> {
                // 常驻 idle 循环：⚠ 不要改回 stopAll()。
                // 停成“无动画”会让渲染线程停摆，画面冻结在残缺帧上（典型症状：眼睛消失），
                // 而 idle 循环既能持续出帧，也把姿态按回中性帧。
                controller.toIdle()

                // 待机小表情：idle 每走完一圈，按 LOOK_AROUND_PERCENT 的概率插播一次 lookAround，
                // 播完回 IDLE 继续循环；没抽中就什么都不做，让 idle 自己接着转。
                while (true) {
                    if (controller.awaitLoopEnd(IDLE_LOOP_TIMEOUT_MS) == null) {
                        // 收不到循环事件（状态机化 / idle 时长异常）：退回定时随机，别让小球彻底不动
                        delay(Random.nextLong(6_000L, 14_000L))
                    }
                    // 用 StateFlow 的当前值而不是 composition 时捕获的局部变量，避免读到过期状态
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
                // 若姿态残留（例如刚被打断的思考循环），先用倒放把抬手/钩状眼还原
                controller.settleIfDirty()
                // 先起播，才能从实例上读到片段时长（只用于核对包络是否过期）；随后起摇摆协程
                controller.start("lookAround", Loop.ONESHOT)
                val swayJob = SWAY_SPECS[BallMood.LOOK_AROUND]?.let { spec ->
                    launch { driveSway(swayPhase, spec, controller.lastClipDurationMs) }
                }
                controller.awaitPlayEnd("lookAround", 8_000)
                swayJob?.cancelAndJoin()
                swayPhase.snapTo(0f)
                if (mood == BallMood.LOOK_AROUND) mood = BallMood.IDLE
            }

            BallMood.CLICK -> {
                controller.settleIfDirty()
                controller.start("click", Loop.ONESHOT)
                val swayJob = SWAY_SPECS[BallMood.CLICK]?.let { spec ->
                    launch { driveSway(swayPhase, spec, controller.lastClipDurationMs) }
                }
                controller.awaitPlayEnd("click", 5_000)
                swayJob?.cancelAndJoin()
                swayPhase.snapTo(0f)
                if (mood == BallMood.CLICK) mood = BallMood.IDLE
            }

            BallMood.THINKING_START -> {
                // 这里不复位：start_thinking 的末帧就是要衔接 thinking 循环的姿态
                controller.settleIfDirty()
                controller.playAndWait("start_thinking", Loop.ONESHOT, 2_500)
                if (mood == BallMood.THINKING_START) mood = BallMood.THINKING_LOOP
            }

            BallMood.THINKING_LOOP -> {
                controller.play("thinking", Loop.LOOP)
                // 循环被打断时姿态一定停在中间帧，但打脏标记由 isThinking 监听负责，
                // 这里不再重复置脏，避免和下一个情绪的 settleIfDirty() 抢先后
                awaitCancellation()
            }
        }
    }

    val ballSizePx = with(density) { BALL_SIZE.toPx() }
    val edgePx = with(density) { 16.dp.toPx() }
    val bottomGapPx = with(density) { bottomGap.toPx() }
    val maxDragX = -(containerSize.width - ballSizePx - edgePx).coerceAtLeast(0f)
    val maxDragY = -(containerSize.height - ballSizePx - bottomGapPx - edgePx).coerceAtLeast(0f)

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(end = 12.dp, bottom = bottomGap)
            .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
            .size(BALL_SIZE)
            .graphicsLayer {
                val scale = appearScale * ballScale
                scaleX = scale
                scaleY = scale
                alpha = appearScale
                // 摇头联动：小球跟着面部摆头做同频位移（幅度见 SWAY_SPECS，约 6% 球径）。
                // 进度在这里读 Animatable 的当前值——绘制期读取只触发重绘，不触发重组。
                val spec = SWAY_SPECS[mood]
                val p = swayPhase.value
                if (spec != null && p > 0f && p < 1f) {
                    // 用实测包络而不是正弦：摆头的快慢在片段里并不均匀
                    val amp = ballSizePx * spec.amplitude * spec.sample(p)
                    val rad = spec.axisDeg * PI.toFloat() / 180f
                    translationX = amp * cos(rad)
                    translationY = -amp * sin(rad) // Compose 的 Y 轴朝下，逆时针向上取负
                }
                // 以右下角为缩放原点，切到对话页时向角落收拢而不是整体位移
                transformOrigin = TransformOrigin(1f, 1f)
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                if (!RiveRuntime.ready) {
                    // 原生库不可用时降级为透明占位，点击/拖拽仍可用。
                    // 打日志是必须的：否则“球不见了”会静默发生，只能靠猜（2026-11-14 踩过一次）。
                    Log.w(TAG, "RiveRuntime 未就绪（ZhizaiApplication 里没调 Rive.init？），悬浮球降级为透明占位")
                    View(context)
                } else {
                    RiveAnimationView(context).apply {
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
                        }.onFailure { Log.w(TAG, "按名称加载 Artboard 失败，回退到默认画板", it) }.isSuccess

                        if (!loaded) {
                            runCatching {
                                setRiveResource(resId = R.raw.assistant_ball, autoplay = false)
                            }.onFailure { Log.e(TAG, "加载 Rive 资源失败", it) }
                        }
                        controller.bind(this)
                    }
                }
            },
            onRelease = { controller.release() }
        )

        // 手势层：盖在 Rive 的 TextureView 之上，避免视图层吞掉触摸事件
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(chatOpen, maxDragX, maxDragY) {
                    if (chatOpen) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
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
                                dragOffset = Offset(
                                    (dragOffset.x + delta.x).coerceIn(maxDragX, 0f),
                                    (dragOffset.y + delta.y).coerceIn(maxDragY, 0f)
                                )
                            }
                        }
                        if (!dragged) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            // 只有确实打断了正在播的表情（姿态可能停在中间帧）才标脏；
                            // 停在 idle 时姿态本就中性，标脏会让 click 前白跑一次倒放（抬手闪变）。
                            // 注意别用 hasActiveAnimation 判断：常驻 idle 循环让那个值恒为 true。
                            if (mood != BallMood.IDLE) controller.markPoseDirty()
                            mood = BallMood.CLICK
                            onTap()
                        }
                    }
                }
        )
    }
}
