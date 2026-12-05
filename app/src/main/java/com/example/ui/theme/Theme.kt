package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.AccentPalette
import com.example.data.CornerStyle
import com.example.data.FontScaleOption
import com.example.data.ThemeMode
import com.example.data.UserPreferences

@Composable
fun VenuServerTheme(
    preferences: UserPreferences = UserPreferences(),
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (preferences.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.OLED -> true
    }
    val useOled = preferences.themeMode == ThemeMode.OLED
    val context = LocalContext.current

    val colorScheme = if (preferences.accentPalette == AccentPalette.DYNAMIC &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (useOled) {
            base.copy(
                background = OledBg,
                surface = OledSurface,
                surfaceContainerLowest = OledBg,
                surfaceContainerLow = OledSurfaceLow,
                surfaceContainer = OledSurfaceCard,
                surfaceContainerHigh = OledSurfaceHigh,
                outline = OledOutline,
                outlineVariant = OledOutlineVariant
            )
        } else {
            base
        }
    } else {
        buildColorScheme(
            palette = preferences.accentPalette,
            darkTheme = useDark,
            oledBlack = useOled
        )
    }

    val shapes = buildShapes(preferences.cornerStyle)
    val typography = buildAppTypography(preferences.fontScale.multiplier)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = shapes,
        content = content
    )
}

private fun buildShapes(style: CornerStyle): Shapes = Shapes(
    extraSmall = RoundedCornerShape((style.chipDp - 2).coerceAtLeast(4).dp),
    small = RoundedCornerShape(style.chipDp.dp),
    medium = RoundedCornerShape(style.cardDp.dp),
    large = RoundedCornerShape((style.cardDp + 4).dp),
    extraLarge = RoundedCornerShape((style.cardDp + 10).dp)
)
