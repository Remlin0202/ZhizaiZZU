package com.zzu.zhizai.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.data.prefs.AppFeature
import com.zzu.zhizai.ui.assistant.ZhiyouMiniAvatar
import com.zzu.zhizai.ui.components.DockLayoutMode
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

internal const val ONBOARDING_STEP_COUNT = 4

internal data class SplashChoreography(
    val emblemScale: Float,
    val emblemAlpha: Float,
    val zzuReveal: Float,
    val sparkleScale: Float,
    val blinkFraction: Float,
    val headBobDp: Float,
    val titleAlpha: Float,
    val titleOffsetDp: Float,
    val haloScale: Float = 1f,
    val haloAlpha: Float = 0f,
)

/**
 * 日常二次启动（0.68s）无缝过场参数：
 * 0..28% 原地轻眨响应；28..100% 幕布散开透出今日首页，徽章揉圆成球并沿柔弧飞落「智友」伴侣位。
 */
data class DailySplashTransition(
    val backdropAlpha: Float,
    val emblemScale: Float,
    val emblemAlpha: Float,
    val cornerRadiusRatio: Float,
    val blinkFraction: Float,
    val haloAlpha: Float,
    val haloScale: Float,
    val extrasAlpha: Float,
    val titleAlpha: Float,
    val titleOffsetDp: Float,
    val flightFraction: Float,
    val arcLiftDp: Float,
    val homeContentAlpha: Float,
    val homeContentOffsetDp: Float,
    val homeContentScale: Float,
    val dockAlpha: Float,
    val targetOrbAlpha: Float,
) {
    companion object {
        val Initial = computeDailySplashTransition(0f)
        val Settled = computeDailySplashTransition(1f)
    }
}

private fun segmentProgress(value: Float, start: Float, end: Float): Float {
    if (end <= start) return if (value >= end) 1f else 0f
    return ((value - start) / (end - start)).coerceIn(0f, 1f)
}

private fun smoothStep01(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/**
 * 将初次启动进度 (0..1) 映射为「图标定格觉醒 → ZZU竖排逐笔显影 → 智友眨眼跃动 → 品牌落位」编排参数。
 */
internal fun computeSplashChoreography(progress: Float): SplashChoreography {
    val p = progress.coerceIn(0f, 1f)

    // 0.00..0.30: 徽章轻弹入场
    val scaleIn = smoothStep01(segmentProgress(p, 0.0f, 0.28f))
    val emblemScale = 0.84f + 0.16f * scaleIn
    val emblemAlpha = smoothStep01(segmentProgress(p, 0.0f, 0.18f))

    // 0.08..0.48: 右侧竖排 Z·Z·U 三笔顺序描边显影
    val zzuReveal = smoothStep01(segmentProgress(p, 0.08f, 0.48f))

    // 0.24..0.52: 「智友」仰望方向四芒星弹跳点亮
    val sparkleT = segmentProgress(p, 0.24f, 0.52f)
    val sparkleScale = if (sparkleT <= 0f) {
        0f
    } else if (sparkleT < 0.65f) {
        val k = sparkleT / 0.65f
        1.18f * smoothStep01(k)
    } else {
        val k = (sparkleT - 0.65f) / 0.35f
        1.18f - 0.18f * smoothStep01(k)
    }

    // 0.42..0.64: 标志性俏皮眨眼 + 轻微抬头弹跳
    val blinkT = segmentProgress(p, 0.42f, 0.64f)
    val blinkFraction = if (blinkT in 0.001f..0.999f) {
        sin(blinkT * PI).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }

    val bobT = segmentProgress(p, 0.40f, 0.72f)
    val headBobDp = if (bobT in 0.001f..0.999f) {
        -6.5f * sin(bobT * PI).toFloat()
    } else {
        0f
    }

    // 0.56..0.84: 标题与副标题浮现落位
    val titleT = smoothStep01(segmentProgress(p, 0.56f, 0.84f))
    val titleOffsetDp = 16f * (1f - titleT)

    val haloScale = 0.75f + 0.45f * smoothStep01(segmentProgress(p, 0.08f, 0.75f))
    val haloAlpha = (0.45f * (1f - smoothStep01(segmentProgress(p, 0.45f, 0.95f)))).coerceAtLeast(0f)

    return SplashChoreography(
        emblemScale = emblemScale,
        emblemAlpha = emblemAlpha,
        zzuReveal = zzuReveal,
        sparkleScale = sparkleScale,
        blinkFraction = blinkFraction,
        headBobDp = headBobDp,
        titleAlpha = titleT,
        titleOffsetDp = titleOffsetDp,
        haloScale = haloScale,
        haloAlpha = haloAlpha,
    )
}

internal fun computeDailySplashTransition(progress: Float): DailySplashTransition {
    val p = progress.coerceIn(0f, 1f)
    if (p < 0.20f) {
        val k = p / 0.20f
        val pulse = sin(k * PI).toFloat().coerceIn(0f, 1f)
        return DailySplashTransition(
            backdropAlpha = 1f,
            emblemScale = 1f + 0.055f * pulse,
            emblemAlpha = 1f,
            cornerRadiusRatio = 0.268f,
            blinkFraction = pulse,
            haloAlpha = 0.32f * pulse,
            haloScale = 0.92f + 0.22f * k,
            extrasAlpha = 1f,
            titleAlpha = 1f,
            titleOffsetDp = 0f,
            flightFraction = 0f,
            arcLiftDp = 0f,
            homeContentAlpha = 0f,
            homeContentOffsetDp = 14f,
            homeContentScale = 0.965f,
            dockAlpha = 0f,
            targetOrbAlpha = 0f,
        )
    }

    val k = segmentProgress(p, 0.20f, 1.0f)
    val invK = 1f - k
    val easeOutCubic = 1f - invK * invK * invK

    val backdropAlpha = 1f - smoothStep01(segmentProgress(k, 0.0f, 0.65f))
    val titleFadeOut = smoothStep01(segmentProgress(k, 0f, 0.34f))
    val extrasAlpha = 1f - smoothStep01(segmentProgress(k, 0f, 0.26f))
    val roundT = smoothStep01(segmentProgress(k, 0.06f, 0.62f))
    val cornerRadiusRatio = 0.268f + (0.50f - 0.268f) * roundT
    val arcLiftDp = -22f * sin(easeOutCubic * PI).toFloat()

    val homeAlpha = smoothStep01(segmentProgress(k, 0.05f, 0.78f))
    val dockAlpha = smoothStep01(segmentProgress(k, 0.15f, 0.85f))
    val emblemAlpha = if (p > 0.78f) 1f - smoothStep01(segmentProgress(p, 0.78f, 1.0f)) else 1f
    val targetOrbAlpha = if (p > 0.72f) smoothStep01(segmentProgress(p, 0.72f, 0.94f)) else 0f

    return DailySplashTransition(
        backdropAlpha = backdropAlpha,
        emblemScale = 1f,
        emblemAlpha = emblemAlpha,
        cornerRadiusRatio = cornerRadiusRatio,
        blinkFraction = 0f,
        haloAlpha = 0f,
        haloScale = 1.14f,
        extrasAlpha = extrasAlpha,
        titleAlpha = 1f - titleFadeOut,
        titleOffsetDp = 12f * titleFadeOut,
        flightFraction = easeOutCubic,
        arcLiftDp = arcLiftDp,
        homeContentAlpha = homeAlpha,
        homeContentOffsetDp = 14f * (1f - homeAlpha),
        homeContentScale = 0.965f + 0.035f * homeAlpha,
        dockAlpha = dockAlpha,
        targetOrbAlpha = targetOrbAlpha,
    )
}

/**
 * 绘制与桌面 Adaptive Icon 1:1 对应的「左下探头智友 + 右侧竖排 ZZU」动态矢量徽章。
 * 网格基于官方 108x108 视口与 [18..90] 安全区裁剪圆角方框，支持眨眼与 ZZU 渐进描边。
 */
@Composable
fun ZhiyouLauncherEmblemCanvas(
    modifier: Modifier = Modifier,
    zzuReveal: Float = 1f,
    sparkleScale: Float = 1f,
    blinkFraction: Float = 0f,
    extrasAlpha: Float = 1f,
    cornerRadiusRatio: Float = 0.26f,
    containerBgTop: Color = Color(0xFFE4ECFA),
    containerBgBottom: Color = Color(0xFFCEDAF0),
    monochromeForeground: Color = Color(0xFF273D66),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val s = minOf(w, h) / 72f // 将 [18..90] 72dp 核心安全视口铺满当前徽章盒
        val offsetOrigin = Offset(-18f * s, -18f * s)
        val cornerPx = minOf(w, h) * cornerRadiusRatio

        val clipRoundedBox = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = 0f,
                    top = 0f,
                    right = w,
                    bottom = h,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx),
                ),
            )
        }

        clipPath(clipRoundedBox) {
            drawRect(
                brush = Brush.verticalGradient(listOf(containerBgTop, containerBgBottom)),
            )

            // 1. 左下角探头「智友」半身圆球 (108 网格中心 36.2, 73.5; 半径 30.5)
            val orbCenter = Offset(36.2f * s + offsetOrigin.x, 73.5f * s + offsetOrigin.y)
            val orbRadius = 30.5f * s
            drawCircle(
                color = monochromeForeground,
                radius = orbRadius,
                center = orbCenter,
            )

            // 2. 智友微弯长眸 (精确映射 ic_launcher_foreground.xml 曲线，并随 blinkFraction 自然合眼眨眼)
            val eyeFillColor = lerp(containerBgTop, containerBgBottom, 0.45f)
            drawCurvedCapsuleEye(
                start = Offset(39.8f * s + offsetOrigin.x, 56.2f * s + offsetOrigin.y),
                control = Offset(40.6f * s + offsetOrigin.x, 62.7f * s + offsetOrigin.y),
                end = Offset(39.5f * s + offsetOrigin.x, 69.2f * s + offsetOrigin.y),
                strokeWidth = 4.16f * s,
                openScale = 1f - 0.86f * blinkFraction.coerceIn(0f, 1f),
                color = eyeFillColor,
            )
            drawCurvedCapsuleEye(
                start = Offset(48.7f * s + offsetOrigin.x, 55.0f * s + offsetOrigin.y),
                control = Offset(49.6f * s + offsetOrigin.x, 61.6f * s + offsetOrigin.y),
                end = Offset(48.4f * s + offsetOrigin.x, 68.2f * s + offsetOrigin.y),
                strokeWidth = 4.26f * s,
                openScale = 1f - 0.86f * blinkFraction.coerceIn(0f, 1f),
                color = eyeFillColor,
            )

            // 3. 仰望视线方向的 AI 四芒星 (56.5, 35.0)
            val extrasAlphaClamped = extrasAlpha.coerceIn(0f, 1f)
            val extrasColor = monochromeForeground.copy(alpha = monochromeForeground.alpha * extrasAlphaClamped)
            val starScale = sparkleScale.coerceAtLeast(0f)
            if (starScale > 0.01f && extrasAlphaClamped > 0.01f) {
                val cx = 56.5f * s + offsetOrigin.x
                val cy = 35.0f * s + offsetOrigin.y
                val r = 4.8f * s * starScale
                val starPath = Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx, cy, cx + r, cy)
                    quadraticTo(cx, cy, cx, cy + r)
                    quadraticTo(cx, cy, cx - r, cy)
                    quadraticTo(cx, cy, cx, cy - r)
                    close()
                }
                drawPath(path = starPath, color = extrasColor)
            }

            // 4. 右侧竖排 Z / Z / U 逐笔显影
            val reveal = zzuReveal.coerceIn(0f, 1f)
            if (reveal > 0.01f && extrasAlphaClamped > 0.01f) {
                val stroke = Stroke(
                    width = 2.7f * s,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                )
                val z1 = Path().apply {
                    moveTo(71.8f * s + offsetOrigin.x, 33.5f * s + offsetOrigin.y)
                    lineTo(79.3f * s + offsetOrigin.x, 33.5f * s + offsetOrigin.y)
                    lineTo(71.8f * s + offsetOrigin.x, 41.5f * s + offsetOrigin.y)
                    lineTo(79.3f * s + offsetOrigin.x, 41.5f * s + offsetOrigin.y)
                }
                val z2 = Path().apply {
                    moveTo(71.8f * s + offsetOrigin.x, 46.8f * s + offsetOrigin.y)
                    lineTo(79.3f * s + offsetOrigin.x, 46.8f * s + offsetOrigin.y)
                    lineTo(71.8f * s + offsetOrigin.x, 54.8f * s + offsetOrigin.y)
                    lineTo(79.3f * s + offsetOrigin.x, 54.8f * s + offsetOrigin.y)
                }
                val uLetter = Path().apply {
                    moveTo(71.8f * s + offsetOrigin.x, 60.2f * s + offsetOrigin.y)
                    lineTo(71.8f * s + offsetOrigin.x, 64.5f * s + offsetOrigin.y)
                    arcTo(
                        rect = Rect(
                            left = 71.8f * s + offsetOrigin.x,
                            top = 60.75f * s + offsetOrigin.y,
                            right = 79.3f * s + offsetOrigin.x,
                            bottom = 68.25f * s + offsetOrigin.y,
                        ),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = -180f,
                        forceMoveTo = false,
                    )
                    lineTo(79.3f * s + offsetOrigin.x, 60.2f * s + offsetOrigin.y)
                }

                drawPartialStrokePath(z1, segmentProgress(reveal, 0.0f, 0.42f), extrasColor, stroke)
                drawPartialStrokePath(z2, segmentProgress(reveal, 0.28f, 0.72f), extrasColor, stroke)
                drawPartialStrokePath(uLetter, segmentProgress(reveal, 0.56f, 1.0f), extrasColor, stroke)
            }
        }
    }
}

private fun DrawScope.drawCurvedCapsuleEye(
    start: Offset,
    control: Offset,
    end: Offset,
    strokeWidth: Float,
    openScale: Float,
    color: Color,
) {
    val midX = 0.25f * start.x + 0.50f * control.x + 0.25f * end.x
    val midY = 0.25f * start.y + 0.50f * control.y + 0.25f * end.y
    val scale = openScale.coerceIn(0.14f, 1f)
    fun compressY(pt: Offset): Offset = Offset(pt.x, midY + (pt.y - midY) * scale)

    val p0 = compressY(start)
    val c = compressY(control)
    val p2 = compressY(end)
    val eyePath = Path().apply {
        moveTo(p0.x, p0.y)
        quadraticTo(c.x, c.y, p2.x, p2.y)
    }
    drawPath(
        path = eyePath,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawPartialStrokePath(
    source: Path,
    fraction: Float,
    color: Color,
    stroke: Stroke,
) {
    val f = fraction.coerceIn(0f, 1f)
    if (f <= 0.005f) return
    if (f >= 0.995f) {
        drawPath(path = source, color = color, style = stroke)
        return
    }
    val measure = PathMeasure()
    measure.setPath(source, false)
    val segment = Path()
    measure.getSegment(0f, measure.length * f, segment, true)
    drawPath(path = segment, color = color, style = stroke)
}

/**
 * 启动片头动画覆盖层：
 * - 初次启动 / 手动重温 (`isFullIntro = true`)：约 2.1s 完整动态演绎，带右上角「跳过」胶囊，播完自动交叉淡入新手引导；
 * - 日常二次启动 (`isFullIntro = false`)：0.68s 连续过场——第 0 帧实色直出 → 轻眨响应 → 散幕透出首页、徽章揉圆成球飞落 Dock 伴侣位。
 */
@Composable
fun FirstLaunchSplashOverlay(
    isFullIntro: Boolean,
    targetOrbCenterInWindow: Offset = Offset.Zero,
    targetOrbSizePx: Float = 0f,
    onDailyTransitionUpdate: (DailySplashTransition) -> Unit = {},
    onBeginExitToOnboarding: () -> Unit = {},
    onComplete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val progress = remember(isFullIntro) { Animatable(0f) }
    val exitAlpha = remember(isFullIntro) { Animatable(1f) }
    var dismissed by remember(isFullIntro) { mutableStateOf(false) }
    var skipTriggered by remember(isFullIntro) { mutableStateOf(false) }
    var rootSizePx by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var emblemCenterInWindow by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(isFullIntro) {
        if (isFullIntro) {
            onDailyTransitionUpdate(DailySplashTransition.Settled)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1750, easing = LinearEasing),
            )
            delay(340L)
            if (!dismissed && !skipTriggered) {
                onBeginExitToOnboarding()
                delay(40L)
                exitAlpha.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
                if (!dismissed) {
                    dismissed = true
                    onComplete()
                }
            }
        } else {
            onDailyTransitionUpdate(DailySplashTransition.Initial)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = LinearEasing),
            )
            if (!dismissed) {
                onDailyTransitionUpdate(DailySplashTransition.Settled)
                dismissed = true
                onComplete()
            }
        }
    }

    LaunchedEffect(skipTriggered) {
        if (skipTriggered && !dismissed) {
            onBeginExitToOnboarding()
            delay(40L)
            exitAlpha.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
            if (!dismissed) {
                dismissed = true
                onComplete()
            }
        }
    }

    val choreo = if (isFullIntro) computeSplashChoreography(progress.value) else null
    val daily = if (!isFullIntro) computeDailySplashTransition(progress.value) else null

    if (!isFullIntro && daily != null) {
        LaunchedEffect(progress.value) {
            onDailyTransitionUpdate(daily)
        }
    }

    val backdropAlpha = when {
        isFullIntro -> exitAlpha.value
        else -> daily?.backdropAlpha ?: 1f
    }
    val emblemTop = lerp(scheme.primaryContainer, scheme.surface, 0.16f)
    val emblemBottom = scheme.primaryContainer
    val emblemFg = scheme.onPrimaryContainer

    val emblemSizeDp = 112.dp
    val emblemSizePx = with(density) { emblemSizeDp.toPx() }
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()

    val resolvedTargetOrbSizePx = if (targetOrbSizePx > 12f) {
        targetOrbSizePx
    } else {
        with(density) { 58.dp.toPx() }
    }
    val targetFlightScale = (resolvedTargetOrbSizePx / emblemSizePx).coerceIn(0.35f, 0.85f)

    val fallbackDxPx = (rootSizePx.width / 2f - with(density) { 42.dp.toPx() }).coerceAtLeast(48f)
    val fallbackDyPx = (rootSizePx.height / 2f - navBottomPx - with(density) { 54.dp.toPx() }).coerceAtLeast(120f)
    val dxPx = if (emblemCenterInWindow != Offset.Zero && targetOrbCenterInWindow != Offset.Zero) {
        targetOrbCenterInWindow.x - emblemCenterInWindow.x
    } else {
        fallbackDxPx
    }
    val dyPx = if (emblemCenterInWindow != Offset.Zero && targetOrbCenterInWindow != Offset.Zero) {
        targetOrbCenterInWindow.y - emblemCenterInWindow.y
    } else {
        fallbackDyPx
    }

    val activeHaloScale = choreo?.haloScale ?: daily?.haloScale ?: 1f
    val activeHaloAlpha = choreo?.haloAlpha ?: daily?.haloAlpha ?: 0f
    val activeBlink = choreo?.blinkFraction ?: daily?.blinkFraction ?: 0f
    val activeZzu = choreo?.zzuReveal ?: 1f
    val activeSparkle = choreo?.sparkleScale ?: 1f
    val activeExtrasAlpha = if (isFullIntro) 1f else (daily?.extrasAlpha ?: 1f)
    val activeCornerRatio = if (isFullIntro) 0.268f else (daily?.cornerRadiusRatio ?: 0.268f)
    val activeTitleAlpha = if (isFullIntro) (choreo?.titleAlpha ?: 1f) else (daily?.titleAlpha ?: 1f)
    val activeTitleOffsetDp = if (isFullIntro) (choreo?.titleOffsetDp ?: 0f) else (daily?.titleOffsetDp ?: 0f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootSizePx = coords.size
            },
    ) {
        // 独立背景幕布：日常二次启动在 28% 起渐隐，让真机首页与 Dock 从底下自然浮现
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = backdropAlpha }
                .background(scheme.background)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scheme.background,
                            scheme.surfaceContainerLow,
                            lerp(scheme.surfaceContainerLow, scheme.primaryContainer, 0.22f),
                        ),
                    ),
                )
                .then(
                    if (backdropAlpha > 0.45f) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                    } else {
                        Modifier
                    },
                ),
        )

        if (isFullIntro) {
            TextButton(
                onClick = {
                    if (!dismissed && !skipTriggered) {
                        skipTriggered = true
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 10.dp, end = 14.dp)
                    .graphicsLayer { alpha = exitAlpha.value },
            ) {
                Text(
                    text = "跳过动画",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp)
                .graphicsLayer { alpha = if (isFullIntro) exitAlpha.value else 1f },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 静态锚定槽位用于测量起点中心，避免与内部 graphicsLayer 飞行变换互相干扰
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(emblemSizeDp)
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInWindow()
                        emblemCenterInWindow = Offset(
                            pos.x + coords.size.width / 2f,
                            pos.y + coords.size.height / 2f,
                        )
                    },
            ) {
                if (activeHaloAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .size(144.dp)
                            .graphicsLayer {
                                scaleX = activeHaloScale
                                scaleY = activeHaloScale
                                alpha = activeHaloAlpha
                            }
                            .clip(CircleShape)
                            .background(scheme.primaryContainer),
                    )
                }

                val flightT = daily?.flightFraction ?: 0f
                val badgeScale = if (isFullIntro) {
                    choreo?.emblemScale ?: 1f
                } else {
                    (1f - (1f - targetFlightScale) * flightT) * (daily?.emblemScale ?: 1f)
                }
                val badgeAlpha = if (isFullIntro) {
                    choreo?.emblemAlpha ?: 1f
                } else {
                    daily?.emblemAlpha ?: 1f
                }

                Surface(
                    shape = RoundedCornerShape(emblemSizeDp * activeCornerRatio),
                    shadowElevation = if (isFullIntro) 10.dp else lerpDp(10.dp, 3.dp, flightT),
                    color = Color.Transparent,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            if (isFullIntro) {
                                scaleX = badgeScale
                                scaleY = badgeScale
                                alpha = badgeAlpha
                                translationY = (choreo?.headBobDp ?: 0f).dp.toPx()
                            } else {
                                translationX = dxPx * flightT
                                translationY = dyPx * flightT + (daily?.arcLiftDp ?: 0f).dp.toPx()
                                scaleX = badgeScale
                                scaleY = badgeScale
                                alpha = badgeAlpha
                            }
                        },
                ) {
                    ZhiyouLauncherEmblemCanvas(
                        modifier = Modifier.fillMaxSize(),
                        zzuReveal = activeZzu,
                        sparkleScale = activeSparkle,
                        blinkFraction = activeBlink,
                        extrasAlpha = activeExtrasAlpha,
                        cornerRadiusRatio = activeCornerRatio,
                        containerBgTop = emblemTop,
                        containerBgBottom = emblemBottom,
                        monochromeForeground = emblemFg,
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = activeTitleAlpha
                    translationY = activeTitleOffsetDp.dp.toPx()
                },
            ) {
                Text(
                    text = "智在郑大",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = scheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "郑州大学校园随身助手 · Zhizai ZZU",
                    fontSize = 13.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        if (activeTitleAlpha > 0.01f) {
            Text(
                text = "账号密码与课表仅保存在你的手机本地",
                fontSize = 11.5.sp,
                color = scheme.onSurfaceVariant.copy(alpha = 0.78f * activeTitleAlpha),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 26.dp)
                    .graphicsLayer { alpha = if (isFullIntro) exitAlpha.value else 1f },
            )
        }
    }
}

/**
 * 4 步交互式新手引导浮层：
 * - 第 1 步：点击迷你「智友」伴侣球，现场体验原位 3/4 形变悬浮呼出与收回；
 * - 第 2 步：四向悬浮单手 Dock 现场直切并同步写入系统偏好（含实时微型真机布局预览）；
 * - 第 3 步：按需定制 7 大功能模块开关（不想要的模块可直接隐藏入口，不删数据）；
 * - 第 4 步：最新核心能力总览（截图与滴答同步、课表顺延与早八闹钟、DSH 创造模式、零服务器隐私）。
 */
@Composable
fun OnboardingTutorialOverlay(
    currentStep: Int,
    currentDockLayout: DockLayoutMode,
    disabledFeatures: Set<String> = emptySet(),
    onToggleFeature: (AppFeature, Boolean) -> Unit = { _, _ -> },
    onStepChange: (Int) -> Unit,
    onSelectDockLayout: (DockLayoutMode) -> Unit,
    onFinish: () -> Unit,
    onFinishAndLoginCas: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val step = currentStep.coerceIn(0, ONBOARDING_STEP_COUNT - 1)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        scheme.background,
                        scheme.surfaceContainerLow,
                    ),
                ),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp),
        ) {
            // 顶部：步骤胶囊进度条 + 跳过按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    repeat(ONBOARDING_STEP_COUNT) { index ->
                        val active = index == step
                        val pillWidth by animateDpAsState(
                            targetValue = if (active) 28.dp else 10.dp,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "stepPillWidth",
                        )
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .width(pillWidth)
                                .clip(CircleShape)
                                .background(
                                    if (active) {
                                        scheme.primary
                                    } else if (index < step) {
                                        scheme.primary.copy(alpha = 0.45f)
                                    } else {
                                        scheme.outlineVariant
                                    },
                                )
                                .clickable { onStepChange(index) },
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${step + 1} / $ONBOARDING_STEP_COUNT",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurfaceVariant,
                    )
                }

                TextButton(onClick = onFinish) {
                    Text(
                        text = "跳过引导",
                        fontSize = 13.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            // 中部可滚动交互区（适配小屏与高文字缩放）
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState >= initialState
                    (slideInHorizontally(tween(240)) { w -> if (forward) w / 4 else -w / 4 } + fadeIn(tween(220)))
                        .togetherWith(
                            slideOutHorizontally(tween(200)) { w -> if (forward) -w / 6 else w / 6 } + fadeOut(tween(160)),
                        )
                },
                modifier = Modifier.weight(1f),
                label = "onboardingStepContent",
            ) { targetStep ->
                when (targetStep) {
                    0 -> OnboardingStepBuddyMorph()
                    1 -> OnboardingStepOneHandDock(
                        selectedMode = currentDockLayout,
                        onSelectMode = onSelectDockLayout,
                    )
                    2 -> OnboardingStepFeaturePicker(
                        disabledFeatures = disabledFeatures,
                        onToggleFeature = onToggleFeature,
                    )
                    else -> OnboardingStepCampusLoop()
                }
            }

            // 底部动作区
            Surface(
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 14.dp),
            ) {
                if (step < ONBOARDING_STEP_COUNT - 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (step > 0) {
                            OutlinedButton(
                                onClick = { onStepChange(step - 1) },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.height(50.dp),
                                contentPadding = PaddingValues(horizontal = 18.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("上一步", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = { onStepChange(step + 1) },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                        ) {
                            Text(
                                text = when (step) {
                                    0 -> "下一步 · 调一调导航栏"
                                    1 -> "下一步 · 自选功能模块"
                                    else -> "下一步 · 准备就绪"
                                },
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onFinish,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Text(
                                text = "开始使用智在郑大",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onStepChange(step - 1) },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.height(46.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("返回", fontSize = 13.5.sp)
                            }
                            FilledTonalButton(
                                onClick = onFinishAndLoginCas,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = scheme.primaryContainer,
                                    contentColor = scheme.onPrimaryContainer,
                                ),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "登录统一认证 (CAS)",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepBuddyMorph() {
    val scheme = MaterialTheme.colorScheme
    var demoExpanded by remember { mutableStateOf(false) }
    var reminderDemo by remember { mutableStateOf(true) }
    val morphFraction by animateFloatAsState(
        targetValue = if (demoExpanded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "demoMorphFraction",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = "随时点点「智友」\n不切页面直接问",
            fontSize = 25.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "看课表或刷通知时不用来回跳页面：轻点右下角「智友」即可弹出半屏问答窗（支持 Markdown 排版与创造模式自造插件），点窗外空白随时收起。",
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = scheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(18.dp))

        // 互动微型手机演练沙盒
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surface,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(312.dp),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.background)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (demoExpanded) demoExpanded = false
                    }
                    .padding(12.dp),
            ) {
                // 底层：真实 App 的简洁卡片骨架
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "今日日程 · 主校区",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface.copy(alpha = 0.65f),
                        )
                        Surface(
                            shape = CircleShape,
                            color = scheme.primaryContainer.copy(alpha = 0.6f),
                        ) {
                            Text(
                                text = if (demoExpanded) "点空白处收起 ↘" else "点右下角智友试试",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    repeat(3) { idx ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = scheme.surfaceVariant.copy(alpha = 0.36f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 36.dp, height = 10.dp)
                                        .clip(CircleShape)
                                        .background(scheme.outline.copy(alpha = 0.25f)),
                                )
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(10.dp)
                                        .clip(CircleShape)
                                        .background(scheme.outline.copy(alpha = 0.16f - idx * 0.02f)),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    // 底部占位胶囊 Dock
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.surfaceContainerHigh,
                            modifier = Modifier.height(34.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("今日", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = scheme.primary)
                                Text("雷达", fontSize = 11.sp, color = scheme.onSurfaceVariant)
                                Text("我的", fontSize = 11.sp, color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                // 背景微暗遮罩（随形变展开）
                if (morphFraction > 0.02f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.18f * morphFraction)),
                    )
                }

                // 原位展开出的半屏助手预览卡片
                if (morphFraction > 0.03f) {
                    Surface(
                        shape = RoundedCornerShape(lerpDp(28.dp, 16.dp, morphFraction)),
                        color = scheme.surface,
                        shadowElevation = (10f * morphFraction).dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(maxHeight * 0.76f)
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                val s = 0.34f + 0.66f * morphFraction
                                scaleX = s
                                scaleY = s
                                alpha = (morphFraction * 1.25f).coerceIn(0f, 1f)
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.92f, 0.96f)
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ZhiyouMiniAvatar(size = 26.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "智友",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = scheme.onSurface,
                                        )
                                        Text(
                                            text = "随用随问，点窗外随时收起",
                                            fontSize = 10.sp,
                                            color = scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                FilledTonalButton(
                                    onClick = { demoExpanded = false },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.CloseFullscreen,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("收回", fontSize = 11.sp)
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = scheme.primary.copy(alpha = 0.90f),
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text(
                                    text = "帮我查核心区现在哪间教室最安静",
                                    fontSize = 11.5.sp,
                                    color = scheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = scheme.surfaceVariant.copy(alpha = 0.65f),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = scheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "为你查到附近空闲教室：北 2-301、东 4-105",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 可点击的「智友」迷你交互小球
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .graphicsLayer {
                            alpha = 1f - morphFraction * 0.85f
                            scaleX = 1f - 0.18f * morphFraction
                            scaleY = 1f - 0.18f * morphFraction
                        },
                ) {
                    Surface(
                        shape = CircleShape,
                        shadowElevation = 6.dp,
                        color = Color.Transparent,
                        modifier = Modifier
                            .size(56.dp)
                            .semantics { contentDescription = "试试打开和收起智友" }
                            .clickable {
                                demoExpanded = !demoExpanded
                                reminderDemo = false
                            },
                    ) {
                        ZhiyouMiniAvatar(size = 56.dp)
                    }

                    if (reminderDemo && !demoExpanded) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.tertiary,
                            border = BorderStroke(1.5.dp, scheme.surface),
                            modifier = Modifier
                                .size(15.dp)
                                .align(Alignment.TopEnd),
                        ) {}
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = scheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    demoExpanded = !demoExpanded
                    reminderDemo = false
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (demoExpanded) Icons.Rounded.NotificationsActive else Icons.Rounded.TouchApp,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (demoExpanded) {
                        "弹窗已打开 — 点「收回」或旁边空白就能缩回小球"
                    } else {
                        "试着点一下右下角带小圆点的「智友」，看看弹出效果"
                    },
                    fontSize = 12.sp,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepOneHandDock(
    selectedMode: DockLayoutMode,
    onSelectMode: (DockLayoutMode) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = "习惯左手还是右手？\n导航条位置随你挑",
            fontSize = 25.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "选好后下面立即跟着变，用着更顺手；平时在主界面点 ⇄ 或长按导航条也能随时换位置。",
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = scheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(14.dp))

        // 实时布局联动微型预览框
        DockLivePreviewMiniPhone(selectedMode = selectedMode)

        Spacer(Modifier.height(14.dp))

        // 2x2 四向选择卡片
        val modes = DockLayoutMode.entries
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            modes.chunked(2).forEach { rowModes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowModes.forEach { mode ->
                        val selected = mode == selectedMode
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) scheme.primaryContainer else scheme.surface,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(role = Role.RadioButton) { onSelectMode(mode) },
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = mode.label,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (selected) {
                                        Surface(
                                            shape = CircleShape,
                                            color = scheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = "已选中",
                                                    tint = scheme.onPrimary,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = mode.description,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = if (selected) {
                                        scheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        scheme.onSurfaceVariant
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockLivePreviewMiniPhone(selectedMode: DockLayoutMode) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = scheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background)
                .padding(12.dp),
        ) {
            val leftContentPad by animateDpAsState(
                targetValue = if (selectedMode == DockLayoutMode.LEFT_VERTICAL) 44.dp else 0.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "previewLeftPad",
            )
            val rightContentPad by animateDpAsState(
                targetValue = if (selectedMode == DockLayoutMode.RIGHT_VERTICAL) 44.dp else 0.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "previewRightPad",
            )

            // 模拟卡片列表自动为竖直边缘栏让位
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = leftContentPad, end = rightContentPad),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "当前效果：${selectedMode.label}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.primary,
                    )
                    Icon(
                        Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.surfaceVariant.copy(alpha = 0.42f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp),
                ) {}
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.surfaceVariant.copy(alpha = 0.28f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp),
                ) {}
            }

            // 根据 4 种模式精确定位迷你 Dock 胶囊与伴侣球避让位
            val dockAlign = when (selectedMode) {
                DockLayoutMode.BOTTOM_CENTER -> Alignment.BottomCenter
                DockLayoutMode.BOTTOM_RIGHT -> Alignment.BottomEnd
                DockLayoutMode.RIGHT_VERTICAL -> Alignment.CenterEnd
                DockLayoutMode.LEFT_VERTICAL -> Alignment.CenterStart
            }
            val orbAlign = when (selectedMode) {
                DockLayoutMode.BOTTOM_RIGHT -> Alignment.BottomStart
                else -> Alignment.BottomEnd
            }
            val dockShiftEnd = if (selectedMode == DockLayoutMode.BOTTOM_CENTER) 18.dp else 0.dp

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.surfaceContainerHigh,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(dockAlign)
                    .padding(end = dockShiftEnd)
                    .offset(y = if (selectedMode == DockLayoutMode.RIGHT_VERTICAL) (-12).dp else 0.dp),
            ) {
                if (selectedMode.isVertical) {
                    Column(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(16.dp, 6.dp).clip(CircleShape).background(scheme.primary))
                        Box(Modifier.size(12.dp, 6.dp).clip(CircleShape).background(scheme.outline.copy(alpha = 0.4f)))
                        Box(Modifier.size(12.dp, 6.dp).clip(CircleShape).background(scheme.outline.copy(alpha = 0.4f)))
                    }
                } else {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(20.dp, 8.dp).clip(CircleShape).background(scheme.primary))
                        Box(Modifier.size(14.dp, 8.dp).clip(CircleShape).background(scheme.outline.copy(alpha = 0.4f)))
                        Box(Modifier.size(14.dp, 8.dp).clip(CircleShape).background(scheme.outline.copy(alpha = 0.4f)))
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Transparent,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(28.dp)
                    .align(orbAlign),
            ) {
                ZhiyouMiniAvatar(size = 28.dp)
            }
        }
    }
}

@Composable
private fun OnboardingStepFeaturePicker(
    disabledFeatures: Set<String>,
    onToggleFeature: (AppFeature, Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val features = AppFeature.entries
    val enabledCount = features.count { it.key !in disabledFeatures }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = "想要哪些功能？\n按需留用更清爽",
            fontSize = 25.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "不想要的模块现在就能关掉（如资讯雷达、滴答同步或闹钟），只隐藏入口不删数据，以后随时可在「我的 → 功能模块开关」里重新打开。",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Surface(
            shape = CircleShape,
            color = scheme.primaryContainer.copy(alpha = 0.72f),
        ) {
            Text(
                text = "已开启 $enabledCount / ${features.size} 项模块",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        Spacer(Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            features.forEach { feature ->
                val enabled = feature.key !in disabledFeatures
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (enabled) scheme.surface else scheme.surfaceVariant.copy(alpha = 0.42f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onToggleFeature(feature, !enabled) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = if (enabled) scheme.secondaryContainer else scheme.surfaceVariant,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when (feature) {
                                        AppFeature.RADAR -> Icons.Rounded.Radar
                                        AppFeature.ASSISTANT -> Icons.Rounded.SmartToy
                                        AppFeature.TODO -> Icons.Rounded.TaskAlt
                                        AppFeature.ALARM -> Icons.Rounded.Alarm
                                        AppFeature.DORM_ENERGY -> Icons.Rounded.Bolt
                                        AppFeature.EMPTY_ROOM -> Icons.Rounded.MeetingRoom
                                        AppFeature.DIDA_SYNC -> Icons.Rounded.Sync
                                    },
                                    contentDescription = null,
                                    tint = if (enabled) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = feature.title,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
                            )
                            Text(
                                text = feature.subtitle,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = enabled,
                            onCheckedChange = { checked -> onToggleFeature(feature, checked) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun OnboardingStepCampusLoop() {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ZhiyouLauncherEmblemCanvas(
                modifier = Modifier.size(44.dp),
                containerBgTop = scheme.primaryContainer,
                containerBgBottom = scheme.primaryContainer,
                monochromeForeground = scheme.onPrimaryContainer,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "一切准备就绪",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onBackground,
                )
                Text(
                    text = "登录学校账号后，即可同步课表、电费与校园通知",
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OnboardingFeatureCard(
                icon = Icons.Rounded.ImageSearch,
                title = "截图转待办 · 滴答清单双向同步",
                desc = "群通知长图分享给「智在郑大」即可自动提取截止时间记入待办；还可在待办顶栏或「我的」绑定滴答清单双向同步。",
            )
            OnboardingFeatureCard(
                icon = Icons.Rounded.CalendarMonth,
                title = "桌面课表小组件 · 自适应早八闹钟",
                desc = "当天课程上完后小组件自动顺延显示明日安排；结合首课与通勤耗时智能算闹钟，无课日安心多睡。",
            )
            OnboardingFeatureCard(
                icon = Icons.Rounded.AutoAwesome,
                title = "DSH 创造模式 · AI 现场自造插件",
                desc = "对话栏开启「创造模式」，用一句话描述需求即可现场生成绩点计算、倒计时、打卡本等可热插拔工具。",
            )
            OnboardingFeatureCard(
                icon = Icons.Rounded.Security,
                title = "纯端侧零服务器 · 隐私只留本机",
                desc = "教务凭据、滴答口令与 API Key 均经 Keystore 硬件加密保存于本地，不经过任何自建中转服务器。",
            )
        }
    }
}

@Composable
private fun OnboardingFeatureCard(
    icon: ImageVector,
    title: String,
    desc: String,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = scheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = scheme.primaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = desc,
                    fontSize = 12.sp,
                    lineHeight = 17.5.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun lerpDp(start: Dp, stop: Dp, fraction: Float): Dp {
    val f = fraction.coerceIn(0f, 1f)
    return start + (stop - start) * f
}
