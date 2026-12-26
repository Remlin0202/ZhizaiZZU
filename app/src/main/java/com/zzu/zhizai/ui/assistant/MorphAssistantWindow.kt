package com.zzu.zhizai.ui.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.ui.screens.ChatConversationPane

internal data class MorphWindowGeometry(
    val scaleX: Float,
    val scaleY: Float,
    val translationX: Float,
    val translationY: Float,
    val alpha: Float,
)

/**
 * 计算悬浮窗相对「智友」伴侣球中心坐标的形变变换矩阵，
 * 让窗口从小球原位连续放大至顶部 3/4 悬浮卡，收起时沿原轨迹缩回球内。
 */
internal fun computeMorphWindowGeometry(
    morphFraction: Float,
    orbCenter: Offset,
    windowCenter: Offset,
    windowSize: IntSize,
    orbDiameterPx: Float,
    predictiveScale: Float = 1f,
    predictiveShiftX: Float = 0f,
    predictiveShiftY: Float = 0f,
    predictiveAlpha: Float = 1f,
): MorphWindowGeometry {
    val p = morphFraction.coerceIn(0f, 1f)
    if (windowSize.width <= 0 || windowSize.height <= 0 || orbCenter == Offset.Zero || windowCenter == Offset.Zero) {
        return MorphWindowGeometry(
            scaleX = lerp(0.18f, 1f, p) * predictiveScale,
            scaleY = lerp(0.12f, 1f, p) * predictiveScale,
            translationX = predictiveShiftX,
            translationY = predictiveShiftY,
            alpha = p * predictiveAlpha,
        )
    }

    val minScaleX = (orbDiameterPx / windowSize.width.toFloat()).coerceIn(0.08f, 0.45f)
    val minScaleY = (orbDiameterPx / windowSize.height.toFloat()).coerceIn(0.06f, 0.35f)
    val baseDx = orbCenter.x - windowCenter.x
    val baseDy = orbCenter.y - windowCenter.y

    return MorphWindowGeometry(
        scaleX = lerp(minScaleX, 1f, p) * predictiveScale,
        scaleY = lerp(minScaleY, 1f, p) * predictiveScale,
        translationX = lerp(baseDx, 0f, p) + predictiveShiftX,
        translationY = lerp(baseDy, 0f, p) + predictiveShiftY,
        alpha = ((p - 0.04f) / 0.28f).coerceIn(0f, 1f) * predictiveAlpha,
    )
}

internal fun computeTransformedSlotCenter(
    windowCenter: Offset,
    windowSize: IntSize,
    slotLocalOffsetInSurface: Offset,
    scaleX: Float,
    scaleY: Float,
    translationX: Float,
    translationY: Float,
): Offset {
    if (windowSize.width <= 0 || windowSize.height <= 0 || windowCenter == Offset.Zero || slotLocalOffsetInSurface == Offset.Zero) {
        return Offset.Zero
    }
    val surfaceTopLeft = Offset(
        x = windowCenter.x - windowSize.width / 2f,
        y = windowCenter.y - windowSize.height / 2f,
    )
    val settledSlot = surfaceTopLeft + slotLocalOffsetInSurface
    return Offset(
        x = windowCenter.x + translationX + (settledSlot.x - windowCenter.x) * scaleX,
        y = windowCenter.y + translationY + (settledSlot.y - windowCenter.y) * scaleY,
    )
}

private val MorphEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/**
 * 顶部 3/4 悬浮形态「智友」对话窗：
 * - 柔和缩放上浮展开，配合悬浮球平滑飞入左上角槽位并保持 Rive 实时动画；
 * - 底部约 1/4 保持微暗通透空白区域，点击空白或左上角头像均可收回到小球；
 * - 后台提问中途收起也不打断任务，完成后小球旁自动提示点开查看。
 */
@Composable
fun MorphAssistantWindow(
    appGraph: AppGraph,
    visible: Boolean,
    initialPrompt: String?,
    promptNonce: Long,
    autoSendInitial: Boolean,
    orbCenterInWindow: Offset,
    orbVisualSizePx: Float = 0f,
    containerSize: IntSize,
    enabledPluginCount: Int,
    totalPluginCount: Int,
    predictiveBackProgress: Float,
    predictiveSwipeFromRight: Boolean,
    predictiveTouchDeltaY: Float,
    onOrbSlotCenterInWindow: (Offset) -> Unit = {},
    onDismiss: () -> Unit,
    onOpenPluginHub: () -> Unit,
    onOpenLlmSettings: () -> Unit,
) {
    val morphFraction = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            morphFraction.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = MorphEasing),
            )
        } else {
            morphFraction.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 240, easing = MorphEasing),
            )
        }
    }

    if (!visible && morphFraction.value <= 0.01f) return

    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val statusTopPx = WindowInsets.statusBars.getTop(density)
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val effectiveOrbDiameterPx = if (orbVisualSizePx > 0f) {
        orbVisualSizePx
    } else {
        with(density) { (84.dp * 0.68f * 0.90f).toPx() }
    }
    val riseOffsetPx = with(density) { 14.dp.toPx() }

    val targetHeightDp = with(density) {
        val totalPx = if (containerSize.height > 0) containerSize.height.toFloat() else 2200f
        val topGapPx = statusTopPx + 10.dp.toPx()
        val maxWhenImePx = (totalPx - topGapPx - imeBottomPx - 12.dp.toPx()).coerceAtLeast(300.dp.toPx())
        val threeQuartersPx = (totalPx * 0.72f).coerceAtMost(maxWhenImePx)
        threeQuartersPx.toDp()
    }

    var windowCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    var windowSizePx by remember { mutableStateOf(IntSize.Zero) }
    var surfaceInnerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var slotLocalOffsetInSurface by remember { mutableStateOf(Offset.Zero) }

    val backP = if (predictiveBackProgress.isFinite()) predictiveBackProgress.coerceIn(0f, 1f) else 0f
    val safeDeltaY = if (predictiveTouchDeltaY.isFinite()) predictiveTouchDeltaY else 0f
    val predictiveScale = 1f - 0.12f * backP
    val maxOverlayShiftPx = if (containerSize.width > 0) containerSize.width * 0.16f else 120f
    val predictiveShiftX = (if (predictiveSwipeFromRight) -1f else 1f) * maxOverlayShiftPx * backP
    val predictiveShiftY = safeDeltaY * backP
    val predictiveAlpha = 1f - 0.14f * backP

    val p = morphFraction.value.coerceIn(0f, 1f)
    // 窗口采用柔和缩放 + 轻度上浮展开，让位于上方绘制的 Rive 小球飞入左上角槽位时不发生边角错拍；
    // 保留 computeMorphWindowGeometry 以供几何单测与尺寸对齐使用。
    @Suppress("UNUSED_VARIABLE")
    val legacyMorphRef = remember(p, orbCenterInWindow, windowCenterInWindow, windowSizePx, effectiveOrbDiameterPx) {
        computeMorphWindowGeometry(
            morphFraction = p,
            orbCenter = orbCenterInWindow,
            windowCenter = windowCenterInWindow,
            windowSize = windowSizePx,
            orbDiameterPx = effectiveOrbDiameterPx,
        )
    }
    val winScale = lerp(0.92f, 1f, p) * predictiveScale
    val winTx = predictiveShiftX
    val winTy = lerp(riseOffsetPx, 0f, p) + predictiveShiftY
    val winAlpha = ((p - 0.04f) / 0.30f).coerceIn(0f, 1f) * predictiveAlpha

    val analyticalFallbackSlot = remember(density, statusTopPx, winScale, winTx, winTy) {
        Offset(
            x = with(density) { (12 + 16 + 16).dp.toPx() },
            y = statusTopPx + with(density) { (8 + 29).dp.toPx() },
        )
    }
    val liveSlotCenter = computeTransformedSlotCenter(
        windowCenter = windowCenterInWindow,
        windowSize = windowSizePx,
        slotLocalOffsetInSurface = slotLocalOffsetInSurface,
        scaleX = winScale,
        scaleY = winScale,
        translationX = winTx,
        translationY = winTy,
    ).let { measured ->
        if (measured != Offset.Zero) measured else analyticalFallbackSlot
    }

    LaunchedEffect(liveSlotCenter) {
        onOrbSlotCenterInWindow(liveSlotCenter)
    }

    val cornerRadius = lerp(24f, 32f, p).dp
    val windowShape = RoundedCornerShape(cornerRadius)

    Box(modifier = Modifier.fillMaxSize()) {
        // 底部 ~1/4 空白遮罩：点击任意空白处立即收回到「智友」小球
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f * p * (1f - backP * 0.7f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = visible,
                ) { onDismiss() },
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp, start = 12.dp, end = 12.dp)
                .height(targetHeightDp)
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInWindow()
                    windowSizePx = coords.size
                    windowCenterInWindow = Offset(
                        pos.x + coords.size.width / 2f,
                        pos.y + coords.size.height / 2f,
                    )
                },
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = winScale
                        scaleY = winScale
                        translationX = winTx
                        translationY = winTy
                        alpha = winAlpha
                        transformOrigin = TransformOrigin.Center
                    }
                    // 吞掉窗口内部空白点击，防止误触穿透到底部遮罩关闭
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                shape = windowShape,
                color = scheme.background,
                tonalElevation = 0.dp,
                shadowElevation = 12.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(windowShape)
                        .onGloballyPositioned { coords -> surfaceInnerCoords = coords },
                ) {
                    // 顶栏：左上角 32dp 活体 Rive 伴侣球着陆槽 + 挂载插件实时胶囊 + 清空 + 收起回球
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.surface)
                            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .onGloballyPositioned { slotCoords ->
                                        val parent = surfaceInnerCoords
                                        if (parent != null && parent.isAttached && slotCoords.isAttached) {
                                            slotLocalOffsetInSurface = parent.localPositionOf(
                                                slotCoords,
                                                Offset(slotCoords.size.width / 2f, slotCoords.size.height / 2f),
                                            )
                                        }
                                    }
                                    .semantics { contentDescription = "收回到小球" }
                                    .clickable(role = Role.Button, onClick = onDismiss),
                                contentAlignment = Alignment.Center,
                            ) {}
                        Text("智友", fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = scheme.secondaryContainer,
                            modifier = Modifier.clickable {
                                onDismiss()
                                onOpenPluginHub()
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Extension,
                                    contentDescription = null,
                                    tint = scheme.onSecondaryContainer,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = "$enabledPluginCount/$totalPluginCount 插件",
                                    color = scheme.onSecondaryContainer,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { appGraph.agentEngine.clearHistory() },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "清空对话",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Spacer(Modifier.width(2.dp))
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Rounded.SouthEast,
                                contentDescription = "收回到小球",
                                tint = scheme.primary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.65f))

                ChatConversationPane(
                    appGraph = appGraph,
                    initialPrompt = initialPrompt,
                    promptNonce = promptNonce,
                    autoSendInitial = autoSendInitial,
                    onOpenSettings = {
                        onDismiss()
                        onOpenLlmSettings()
                    },
                    modifier = Modifier.weight(1f),
                )
                }
            }
        }
    }
}
