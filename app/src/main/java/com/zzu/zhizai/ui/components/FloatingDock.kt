package com.zzu.zhizai.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 精简三核底层导航项（今日高频工作台 · 官网资讯雷达 · 低频工具与设置入口） */
enum class DockTab(val title: String, val icon: ImageVector) {
    TODAY("今日", Icons.Rounded.CalendarToday),
    RADAR("雷达", Icons.Rounded.Radar),
    MINE("我的", Icons.Rounded.PersonOutline),
}

internal fun resolveVisibleDockTabs(radarEnabled: Boolean): List<DockTab> =
    if (radarEnabled) DockTab.entries else listOf(DockTab.TODAY, DockTab.MINE)

/** 悬浮 Dock 停靠与横竖屏布局模式 */
enum class DockLayoutMode(
    val label: String,
    val shortBadge: String,
    val description: String,
) {
    BOTTOM_CENTER(
        label = "底部居中",
        shortBadge = "居中",
        description = "导航条放在底部正中，右下角留给智友",
    ),
    BOTTOM_RIGHT(
        label = "底部靠右",
        shortBadge = "底右",
        description = "贴近右手大拇指，智友会自动让到左边",
    ),
    RIGHT_VERTICAL(
        label = "右侧竖排",
        shortBadge = "竖右",
        description = "贴在屏幕右边，右手单手很好按",
    ),
    LEFT_VERTICAL(
        label = "左侧竖排",
        shortBadge = "竖左",
        description = "贴在屏幕左边，左手单手更好按",
    );

    val isVertical: Boolean
        get() = this == RIGHT_VERTICAL || this == LEFT_VERTICAL

    fun nextMode(): DockLayoutMode = when (this) {
        BOTTOM_CENTER -> BOTTOM_RIGHT
        BOTTOM_RIGHT -> RIGHT_VERTICAL
        RIGHT_VERTICAL -> LEFT_VERTICAL
        LEFT_VERTICAL -> BOTTOM_CENTER
    }
}

/**
 * 全面屏沉浸渐变护底 + 多方位单手悬浮胶囊 Dock。
 *
 * - 支持「底部居中」「底部靠右」「竖直靠右」「竖直靠左」四种停靠模式；
 * - 轻点末端微调图标或长按任一导航项即可循环切换停靠方向；
 * - 进入二级设置/插件页或展开 AI 浮窗时自动隐退收起。
 */
@Composable
fun FloatingDockOverlay(
    visible: Boolean,
    selectedTab: DockTab,
    dockLayout: DockLayoutMode,
    reserveCenterBuddySlot: Boolean,
    visibleTabs: List<DockTab> = DockTab.entries,
    onSelectTab: (DockTab) -> Unit,
    onCycleDockLayout: () -> Unit = {},
    onDockWidthChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val triggerCycle: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onCycleDockLayout()
    }

    LaunchedEffect(dockLayout.isVertical) {
        if (dockLayout.isVertical) {
            onDockWidthChanged(0)
        }
    }

    val endReserve by animateDpAsState(
        targetValue = when {
            dockLayout == DockLayoutMode.BOTTOM_RIGHT -> 12.dp
            reserveCenterBuddySlot -> 62.dp
            else -> 12.dp
        },
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "dockEndReserve",
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 仅横向底栏模式显示轻量底部渐变护底；竖排侧边模式保持整屏边缘透明沉浸
        AnimatedVisibility(
            visible = visible && !dockLayout.isVertical,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.58f to scheme.background.copy(alpha = 0.78f),
                            1f to scheme.background.copy(alpha = 0.96f),
                        )
                    ),
            )
        }

        // 横向底部悬浮胶囊（底部居中 / 底部靠右）
        AnimatedVisibility(
            visible = visible && !dockLayout.isVertical,
            enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 },
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(
                    start = if (dockLayout == DockLayoutMode.BOTTOM_RIGHT) 12.dp else 14.dp,
                    end = endReserve,
                    bottom = 14.dp,
                ),
        ) {
            val compactHorizontal = dockLayout == DockLayoutMode.BOTTOM_RIGHT
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = if (compactHorizontal) Alignment.CenterEnd else Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = scheme.surface.copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier.onSizeChanged { onDockWidthChanged(it.width) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (compactHorizontal) 2.dp else 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        visibleTabs.forEach { tab ->
                            DockTabPill(
                                tab = tab,
                                selected = selectedTab == tab,
                                vertical = false,
                                compact = compactHorizontal,
                                onClick = { onSelectTab(tab) },
                                onLongClick = triggerCycle,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .width(1.dp)
                                .height(16.dp)
                                .background(scheme.outlineVariant.copy(alpha = 0.55f)),
                        )
                        DockLayoutCycleChip(
                            vertical = false,
                            onClick = triggerCycle,
                        )
                    }
                }
            }
        }

        // 竖向靠右单手悬浮胶囊
        VerticalEdgeDockOverlay(
            visible = visible && dockLayout == DockLayoutMode.RIGHT_VERTICAL,
            alignRight = true,
            selectedTab = selectedTab,
            visibleTabs = visibleTabs,
            onSelectTab = onSelectTab,
            onCycleDockLayout = triggerCycle,
            modifier = Modifier.align(Alignment.BottomEnd),
        )

        // 竖向靠左单手悬浮胶囊
        VerticalEdgeDockOverlay(
            visible = visible && dockLayout == DockLayoutMode.LEFT_VERTICAL,
            alignRight = false,
            selectedTab = selectedTab,
            visibleTabs = visibleTabs,
            onSelectTab = onSelectTab,
            onCycleDockLayout = triggerCycle,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@Composable
private fun VerticalEdgeDockOverlay(
    visible: Boolean,
    alignRight: Boolean,
    selectedTab: DockTab,
    visibleTabs: List<DockTab>,
    onSelectTab: (DockTab) -> Unit,
    onCycleDockLayout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(240)) { if (alignRight) it / 2 else -it / 2 },
        exit = fadeOut(tween(160)) + slideOutHorizontally(tween(180)) { if (alignRight) it / 2 else -it / 2 },
        modifier = modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(
                start = if (alignRight) 0.dp else 10.dp,
                end = if (alignRight) 10.dp else 0.dp,
                bottom = 96.dp,
            ),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surface.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            shadowElevation = 10.dp,
            modifier = Modifier.width(56.dp),
        ) {
            Column(
                modifier = Modifier.padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                visibleTabs.forEach { tab ->
                    DockTabPill(
                        tab = tab,
                        selected = selectedTab == tab,
                        vertical = true,
                        compact = true,
                        onClick = { onSelectTab(tab) },
                        onLongClick = onCycleDockLayout,
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(vertical = 1.dp)
                        .width(24.dp)
                        .height(1.dp)
                        .background(scheme.outlineVariant.copy(alpha = 0.55f)),
                )
                DockLayoutCycleChip(
                    vertical = true,
                    onClick = onCycleDockLayout,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockTabPill(
    tab: DockTab,
    selected: Boolean,
    vertical: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val pillBg by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else Color.Transparent,
        animationSpec = tween(180),
        label = "dockPillBg",
    )
    val contentTint by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "dockPillInk",
    )

    val pillShape = if (vertical) RoundedCornerShape(23.dp) else RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .then(if (vertical) Modifier.fillMaxWidth() else Modifier)
            .clip(pillShape)
            .background(pillBg)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(
                horizontal = when {
                    vertical -> 2.dp
                    compact -> 11.dp
                    else -> 13.dp
                },
                vertical = if (vertical) 8.dp else 8.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (vertical) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.title,
                    tint = contentTint,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = tab.title,
                    color = contentTint,
                    fontSize = 10.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.title,
                    tint = contentTint,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = tab.title,
                    color = contentTint,
                    fontSize = if (compact) 12.sp else 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DockLayoutCycleChip(
    vertical: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val chipShape = if (vertical) {
        RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 23.dp, bottomEnd = 23.dp)
    } else {
        CircleShape
    }
    Box(
        modifier = Modifier
            .then(if (vertical) Modifier.width(46.dp).height(36.dp) else Modifier.size(34.dp))
            .clip(chipShape)
            .background(scheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.SwapHoriz,
            contentDescription = "切换导航栏停靠方向",
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
    }
}
