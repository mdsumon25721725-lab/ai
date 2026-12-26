package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class ProggyaExtendedColors(
    val verified: Color,
    val verifiedContainer: Color,
    val retryAmber: Color,
    val retryAmberContainer: Color,
    val userBubble: Color,
    val userBubbleText: Color,
    val aiSurface: Color,
    val codeBackground: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
)

private val DarkExtendedColors = ProggyaExtendedColors(
    verified = VerifiedEmerald,
    verifiedContainer = VerifiedEmeraldContainer,
    retryAmber = WarmAmber,
    retryAmberContainer = WarmAmberContainer,
    userBubble = AuroraTealContainer,
    userBubbleText = InkLightPrimary,
    aiSurface = ObsidianSurface,
    codeBackground = Color(0xFF081014),
    glowPrimary = AuroraTeal.copy(alpha = 0.14f),
    glowSecondary = WarmAmber.copy(alpha = 0.08f),
)

private val LightExtendedColors = ProggyaExtendedColors(
    verified = DeepEmerald,
    verifiedContainer = DeepEmeraldContainer,
    retryAmber = DeepAmber,
    retryAmberContainer = DeepAmberContainer,
    userBubble = DeepTealContainer,
    userBubbleText = DeepTealOnContainer,
    aiSurface = PorcelainSurface,
    codeBackground = Color(0xFF101C22),
    glowPrimary = DeepTeal.copy(alpha = 0.08f),
    glowSecondary = DeepAmber.copy(alpha = 0.06f),
)

val LocalProggyaColors = staticCompositionLocalOf { DarkExtendedColors }

private val DarkColorScheme = darkColorScheme(
    primary = AuroraTeal,
    onPrimary = AuroraTealDark,
    primaryContainer = AuroraTealContainer,
    onPrimaryContainer = AuroraTealSoft,
    secondary = WarmAmber,
    onSecondary = Color(0xFF281B00),
    secondaryContainer = WarmAmberContainer,
    onSecondaryContainer = WarmAmberText,
    tertiary = VerifiedEmerald,
    onTertiary = Color(0xFF042519),
    tertiaryContainer = VerifiedEmeraldContainer,
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = ObsidianBg,
    onBackground = InkLightPrimary,
    surface = ObsidianSurface,
    onSurface = InkLightPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = InkLightSecondary,
    surfaceContainerLowest = Color(0xFF081014),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF263B46),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = SoftCoralError,
    onError = Color(0xFF3F0609),
    errorContainer = SoftCoralContainer,
    onErrorContainer = Color(0xFFFECACA),
)

private val LightColorScheme = lightColorScheme(
    primary = DeepTeal,
    onPrimary = Color.White,
    primaryContainer = DeepTealContainer,
    onPrimaryContainer = DeepTealOnContainer,
    secondary = DeepAmber,
    onSecondary = Color.White,
    secondaryContainer = DeepAmberContainer,
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = DeepEmerald,
    onTertiary = Color.White,
    tertiaryContainer = DeepEmeraldContainer,
    onTertiaryContainer = Color(0xFF022C22),
    background = PorcelainBg,
    onBackground = InkDarkPrimary,
    surface = PorcelainSurface,
    onSurface = InkDarkPrimary,
    surfaceVariant = PorcelainSurfaceHigh,
    onSurfaceVariant = InkDarkSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FBFB),
    surfaceContainer = PorcelainSurfaceHigh,
    surfaceContainerHigh = PorcelainSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD0DFE0),
    outline = PorcelainOutline,
    outlineVariant = Color(0xFFDCE7E8),
    error = LightError,
    onError = Color.White,
    errorContainer = LightErrorContainer,
    onErrorContainer = Color(0xFF7F1D1D),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ProggyaTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalProggyaColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

object ProggyaTheme {
    val extended: ProggyaExtendedColors
        @Composable
        get() = LocalProggyaColors.current
}
