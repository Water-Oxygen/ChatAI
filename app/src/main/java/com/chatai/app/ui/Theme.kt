package com.chatai.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.chatai.app.data.AppSettings

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

/** 主题色预设 */
val ThemePresets: List<Pair<String, Long>> = listOf(
    "theme.color.indigo" to 0xFF5B5BD6,
    "theme.color.violet" to 0xFF8E5BD9,
    "theme.color.rose" to 0xFFC63D6E,
    "theme.color.coral" to 0xFFD95B43,
    "theme.color.amber" to 0xFFC77A16,
    "theme.color.pine" to 0xFF1F8A70,
    "theme.color.lake" to 0xFF0B7A9E,
    "theme.color.graphite" to 0xFF4A4E57
)

fun buildSeedScheme(seed: Color, dark: Boolean): ColorScheme {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seed.toArgb(), hsl)
    val h0 = hsl[0]
    val s0 = hsl[1]

    fun tone(h: Float, s: Float, l: Float): Color {
        val hh = ((h % 360f) + 360f) % 360f
        return Color(ColorUtils.HSLToColor(floatArrayOf(hh, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f)))).copy(alpha = 1f)
    }

    val chroma = s0 < 0.15f
    val sPrim = if (chroma) s0 else 0.62f
    val sSec = if (chroma) s0 else (s0 * 0.48f).coerceAtLeast(0.18f)
    val sTer = if (chroma) s0 else (s0 * 0.55f).coerceAtLeast(0.22f)
    val hTer = h0 + 55f

    return if (!dark) {
        lightColorScheme(
            primary = tone(h0, sPrim, 0.43f),
            onPrimary = Color.White,
            primaryContainer = tone(h0, if (chroma) s0 * 0.5f else 0.42f, 0.91f),
            onPrimaryContainer = tone(h0, sPrim, 0.20f),
            inversePrimary = tone(h0, sPrim, 0.78f),
            secondary = tone(h0, sSec, 0.45f),
            onSecondary = Color.White,
            secondaryContainer = tone(h0, sSec * 0.7f, 0.92f),
            onSecondaryContainer = tone(h0, sSec, 0.22f),
            tertiary = tone(hTer, sTer, 0.42f),
            onTertiary = Color.White,
            tertiaryContainer = tone(hTer, sTer * 0.65f, 0.91f),
            onTertiaryContainer = tone(hTer, sTer, 0.22f),
            background = Color.White,
            onBackground = Color(0xFF1B1B1F),
            surface = Color.White,
            onSurface = Color(0xFF1B1B1F),
            surfaceVariant = tone(h0, 0.10f, 0.92f),
            onSurfaceVariant = tone(h0, 0.08f, 0.36f),
            surfaceTint = tone(h0, sPrim, 0.43f),
            inverseSurface = Color(0xFF303036),
            inverseOnSurface = Color(0xFFF2F1F6),
            error = Color(0xFFB3261E),
            onError = Color.White,
            errorContainer = Color(0xFFF9DEDC),
            onErrorContainer = Color(0xFF410E0B),
            outline = tone(h0, 0.07f, 0.50f),
            outlineVariant = tone(h0, 0.07f, 0.80f),
            scrim = Color.Black,
            surfaceBright = Color.White,
            surfaceDim = tone(h0, 0.08f, 0.88f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = tone(h0, 0.16f, 0.975f),
            surfaceContainer = tone(h0, 0.16f, 0.955f),
            surfaceContainerHigh = tone(h0, 0.16f, 0.935f),
            surfaceContainerHighest = tone(h0, 0.16f, 0.915f)
        )
    } else {
        darkColorScheme(
            primary = tone(h0, if (chroma) s0 * 0.4f else 0.50f, 0.80f),
            onPrimary = tone(h0, sPrim, 0.20f),
            primaryContainer = tone(h0, if (chroma) s0 * 0.4f else 0.34f, 0.32f),
            onPrimaryContainer = tone(h0, if (chroma) s0 * 0.4f else 0.40f, 0.92f),
            inversePrimary = tone(h0, sPrim, 0.43f),
            secondary = tone(h0, sSec, 0.78f),
            onSecondary = tone(h0, sSec, 0.20f),
            secondaryContainer = tone(h0, sSec * 0.8f, 0.28f),
            onSecondaryContainer = tone(h0, sSec * 0.8f, 0.92f),
            tertiary = tone(hTer, sTer, 0.78f),
            onTertiary = tone(hTer, sTer, 0.20f),
            tertiaryContainer = tone(hTer, sTer * 0.8f, 0.30f),
            onTertiaryContainer = tone(hTer, sTer, 0.92f),
            background = tone(h0, 0.10f, 0.075f),
            onBackground = Color(0xFFE6E4EA),
            surface = tone(h0, 0.10f, 0.075f),
            onSurface = Color(0xFFE6E4EA),
            surfaceVariant = tone(h0, 0.12f, 0.24f),
            onSurfaceVariant = tone(h0, 0.08f, 0.80f),
            surfaceTint = tone(h0, 0.50f, 0.80f),
            inverseSurface = Color(0xFFE6E4EA),
            inverseOnSurface = Color(0xFF303036),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            errorContainer = Color(0xFF8C1D18),
            onErrorContainer = Color(0xFFF9DEDC),
            outline = tone(h0, 0.08f, 0.56f),
            outlineVariant = tone(h0, 0.10f, 0.30f),
            scrim = Color.Black,
            surfaceBright = tone(h0, 0.08f, 0.30f),
            surfaceDim = tone(h0, 0.10f, 0.075f),
            surfaceContainerLowest = tone(h0, 0.10f, 0.05f),
            surfaceContainerLow = tone(h0, 0.10f, 0.095f),
            surfaceContainer = tone(h0, 0.10f, 0.12f),
            surfaceContainerHigh = tone(h0, 0.10f, 0.15f),
            surfaceContainerHighest = tone(h0, 0.10f, 0.19f)
        )
    }
}

fun scaledTypography(scale: Float): Typography {
    val base = Typography()
    fun TextStyle.s(): TextStyle = copy(
        fontSize = fontSize * scale,
        lineHeight = lineHeight * scale,
        letterSpacing = letterSpacing * scale
    )
    return Typography(
        displayLarge = base.displayLarge.s().copy(fontWeight = FontWeight.SemiBold),
        displayMedium = base.displayMedium.s().copy(fontWeight = FontWeight.SemiBold),
        displaySmall = base.displaySmall.s().copy(fontWeight = FontWeight.SemiBold),
        headlineLarge = base.headlineLarge.s().copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.s().copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.s().copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.s().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.s().copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.s().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.s().copy(fontSize = 16.sp * scale, lineHeight = 25.sp * scale),
        bodyMedium = base.bodyMedium.s(),
        bodySmall = base.bodySmall.s(),
        labelLarge = base.labelLarge.s(),
        labelMedium = base.labelMedium.s(),
        labelSmall = base.labelSmall.s()
    )
}

@Composable
fun ChatAiTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = remember(dark, settings.themeColor, settings.dynamicColor) {
        if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            buildSeedScheme(Color(settings.themeColor), dark)
        }
    }
    val typography = remember(settings.fontScale) { scaledTypography(settings.fontScale) }
    MaterialTheme(
        colorScheme = scheme,
        shapes = AppShapes,
        typography = typography,
        content = content
    )
}

fun isDarkTheme(settings: AppSettings): Boolean = when (settings.themeMode) {
    "light" -> false
    "dark" -> true
    else -> false // 界面层会结合系统状态判断
}

/** 常用功能等快捷卡片的彩色色块：沿用当前主题色相，但拉开色相间隔，保证多彩且与主题协调 */
@Composable
fun rememberQuickTilePalette(): List<Color> {
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    return remember(primary, surface) {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(primary.toArgb(), hsl)
        val h0 = hsl[0]
        val dark = surface.luminance() < 0.5f
        val sat = if (hsl[1] < 0.12f) 0.22f else hsl[1].coerceIn(0.35f, 0.85f)
        fun tone(hue: Float, s: Float, l: Float): Color {
            val hh = ((hue % 360f) + 360f) % 360f
            return Color(ColorUtils.HSLToColor(floatArrayOf(hh, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f)))).copy(alpha = 1f)
        }
        val offsets = listOf(0f, 42f, -42f, 86f, -86f, 150f)
        offsets.mapIndexed { index, offset ->
            if (dark) {
                tone(h0 + offset, sat * 0.42f, 0.26f + (index % 2) * 0.035f)
            } else {
                tone(h0 + offset, sat * 0.48f, 0.90f + (index % 2) * 0.02f)
            }
        }
    }
}
