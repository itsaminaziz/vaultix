package com.example.ui.compose.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.example.domain.model.ThemeMode

@Immutable
data class VaultixPalette(
    val isDark: Boolean,
    val background: Color,
    val primaryOrange: Color,
    val buttonOrange: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textOnOrange: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassSurfaceSubtle: Color,
    val glassBorder: Color,
    val glassBorderSoft: Color,
    val glassHighlight: Color,
    val glassBlurTint: Color,
    val ambientShadow: Color,
    val orangeShadow: Color,
    val danger: Color,
    val dangerSurface: Color,
    val warning: Color,
    val warningSurface: Color,
    val scrim: Color,
    val pillDark: Color
)

val LightVaultixPalette = VaultixPalette(
    isDark = false,
    background = Color(0xFFF7F5F3),
    primaryOrange = Color(0xFFB65A27),
    buttonOrange = Color(0xFFE87525),
    textPrimary = Color(0xFF29262A),
    textSecondary = Color(0xFF77747A),
    textOnOrange = Color(0xFFFFFFFF),
    glassSurface = Color(0x59FFFFFF),        // rgba(255, 255, 255, 0.35)
    glassSurfaceElevated = Color(0x78FFFFFF),// slightly denser glass for floating nav/popups
    glassSurfaceSubtle = Color(0x47FFFFFF),  // lighter glass for nested chips/badges
    glassBorder = Color(0xBFFFFFFF),         // rgba(255, 255, 255, 0.75)
    glassBorderSoft = Color(0x73FFFFFF),
    glassHighlight = Color(0xCCFFFFFF),
    glassBlurTint = Color(0x70FFFFFF),
    ambientShadow = Color(0x1C3B281B),
    orangeShadow = Color(0x4CB65A27),
    danger = Color(0xFFC53030),
    dangerSurface = Color(0x22C53030),
    warning = Color(0xFFB65A27),
    warningSurface = Color(0x1FE87525),
    scrim = Color(0x52000000),
    pillDark = Color(0xB329262A)
)

val DarkVaultixPalette = VaultixPalette(
    isDark = true,
    background = Color(0xFF000000),
    primaryOrange = Color(0xFFB65A27),
    buttonOrange = Color(0xFFE87525),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFFA1A1AA),
    textOnOrange = Color(0xFFFFFFFF),
    glassSurface = Color(0x14FFFFFF),
    glassSurfaceElevated = Color(0xF2121212),
    glassSurfaceSubtle = Color(0x12FFFFFF),
    glassBorder = Color(0x2EFFFFFF),
    glassBorderSoft = Color(0x17FFFFFF),
    glassHighlight = Color(0x00000000),
    glassBlurTint = Color(0xEB121212),
    ambientShadow = Color(0xB3000000),
    orangeShadow = Color(0x55E87525),
    danger = Color(0xFFF87171),
    dangerSurface = Color(0x24F87171),
    warning = Color(0xFFE87525),
    warningSurface = Color(0x22E87525),
    scrim = Color(0xB3000000),
    pillDark = Color(0xCC000000)
)

val LocalVaultixPalette = staticCompositionLocalOf { LightVaultixPalette }

@Composable
fun VaultixTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val palette = if (isDark) DarkVaultixPalette else LightVaultixPalette
    val fontFamily = FontFamily.SansSerif

    val materialColorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.buttonOrange,
            onPrimary = palette.textOnOrange,
            secondary = palette.primaryOrange,
            onSecondary = palette.textOnOrange,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.background,
            onSurface = palette.textPrimary,
            error = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.buttonOrange,
            onPrimary = palette.textOnOrange,
            secondary = palette.primaryOrange,
            onSecondary = palette.textOnOrange,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.background,
            onSurface = palette.textPrimary,
            error = palette.danger
        )
    }

    val baseTypography = Typography()
    val typography = Typography(
        displayLarge = baseTypography.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = baseTypography.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = baseTypography.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = baseTypography.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = baseTypography.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = baseTypography.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = baseTypography.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = baseTypography.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = baseTypography.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = baseTypography.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = baseTypography.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = baseTypography.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = baseTypography.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = baseTypography.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = baseTypography.labelSmall.copy(fontFamily = fontFamily)
    )

    CompositionLocalProvider(LocalVaultixPalette provides palette) {
        MaterialTheme(
            colorScheme = materialColorScheme,
            typography = typography,
            content = content
        )
    }
}
