package com.zzu.zhizai.ui.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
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

private val MorphEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/**
 * 顶部 3/4 悬浮形态「智友」对话窗：
 * - 从小球实时屏幕坐标丝滑形变呼出；
 * - 底部约 1/4 保持微暗通透空白区域，点击空白即刻收回到小球；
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
    containerSize: IntSize,
    enabledPluginCount: Int,
    totalPluginCount: Int,
    predictiveBackProgress: Float,
    predictiveSwipeFromRight: Boolean,
    predictiveTouchDeltaY: Float,
    onDismiss: () -> Unit,
    onOpenPluginHub: () -> Unit,
    onOpenLlmSettings: () -> Unit,
) {
    val morphFraction = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            morphFraction.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 330, easing = MorphEasing),
            )
        } else {
            morphFraction.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 250, easing = MorphEasing),
            )
        }
    }

    if (!visible && morphFraction.value <= 0.01f) return

    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val statusTopPx = WindowInsets.statusBars.getTop(density)
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val orbDiameterPx = with(density) { 60.dp.toPx() }

    val targetHeightDp = with(density) {
        val totalPx = if (containerSize.height > 0) containerSize.height.toFloat() else 2200f
        val topGapPx = statusTopPx + 10.dp.toPx()
        val maxWhenImePx = (totalPx - topGapPx - imeBottomPx - 12.dp.toPx()).coerceAtLeast(300.dp.toPx())
        val threeQuartersPx = (totalPx * 0.72f).coerceAtMost(maxWhenImePx)
        threeQuartersPx.toDp()
    }

    var windowCenterInWindow by remember { mutableStateOf(Offset.Zero) }
    var windowSizePx by remember { mutableStateOf(IntSize.Zero) }

    val backP = predictiveBackProgress.coerceIn(0f, 1f)
    val predictiveScale = 1f - 0.12f * backP
    val predictiveShiftX = (if (predictiveSwipeFromRight) -1f else 1f) * 28f * backP
    val predictiveShiftY = predictiveTouchDeltaY * backP
    val predictiveAlpha = 1f - 0.14f * backP

    val geom = computeMorphWindowGeometry(
        morphFraction = morphFraction.value,
        orbCenter = orbCenterInWindow,
        windowCenter = windowCenterInWindow,
        windowSize = windowSizePx,
        orbDiameterPx = orbDiameterPx,
        predictiveScale = predictiveScale,
        predictiveShiftX = predictiveShiftX,
        predictiveShiftY = predictiveShiftY,
        predictiveAlpha = predictiveAlpha,
    )

    val cornerRadius = lerp(52f, 32f, morphFraction.value).dp
    val windowShape = RoundedCornerShape(cornerRadius)

    Box(modifier = Modifier.fillMaxSize()) {
        // 底部 ~1/4 空白遮罩：点击任意空白处立即收回到「智友」小球
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f * morphFraction.value * (1f - backP * 0.7f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = visible,
                ) { onDismiss() },
        )

        Surface(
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
                }
                .graphicsLayer {
                    scaleX = geom.scaleX
                    scaleY = geom.scaleY
                    translationX = geom.translationX
                    translationY = geom.translationY
                    alpha = geom.alpha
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
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(windowShape),
            ) {
                // 顶栏：智友同源头像 + 挂载插件实时胶囊 + 清空 + 收起回球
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
                        ZhiyouMiniAvatar(size = 32.dp)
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
