package com.zzu.zhizai.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zzu.zhizai.ui.components.DockLayoutMode
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

internal data class SplashChoreography(
    val emblemScale: Float,
    val emblemAlpha: Float,
    val zzuReveal: Float,
    val sparkleScale: Float,
    val blinkFraction: Float,
    val headBobDp: Float,
    val titleAlpha: Float,
    val titleOffsetDp: Float,
)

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

    return SplashChoreography(
        emblemScale = emblemScale,
        emblemAlpha = emblemAlpha,
        zzuReveal = zzuReveal,
        sparkleScale = sparkleScale,
        blinkFraction = blinkFraction,
        headBobDp = headBobDp,
        titleAlpha = titleT,
        titleOffsetDp = titleOffsetDp,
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
            val starScale = sparkleScale.coerceAtLeast(0f)
            if (starScale > 0.01f) {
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
                drawPath(path = starPath, color = monochromeForeground)
            }

            // 4. 右侧竖排 Z / Z / U 逐笔显影
            val reveal = zzuReveal.coerceIn(0f, 1f)
            if (reveal > 0.01f) {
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

                drawPartialStrokePath(z1, segmentProgress(reveal, 0.0f, 0.42f), monochromeForeground, stroke)
                drawPartialStrokePath(z2, segmentProgress(reveal, 0.28f, 0.72f), monochromeForeground, stroke)
                drawPartialStrokePath(uLetter, segmentProgress(reveal, 0.56f, 1.0f), monochromeForeground, stroke)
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
 * - 初次启动 / 手动重温 (`isFullIntro = true`)：约 1.85s 完整动态演绎，带右上角「跳过」胶囊，播完自动进入新手引导；
 * - 日常二次启动 (`isFullIntro = false`)：约 320ms 轻盈丝滑揭幕，不打扰高频日常打开体验。
 */
@Composable
fun FirstLaunchSplashOverlay(
    isFullIntro: Boolean,
    onComplete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val progress = remember(isFullIntro) { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(isFullIntro) {
        if (isFullIntro) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1550, easing = FastOutSlowInEasing),
            )
            delay(360L)
            if (!dismissed) {
                exitAlpha.animateTo(0f, tween(260))
                dismissed = true
                onComplete()
            }
        } else {
            progress.snapTo(1f)
            delay(180L)
            if (!dismissed) {
                exitAlpha.animateTo(0f, tween(220))
                dismissed = true
                onComplete()
            }
        }
    }

    val choreo = if (isFullIntro) {
        computeSplashChoreography(progress.value)
    } else {
        computeSplashChoreography(1f)
    }

    val emblemTop = lerp(scheme.primaryContainer, scheme.surface, 0.16f)
    val emblemBottom = scheme.primaryContainer
    val emblemFg = scheme.onPrimaryContainer

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = exitAlpha.value }
            .background(
                Brush.verticalGradient(
                    listOf(
                        scheme.background,
                        scheme.surfaceContainerLow,
                        scheme.primaryContainer.copy(alpha = 0.20f),
                    ),
                ),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        if (isFullIntro) {
            TextButton(
                onClick = {
                    if (!dismissed) {
                        dismissed = true
                        onComplete()
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 10.dp, end = 14.dp),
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
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(30.dp),
                shadowElevation = 10.dp,
                color = Color.Transparent,
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier
                    .size(112.dp)
                    .graphicsLayer {
                        scaleX = choreo.emblemScale
                        scaleY = choreo.emblemScale
                        alpha = choreo.emblemAlpha
                        translationY = choreo.headBobDp.dp.toPx()
                    },
            ) {
                ZhiyouLauncherEmblemCanvas(
                    modifier = Modifier.fillMaxSize(),
                    zzuReveal = choreo.zzuReveal,
                    sparkleScale = choreo.sparkleScale,
                    blinkFraction = choreo.blinkFraction,
                    cornerRadiusRatio = 0.268f,
                    containerBgTop = emblemTop,
                    containerBgBottom = emblemBottom,
                    monochromeForeground = emblemFg,
                )
            }

            Spacer(Modifier.height(22.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = choreo.titleAlpha
                    translationY = choreo.titleOffsetDp.dp.toPx()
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
                    text = "郑大校园端侧随身伴侣 · Zhizai ZZU",
                    fontSize = 13.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        if (isFullIntro) {
            Text(
                text = "零自建中转服务器 · 凭据与课表保留在手机本地",
                fontSize = 11.5.sp,
                color = scheme.onSurfaceVariant.copy(alpha = 0.78f * choreo.titleAlpha),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 26.dp),
            )
        }
    }
}

/**
 * 3 步交互式新手引导浮层：
 * - 第 1 步：点击迷你「智友」伴侣球，现场体验原位 3/4 形变悬浮呼出与收回；
 * - 第 2 步：四向悬浮单手 Dock 现场直切并同步写入系统偏好（含实时微型真机布局预览）；
 * - 第 3 步：微信截图共享转待办、早八动态闹钟、零服务器隐私架构闭环，直通 CAS 登录或开始使用。
 */
@Composable
fun OnboardingTutorialOverlay(
    currentStep: Int,
    currentDockLayout: DockLayoutMode,
    onStepChange: (Int) -> Unit,
    onSelectDockLayout: (DockLayoutMode) -> Unit,
    onFinish: () -> Unit,
    onFinishAndLoginCas: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val step = currentStep.coerceIn(0, 2)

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
                    repeat(3) { index ->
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
                        text = "${step + 1} / 3",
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
                if (step < 2) {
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
                                text = if (step == 0) "下一步 · 选单手握持 Dock" else "下一步 · 效率闭环",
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
                                onClick = { onStepChange(1) },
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
            text = "点「智友」伴侣球\n原地 3/4 形变呼出",
            fontSize = 25.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "不用跳离当前日程或公告页：轻点右下「智友」平滑展开上方 3/4 悬浮助手，点下方空白秒收回；查完结果也会亮点喊你回来。",
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = scheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(18.dp))

        // 互动微型手机演练沙盒
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(312.dp),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.surfaceContainerLowest)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (demoExpanded) demoExpanded = false
                    }
                    .padding(14.dp),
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
                                text = if (demoExpanded) "点空白区收回 ↘" else "点右下角智友试试",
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
                            border = BorderStroke(1.dp, scheme.outlineVariant),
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

                // 原位形变展开出的 3/4 悬浮助手预览卡片
                if (morphFraction > 0.03f) {
                    Surface(
                        shape = RoundedCornerShape(lerpDp(28.dp, 20.dp, morphFraction)),
                        color = scheme.surface,
                        border = BorderStroke(1.dp, scheme.outlineVariant),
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
                                    ZhiyouLauncherEmblemCanvas(
                                        modifier = Modifier.size(26.dp),
                                        containerBgTop = scheme.primaryContainer,
                                        containerBgBottom = scheme.primaryContainer,
                                        monochromeForeground = scheme.onPrimaryContainer,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "智友 · 3/4 悬浮助手",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = scheme.onSurface,
                                        )
                                        Text(
                                            text = "随用随走，点空白可收回",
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
                                            text = "空教室插件已返回：北 2-301、东 4-105 空闲中",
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
                        color = scheme.primaryContainer,
                        border = BorderStroke(1.5.dp, scheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .size(56.dp)
                            .semantics { contentDescription = "体验智友伴侣球形变呼出" }
                            .clickable {
                                demoExpanded = !demoExpanded
                                reminderDemo = false
                            },
                    ) {
                        ZhiyouLauncherEmblemCanvas(
                            modifier = Modifier.fillMaxSize(),
                            zzuReveal = 0f,
                            sparkleScale = if (reminderDemo) 1.15f else 0.9f,
                            cornerRadiusRatio = 0.5f,
                            containerBgTop = scheme.primaryContainer,
                            containerBgBottom = scheme.primaryContainer,
                            monochromeForeground = scheme.onPrimaryContainer,
                        )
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
                        "已原位展开 3/4 悬浮助手 — 点「收回」或卡片外空白即可归位"
                    } else {
                        "试着轻点右下方带提醒徽标的「智友」伴侣球，看看展开动画"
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
            text = "单手大拇指友好\n四向悬浮 Dock 随手切",
            fontSize = 25.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "习惯左手、右手或大屏竖滑？在这里点一下立即切换并实时生效；平时长按悬浮导航栏或轻点 ⇄ 也能随时快切。",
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
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) scheme.primary else scheme.outlineVariant,
                            ),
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
        shape = RoundedCornerShape(22.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.surfaceContainerLowest)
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
                        text = "实时布局预览：${selectedMode.label}",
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
                border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f)),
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
                color = scheme.primaryContainer,
                border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.5f)),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(28.dp)
                    .align(orbAlign),
            ) {
                ZhiyouLauncherEmblemCanvas(
                    modifier = Modifier.fillMaxSize(),
                    zzuReveal = 0f,
                    sparkleScale = 0f,
                    cornerRadiusRatio = 0.5f,
                    containerBgTop = scheme.primaryContainer,
                    containerBgBottom = scheme.primaryContainer,
                    monochromeForeground = scheme.onPrimaryContainer,
                )
            }
        }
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
                    text = "端侧校园闭环 · 准备就绪",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onBackground,
                )
                Text(
                    text = "登录 CAS 后立即开启真实课表、电表与资讯匹配",
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OnboardingFeatureCard(
                icon = Icons.Rounded.ImageSearch,
                title = "微信 / QQ 截图系统分享转待办",
                desc = "群里长图、@所有人通知不用抄写，系统分享选择「智在郑大」直接提炼时间地点写入待办。",
            )
            OnboardingFeatureCard(
                icon = Icons.Rounded.Alarm,
                title = "课表自适应早八动态闹钟",
                desc = "结合明日首节课教学区与通勤时间自动推算叫醒闹钟，全天没课安心多睡。",
            )
            OnboardingFeatureCard(
                icon = Icons.Rounded.Security,
                title = "零自建服务器 · 校园隐私只留手机",
                desc = "统一认证凭据由 Keystore 硬件密钥加密存放本机；大模型直连与官网雷达全部端侧闭环。",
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
        border = BorderStroke(1.dp, scheme.outlineVariant),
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
