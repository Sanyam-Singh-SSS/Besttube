package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.model.ThemeMode

private val ExpressiveDarkScheme = darkColorScheme(
    primary = PulseCrimson,
    onPrimary = PulseOnCrimson,
    primaryContainer = PulseCrimsonContainer,
    onPrimaryContainer = PulseOnCrimsonContainer,
    secondary = PulsePeach,
    onSecondary = PulseOnPeach,
    secondaryContainer = PulsePeachContainer,
    onSecondaryContainer = PulseOnPeachContainer,
    tertiary = PulseMint,
    onTertiary = PulseOnMint,
    tertiaryContainer = PulseMintContainer,
    onTertiaryContainer = PulseOnMintContainer,
    background = ObsidianBg,
    onBackground = Color(0xFFF3EFF4),
    surface = ObsidianSurface,
    onSurface = Color(0xFFF3EFF4),
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = Color(0xFFC2BECA),
    surfaceContainerLowest = Color(0xFF09090C),
    surfaceContainerLow = ObsidianSurfaceLow,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant
)

private val ExpressiveLightScheme = lightColorScheme(
    primary = PulseCrimsonLight,
    onPrimary = Color.White,
    primaryContainer = PulseCrimsonContainerLight,
    onPrimaryContainer = PulseOnCrimsonContainerLight,
    secondary = PulsePeachLight,
    onSecondary = Color.White,
    secondaryContainer = PulsePeachContainerLight,
    onSecondaryContainer = Color(0xFF3A0B02),
    tertiary = PulseMintLight,
    onTertiary = Color.White,
    tertiaryContainer = PulseMintContainerLight,
    onTertiaryContainer = Color(0xFF002118),
    background = LightCanvas,
    onBackground = Color(0xFF1D1A1D),
    surface = LightCanvas,
    onSurface = Color(0xFF1D1A1D),
    surfaceContainerLow = Color(0xFFFAF2F3),
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceHigh,
    surfaceContainerHighest = Color(0xFFE5D9DC),
    outline = Color(0xFF837377),
    outlineVariant = Color(0xFFD5C2C6)
)

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun PulseTubeTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    dynamicColor: Boolean = true,
    amoledBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val context = LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ExpressiveDarkScheme
        else -> ExpressiveLightScheme
    }

    val finalScheme = if (darkTheme && amoledBlack) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0D),
            surfaceContainer = Color(0xFF121217)
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = finalScheme,
        typography = Typography,
        shapes = ExpressiveShapes,
        content = content
    )
}
