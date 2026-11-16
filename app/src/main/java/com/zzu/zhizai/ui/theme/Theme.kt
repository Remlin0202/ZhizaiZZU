package com.zzu.zhizai.ui.theme

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// 低饱和「雾霭灰蓝」莫兰迪兜底色板（Android 12 以下或关闭壁纸取色时保持统一低饱和质感）
private val MistLightColorScheme = lightColorScheme(
    primary = Color(0xFF4A5F7A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDE5F1),
    onPrimaryContainer = Color(0xFF22344B),
    secondary = Color(0xFF566070),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7EAF0),
    onSecondaryContainer = Color(0xFF383F4B),
    tertiary = Color(0xFF6A583E),
    tertiaryContainer = Color(0xFFF2ECE3),
    onTertiaryContainer = Color(0xFF3E3020),
    background = Color(0xFFF6F7FA),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFEFF1F6),
    onSurfaceVariant = Color(0xFF45484F),
    outline = Color(0xFFC3C7D1),
    outlineVariant = Color(0xFFD9DDE7),
)

private val MistDarkColorScheme = darkColorScheme(
    primary = Color(0xFF9CB1CA),
    onPrimary = Color(0xFF142232),
    primaryContainer = Color(0xFF2B394B),
    onPrimaryContainer = Color(0xFFD5E2F2),
    secondary = Color(0xFFB8C0CC),
    onSecondary = Color(0xFF222730),
    secondaryContainer = Color(0xFF282D35),
    onSecondaryContainer = Color(0xFFCED3DC),
    tertiary = Color(0xFFD8C4A8),
    tertiaryContainer = Color(0xFF322B24),
    onTertiaryContainer = Color(0xFFEEDCC3),
    background = Color(0xFF121417),
    onBackground = Color(0xFFE6E8EC),
    surface = Color(0xFF1B1E23),
    onSurface = Color(0xFFE6E8EC),
    surfaceVariant = Color(0xFF22262C),
    onSurfaceVariant = Color(0xFFB2B7C0),
    outline = Color(0xFF444B57),
    outlineVariant = Color(0xFF323842),
)

@Suppress("DEPRECATION")
@Composable
fun ZhizaiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) {
                dynamicDarkColorScheme(context).let { base ->
                    base.copy(surface = base.surfaceContainer)
                }
            } else {
                dynamicLightColorScheme(context).let { base ->
                    base.copy(
                        background = base.surfaceContainerLow,
                        surface = base.surfaceContainerLowest,
                    )
                }
            }
        }
        darkTheme -> MistDarkColorScheme
        else -> MistLightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = AndroidColor.TRANSPARENT
            window.navigationBarColor = AndroidColor.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
