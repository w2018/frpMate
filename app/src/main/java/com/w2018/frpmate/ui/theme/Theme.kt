package com.w2018.frpmate.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.Activity
import androidx.core.view.WindowCompat

/** 原型 design/prototype.html 的设计令牌，深/浅两套。 */
@Immutable
data class FrpPalette(
    val bg: Color,
    val bg2: Color,
    val surface: Color,      // 设备/页面底色
    val card: Color,
    val card2: Color,
    val line: Color,
    val line2: Color,
    val text: Color,
    val muted: Color,
    val muted2: Color,
    val accent: Color,
    val accent2: Color,
    val ok: Color,
    val warn: Color,
    val err: Color,
    val violet: Color,
    val isDark: Boolean,
    // 日志面板（对应原型 --logbg / --logtx / --logtime / --lv-*）
    val logBg: Color,
    val logTx: Color,
    val logTime: Color,
    val lvInfo: Color,
    val lvWarn: Color,
    val lvErr: Color,
    val lvDbg: Color,
)

val DarkPalette = FrpPalette(
    bg = Color(0xFF070C17),
    bg2 = Color(0xFF0C1424),
    surface = Color(0xFF0E1729),
    card = Color(0xFF121D33),
    card2 = Color(0xFF18243F),
    line = Color(0xFF22314F),
    line2 = Color(0xFF2C3D61),
    text = Color(0xFFE9EFFB),
    muted = Color(0xFF8EA3C7),
    muted2 = Color(0xFF63799E),
    accent = Color(0xFF4F8CFF),
    accent2 = Color(0xFF22D3EE),
    ok = Color(0xFF22C55E),
    warn = Color(0xFFF59E0B),
    err = Color(0xFFEF4444),
    violet = Color(0xFFA78BFA),
    isDark = true,
    logBg = Color(0xFF060B16),
    logTx = Color(0xFFC2D2EA),
    logTime = Color(0xFF5D7699),
    lvInfo = Color(0xFF6BA5FF),
    lvWarn = Color(0xFFF1A63C),
    lvErr = Color(0xFFFF6B6B),
    lvDbg = Color(0xFF5B6F92),
)

val LightPalette = FrpPalette(
    bg = Color(0xFFEEF2F9),
    bg2 = Color(0xFFE4EBF6),
    surface = Color(0xFFFFFFFF),
    card = Color(0xFFF4F7FD),
    card2 = Color(0xFFEAF0FA),
    line = Color(0xFFDDE6F4),
    line2 = Color(0xFFC9D6EC),
    text = Color(0xFF12203A),
    muted = Color(0xFF5B6F92),
    muted2 = Color(0xFF8194B4),
    accent = Color(0xFF4F8CFF),
    accent2 = Color(0xFF22D3EE),
    ok = Color(0xFF22C55E),
    warn = Color(0xFFF59E0B),
    err = Color(0xFFEF4444),
    violet = Color(0xFFA78BFA),
    isDark = false,
    logBg = Color(0xFFF7F9FD),
    logTx = Color(0xFF2F3F5C),
    logTime = Color(0xFF7B8DB0),
    lvInfo = Color(0xFF0B63C5),
    lvWarn = Color(0xFFA45A00),
    lvErr = Color(0xFFC01839),
    lvDbg = Color(0xFF5B6F92),
)

val LocalFrpPalette = staticCompositionLocalOf { LightPalette }

/** 等宽字体（地址、端口、配置、日志统一用它）。 */
val MonoFamily = FontFamily.Monospace

/** 代理类型标签配色，与原型 .tg.* 对应。 */
fun FrpPalette.tagBg(type: String): Color = when (type.lowercase()) {
    "tcp" -> Color(0x294F8CFF)
    "udp" -> Color(0x2622D3EE)
    "http" -> Color(0x29A78BFA)
    "https" -> Color(0x29F472B6)
    "tcpmux" -> Color(0x292DD4BF)
    "stcp" -> Color(0x29F59E0B)
    "sudp" -> Color(0x29FB923C)
    "xtcp" -> Color(0x29EF4444)
    else -> Color(0x1A94A3B8)
}

fun FrpPalette.tagFg(type: String): Color = when (type.lowercase()) {
    "tcp" -> Color(0xFF7FB0FF)
    "udp" -> Color(0xFF67E0EF)
    "http" -> Color(0xFFC4B2FF)
    "https" -> Color(0xFFF7A8D6)
    "tcpmux" -> Color(0xFF5FE3D0)
    "stcp" -> Color(0xFFF5C56B)
    "sudp" -> Color(0xFFFBB082)
    "xtcp" -> Color(0xFFFF9A9A)
    else -> Color(0xFF94A3B8)
}

private val FrpTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3f.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 13.5f.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.1f.sp),
    bodySmall = TextStyle(fontSize = 11.5f.sp, fontWeight = FontWeight.Medium),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6f.sp),
    labelSmall = TextStyle(fontSize = 10.5f.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6f.sp),
)

@Composable
fun Frp2AndroidTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(
            primary = p.accent, onPrimary = Color.White,
            secondary = p.accent2, background = p.bg, onBackground = p.text,
            surface = p.card, onSurface = p.text, surfaceVariant = p.card2,
            onSurfaceVariant = p.muted, outline = p.line2, error = p.err,
        )
    } else {
        lightColorScheme(
            primary = p.accent, onPrimary = Color.White,
            secondary = p.accent2, background = p.bg, onBackground = p.text,
            surface = p.card, onSurface = p.text, surfaceVariant = p.card2,
            onSurfaceVariant = p.muted, outline = p.line2, error = p.err,
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // 状态栏/导航栏图标深浅跟随主题，否则深色主题下图标会隐形
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(p.bg.toArgb()),
            )
        }
    }
    CompositionLocalProvider(LocalFrpPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = FrpTypography, content = content)
    }
}

/** 原型里的圆角与尺寸常量。 */
object Dimens {
    val cardRadius = 22.dp
    val innerRadius = 16.dp
    val smallRadius = 11.dp
    val chipRadius = 10.dp
    val bigButton = 132.dp
    val pagePadding = 15.dp
    val tabBarHeight = 66.dp
}