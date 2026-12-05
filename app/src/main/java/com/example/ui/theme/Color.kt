package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.example.data.AccentPalette

// Base obsidian surfaces (Dark)
val DarkBg = Color(0xFF081214)
val DarkSurface = Color(0xFF0B1619)
val DarkSurfaceLow = Color(0xFF0F1E22)
val DarkSurfaceCard = Color(0xFF13252A)
val DarkSurfaceHigh = Color(0xFF1A3036)
val DarkOutline = Color(0xFF28424A)
val DarkOutlineVariant = Color(0xFF1B3036)
val DarkOnSurface = Color(0xFFE7F3F5)
val DarkOnSurfaceVariant = Color(0xFF8FAAB1)

// True OLED black surfaces
val OledBg = Color(0xFF000000)
val OledSurface = Color(0xFF000000)
val OledSurfaceLow = Color(0xFF070A0B)
val OledSurfaceCard = Color(0xFF0D1113)
val OledSurfaceHigh = Color(0xFF141A1D)
val OledOutline = Color(0xFF222D31)
val OledOutlineVariant = Color(0xFF171F22)

// Crisp warm-cool Light surfaces
val LightBg = Color(0xFFF3F7F7)
val LightSurface = Color(0xFFF7FAFA)
val LightSurfaceLow = Color(0xFFEDF3F3)
val LightSurfaceCard = Color(0xFFFFFFFF)
val LightSurfaceHigh = Color(0xFFE3ECEC)
val LightOutline = Color(0xFFB5C7CA)
val LightOutlineVariant = Color(0xFFD2DFE1)
val LightOnSurface = Color(0xFF0C1C20)
val LightOnSurfaceVariant = Color(0xFF476066)

// Shared semantic accents
val StatusWarningDark = Color(0xFFFBBF24)
val StatusWarningLight = Color(0xFFB45309)
val StatusErrorDark = Color(0xFFF87171)
val StatusErrorLight = Color(0xFFDC2626)
val LaunchBackdrop = Color(0xFF081617)
val DockNightRed = Color(0xFFFF3B30)
val DockNightRedDim = Color(0xFF8A1F19)

fun buildColorScheme(
    palette: AccentPalette,
    darkTheme: Boolean,
    oledBlack: Boolean
): ColorScheme {
    val (pDark, pContainerDark, sDark, sContainerDark, tDark) = when (palette) {
        AccentPalette.FOREST, AccentPalette.DYNAMIC -> AccentSpec(
            primary = Color(0xFF10B981),
            primaryContainer = Color(0xFF064E3B),
            secondary = Color(0xFF22D3EE),
            secondaryContainer = Color(0xFF0E3E4A),
            tertiary = Color(0xFF34D399)
        )
        AccentPalette.OCEAN -> AccentSpec(
            primary = Color(0xFF06B6D4),
            primaryContainer = Color(0xFF0B3F4C),
            secondary = Color(0xFF38BDF8),
            secondaryContainer = Color(0xFF0C3654),
            tertiary = Color(0xFF2DD4BF)
        )
        AccentPalette.AMBER -> AccentSpec(
            primary = Color(0xFFF59E0B),
            primaryContainer = Color(0xFF4F2F06),
            secondary = Color(0xFFFB923C),
            secondaryContainer = Color(0xFF522509),
            tertiary = Color(0xFFFDE047)
        )
        AccentPalette.CRIMSON -> AccentSpec(
            primary = Color(0xFFF43F5E),
            primaryContainer = Color(0xFF5A1123),
            secondary = Color(0xFFFB7185),
            secondaryContainer = Color(0xFF4C1524),
            tertiary = Color(0xFFFDA4AF)
        )
        AccentPalette.VIOLET -> AccentSpec(
            primary = Color(0xFF8B5CF6),
            primaryContainer = Color(0xFF341C6E),
            secondary = Color(0xFF38BDF8),
            secondaryContainer = Color(0xFF103554),
            tertiary = Color(0xFFC084FC)
        )
    }

    val (pLight, pContainerLight, sLight, sContainerLight, tLight) = when (palette) {
        AccentPalette.FOREST, AccentPalette.DYNAMIC -> AccentSpec(
            primary = Color(0xFF047857),
            primaryContainer = Color(0xFFD1FAE5),
            secondary = Color(0xFF0E7490),
            secondaryContainer = Color(0xFFCFFAFE),
            tertiary = Color(0xFF059669)
        )
        AccentPalette.OCEAN -> AccentSpec(
            primary = Color(0xFF0E7490),
            primaryContainer = Color(0xFFCFFAFE),
            secondary = Color(0xFF0369A1),
            secondaryContainer = Color(0xFFE0F2FE),
            tertiary = Color(0xFF0F766E)
        )
        AccentPalette.AMBER -> AccentSpec(
            primary = Color(0xFFB45309),
            primaryContainer = Color(0xFFFEF3C7),
            secondary = Color(0xFFC2410C),
            secondaryContainer = Color(0xFFFFEDD5),
            tertiary = Color(0xFFA16207)
        )
        AccentPalette.CRIMSON -> AccentSpec(
            primary = Color(0xFFBE123C),
            primaryContainer = Color(0xFFFFE4E6),
            secondary = Color(0xFF9F1239),
            secondaryContainer = Color(0xFFFECDD3),
            tertiary = Color(0xFFE11D48)
        )
        AccentPalette.VIOLET -> AccentSpec(
            primary = Color(0xFF6D28D9),
            primaryContainer = Color(0xFFEDE9FE),
            secondary = Color(0xFF0369A1),
            secondaryContainer = Color(0xFFE0F2FE),
            tertiary = Color(0xFF7C3AED)
        )
    }

    return if (darkTheme) {
        darkColorScheme(
            primary = pDark,
            onPrimary = Color(0xFF03140E),
            primaryContainer = pContainerDark,
            onPrimaryContainer = Color(0xFFE6FFF7),
            secondary = sDark,
            onSecondary = Color(0xFF04171D),
            secondaryContainer = sContainerDark,
            onSecondaryContainer = Color(0xFFE0FAFF),
            tertiary = tDark,
            onTertiary = Color(0xFF051811),
            background = if (oledBlack) OledBg else DarkBg,
            onBackground = DarkOnSurface,
            surface = if (oledBlack) OledSurface else DarkSurface,
            onSurface = DarkOnSurface,
            surfaceVariant = if (oledBlack) OledSurfaceCard else DarkSurfaceCard,
            onSurfaceVariant = DarkOnSurfaceVariant,
            surfaceContainerLowest = if (oledBlack) OledBg else DarkBg,
            surfaceContainerLow = if (oledBlack) OledSurfaceLow else DarkSurfaceLow,
            surfaceContainer = if (oledBlack) OledSurfaceCard else DarkSurfaceCard,
            surfaceContainerHigh = if (oledBlack) OledSurfaceHigh else DarkSurfaceHigh,
            surfaceContainerHighest = if (oledBlack) Color(0xFF1B2327) else Color(0xFF213C43),
            outline = if (oledBlack) OledOutline else DarkOutline,
            outlineVariant = if (oledBlack) OledOutlineVariant else DarkOutlineVariant,
            error = StatusErrorDark,
            onError = Color(0xFF2B0707),
            errorContainer = Color(0xFF4C1111),
            onErrorContainer = Color(0xFFFEE2E2)
        )
    } else {
        lightColorScheme(
            primary = pLight,
            onPrimary = Color.White,
            primaryContainer = pContainerLight,
            onPrimaryContainer = Color(0xFF04261B),
            secondary = sLight,
            onSecondary = Color.White,
            secondaryContainer = sContainerLight,
            onSecondaryContainer = Color(0xFF05242E),
            tertiary = tLight,
            onTertiary = Color.White,
            background = LightBg,
            onBackground = LightOnSurface,
            surface = LightSurface,
            onSurface = LightOnSurface,
            surfaceVariant = LightSurfaceLow,
            onSurfaceVariant = LightOnSurfaceVariant,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = LightSurfaceLow,
            surfaceContainer = LightSurfaceCard,
            surfaceContainerHigh = LightSurfaceHigh,
            surfaceContainerHighest = Color(0xFFD7E4E5),
            outline = LightOutline,
            outlineVariant = LightOutlineVariant,
            error = StatusErrorLight,
            onError = Color.White,
            errorContainer = Color(0xFFFEE2E2),
            onErrorContainer = Color(0xFF7F1D1D)
        )
    }
}

private data class AccentSpec(
    val primary: Color,
    val primaryContainer: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val tertiary: Color
)
