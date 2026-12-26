package com.tuvin.pixelautomations.classic

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.tuvin.pixelautomations.ui.ThemeMode
import com.tuvin.pixelautomations.ui.ThemeSettings

/** Teal with a warm orange. The roles that aren't set here, such as those of dialogs, have Material's own colours. */
private val light = lightColorScheme(
    primary = Color(0xFF0D9488),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA7F3E4),
    onPrimaryContainer = Color(0xFF00201B),
    secondary = Color(0xFF4A635E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE8E1),
    onSecondaryContainer = Color(0xFF06201C),
    tertiary = Color(0xFFEA580C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDBC8),
    onTertiaryContainer = Color(0xFF351000),
    background = Color(0xFFF5FAF8),
    onBackground = Color(0xFF171D1C),
    surface = Color(0xFFF5FAF8),
    onSurface = Color(0xFF171D1C),
    surfaceVariant = Color(0xFFDAE5E1),
    onSurfaceVariant = Color(0xFF3F4946),
    surfaceContainer = Color(0xFFEAF1EE),
    surfaceContainerHigh = Color(0xFFE4EBE8),
    outline = Color(0xFF6F7976),
    outlineVariant = Color(0xFFBEC9C4),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF2C3230),
    inverseOnSurface = Color(0xFFECF2EF),
    inversePrimary = Color(0xFF5BD6C5),
)

private val dark = darkColorScheme(
    primary = Color(0xFF5BD6C5),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005048),
    onPrimaryContainer = Color(0xFFA7F3E4),
    secondary = Color(0xFFB1CCC5),
    onSecondary = Color(0xFF1C3531),
    secondaryContainer = Color(0xFF334B47),
    onSecondaryContainer = Color(0xFFCCE8E1),
    tertiary = Color(0xFFFFB68E),
    onTertiary = Color(0xFF561F00),
    tertiaryContainer = Color(0xFF7A2E00),
    onTertiaryContainer = Color(0xFFFFDBC8),
    background = Color(0xFF0E1513),
    onBackground = Color(0xFFDEE4E1),
    surface = Color(0xFF0E1513),
    onSurface = Color(0xFFDEE4E1),
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = Color(0xFFBEC9C4),
    surfaceContainer = Color(0xFF1B211F),
    surfaceContainerHigh = Color(0xFF252B29),
    outline = Color(0xFF899390),
    outlineVariant = Color(0xFF3F4946),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFDEE4E1),
    inverseOnSurface = Color(0xFF2C3230),
    inversePrimary = Color(0xFF006A60),
)

/** For OLED screens. */
private val black = dark.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainer = Color(0xFF0C0C0C),
    surfaceContainerHigh = Color(0xFF161616),
    surfaceVariant = Color(0xFF1C1C1C),
)

/** The classic colours for the theme picked in Settings, with Material's own text sizes and corners. */
@Composable
fun ClassicTheme(content: @Composable () -> Unit) {
    val scheme = when {
        !ThemeSettings.isDark(isSystemInDarkTheme()) -> light
        ThemeSettings.mode == ThemeMode.AMOLED -> black
        else -> dark
    }
    MaterialTheme(scheme, content = content)
}

/** The colours behind the white symbols, and of the lines beside the branches of a step. */
object Tint {
    val Teal = Color(0xFF0D9488)
    val Orange = Color(0xFFEA580C)
    val Indigo = Color(0xFF4F46E5)
    val Cyan = Color(0xFF0891B2)
    val Violet = Color(0xFF7C3AED)
    val Emerald = Color(0xFF059669)
    val Slate = Color(0xFF475569)
    val Amber = Color(0xFFD97706)
    val Pink = Color(0xFFDB2777)
    val Green = Color(0xFF16A34A)
    val Red = Color(0xFFDC2626)
}
