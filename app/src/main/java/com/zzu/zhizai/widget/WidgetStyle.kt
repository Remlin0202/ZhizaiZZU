package com.zzu.zhizai.widget

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.zzu.zhizai.core.AppGraph
import kotlin.math.abs

/**
 * 桌面小组件统一配色与色调工具：
 * 跟随 App「动态取色 / 雾霾素雅」设置与系统深浅模式，为 RemoteViews 提供高对比度色板。
 */
internal data class WidgetPalette(
    val isNight: Boolean,
    val bg: Int,
    val text: Int,
    val textDim: Int,
    val textHint: Int,
    val accent: Int,
    val divider: Int,
    val error: Int,
) {
    fun textOn(backgroundColor: Int): Int {
        return if (ColorUtils.calculateLuminance(backgroundColor) < 0.45) {
            AndroidColor.WHITE
        } else {
            0xFF1A1C1E.toInt()
        }
    }
}

internal object WidgetStyle {

    private val COURSE_BAR_LIGHT = intArrayOf(
        0xFF4A5F7A.toInt(),
        0xFF3E7B78.toInt(),
        0xFF6A583E.toInt(),
        0xFF566B95.toInt(),
        0xFF7D5A68.toInt(),
        0xFF4D774E.toInt(),
    )

    private val COURSE_BAR_DARK = intArrayOf(
        0xFF9CB1CA.toInt(),
        0xFF83C5BE.toInt(),
        0xFFD8C4A8.toInt(),
        0xFFA6BBE8.toInt(),
        0xFFD7A8BA.toInt(),
        0xFF98C99A.toInt(),
    )

    fun palette(context: Context): WidgetPalette {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val isNight = uiMode == Configuration.UI_MODE_NIGHT_YES
        val dynamicEnabled = runCatching {
            AppGraph.get(context).prefsStore.uiPrefsFlow.value.dynamicColorEnabled
        }.getOrDefault(true)

        if (dynamicEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val scheme = if (isNight) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            return WidgetPalette(
                isNight = isNight,
                bg = if (isNight) scheme.surfaceContainer.toArgb() else scheme.surfaceContainerLowest.toArgb(),
                text = scheme.onSurface.toArgb(),
                textDim = scheme.onSurfaceVariant.toArgb(),
                textHint = scheme.onSurfaceVariant.copy(alpha = 0.65f).toArgb(),
                accent = scheme.primary.toArgb(),
                divider = scheme.outlineVariant.toArgb(),
                error = scheme.error.toArgb(),
            )
        }

        return if (isNight) {
            WidgetPalette(
                isNight = true,
                bg = 0xFF1B1E23.toInt(),
                text = 0xFFE6E8EC.toInt(),
                textDim = 0xFFB2B7C0.toInt(),
                textHint = 0xFF8A919C.toInt(),
                accent = 0xFF9CB1CA.toInt(),
                divider = 0xFF323842.toInt(),
                error = 0xFFF2B8B5.toInt(),
            )
        } else {
            WidgetPalette(
                isNight = false,
                bg = 0xFFFFFFFF.toInt(),
                text = 0xFF191C20.toInt(),
                textDim = 0xFF45484F.toInt(),
                textHint = 0xFF747984.toInt(),
                accent = 0xFF4A5F7A.toInt(),
                divider = 0xFFD9DDE7.toInt(),
                error = 0xFFB3261E.toInt(),
            )
        }
    }

    fun courseColor(courseName: String, palette: WidgetPalette): Int {
        val clean = courseName.substringBefore(" [").trim()
        val choices = if (palette.isNight) COURSE_BAR_DARK else COURSE_BAR_LIGHT
        if (clean.isEmpty()) return palette.accent
        val idx = abs(clean.hashCode()) % choices.size
        return choices[idx]
    }

    fun tintBackground(views: RemoteViews, viewId: Int, color: Int) {
        views.setColorStateList(viewId, "setBackgroundTintList", ColorStateList.valueOf(color))
    }
}
