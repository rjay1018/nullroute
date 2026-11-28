package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class NullRouteExtendedColors(
    val shieldActive: Color,
    val shieldActiveContainer: Color,
    val blocked: Color,
    val blockedContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val subtleBorder: Color,
    val elevatedCard: Color
)

val LocalNullRouteColors = staticCompositionLocalOf {
    NullRouteExtendedColors(
        shieldActive = SignalEmerald,
        shieldActiveContainer = DeepEmeraldContainer,
        blocked = ThreatCoral,
        blockedContainer = DeepCoralContainer,
        warning = StandbyAmber,
        warningContainer = DeepAmberContainer,
        info = TelemetryCyan,
        infoContainer = DeepCyanContainer,
        subtleBorder = SlateBorder,
        elevatedCard = GraphiteElevated
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = SignalEmerald,
    onPrimary = OnEmeraldDark,
    primaryContainer = DeepEmeraldContainer,
    onPrimaryContainer = SignalEmerald,
    secondary = TelemetryCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = DeepCyanContainer,
    onSecondaryContainer = TelemetryCyan,
    tertiary = StandbyAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = DeepAmberContainer,
    onTertiaryContainer = StandbyAmber,
    error = ThreatCoral,
    onError = OnCoralDark,
    errorContainer = DeepCoralContainer,
    onErrorContainer = ThreatCoral,
    background = ObsidianBg,
    onBackground = IceWhite,
    surface = CarbonSurface,
    onSurface = IceWhite,
    surfaceVariant = GraphiteElevated,
    onSurfaceVariant = CoolSilver,
    outline = SlateBorder,
    outlineVariant = Color(0xFF1A2533)
)

private val LightColorScheme = lightColorScheme(
    primary = ForestEmerald,
    onPrimary = PureCardLight,
    primaryContainer = MintContainerLight,
    onPrimaryContainer = Color(0xFF003B24),
    secondary = CyanLight,
    onSecondary = PureCardLight,
    secondaryContainer = CyanContainerLight,
    onSecondaryContainer = Color(0xFF00354D),
    tertiary = AmberLight,
    onTertiary = PureCardLight,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = Color(0xFF422700),
    error = CrimsonLight,
    onError = PureCardLight,
    errorContainer = RoseContainerLight,
    onErrorContainer = Color(0xFF5A0A17),
    background = AlabasterBg,
    onBackground = InkCharcoal,
    surface = PureCardLight,
    onSurface = InkCharcoal,
    surfaceVariant = MistSurfaceLight,
    onSurfaceVariant = SlateMutedLight,
    outline = HairlineLight,
    outlineVariant = Color(0xFFE0EAE7)
)

private val DarkExtendedColors = NullRouteExtendedColors(
    shieldActive = SignalEmerald,
    shieldActiveContainer = DeepEmeraldContainer,
    blocked = ThreatCoral,
    blockedContainer = DeepCoralContainer,
    warning = StandbyAmber,
    warningContainer = DeepAmberContainer,
    info = TelemetryCyan,
    infoContainer = DeepCyanContainer,
    subtleBorder = SlateBorder,
    elevatedCard = GraphiteElevated
)

private val LightExtendedColors = NullRouteExtendedColors(
    shieldActive = ForestEmerald,
    shieldActiveContainer = MintContainerLight,
    blocked = CrimsonLight,
    blockedContainer = RoseContainerLight,
    warning = AmberLight,
    warningContainer = AmberContainerLight,
    info = CyanLight,
    infoContainer = CyanContainerLight,
    subtleBorder = HairlineLight,
    elevatedCard = PureCardLight
)

val NullRouteShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

enum class ThemeMode {
    DARK, LIGHT, SYSTEM
}

@Composable
fun NullRouteTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val extendedColors = if (useDark) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalNullRouteColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NullRouteTypography,
            shapes = NullRouteShapes,
            content = content
        )
    }
}
