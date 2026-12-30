package com.tuvin.pixelautomations.ui

import android.app.UiModeManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuvin.pixelautomations.R

/**
 * The one accent: everything that can be tapped, and the values in an automation's sentences. [soft] is the fill
 * behind such a value. The page around it is neutral grey and white, so colour always means something.
 */
@Immutable
private data class Accent(val main: Color, val onMain: Color, val soft: Color, val onSoft: Color)

private val accentLight = Accent(Color(0xFF0068E0), Color.White, Color(0xFFEAF4FF), Color(0xFF0068E0))
private val accentDark = Accent(Color(0xFF4AA3FF), Color(0xFF002A57), Color(0xFF1A2839), Color(0xFF4AA3FF))

/**
 * Every Material role, from the few colours the app really uses, so no screen falls back to Material's purple greys. [over]
 * is for what opens on top of a page: a menu, a question.
 */
private fun scheme(
    accent: Accent, page: Color, card: Color, over: Color, field: Color, line: Color, edge: Color, text: Color, quiet: Color,
    red: Color, onRed: Color, redSoft: Color, onRedSoft: Color,
    orange: Color, onOrange: Color, orangeSoft: Color, onOrangeSoft: Color,
    bar: Color, onBar: Color, barAccent: Color,
) = ColorScheme(
    primary = accent.main, onPrimary = accent.onMain, primaryContainer = accent.soft, onPrimaryContainer = accent.onSoft,
    inversePrimary = barAccent,
    secondary = accent.main, onSecondary = accent.onMain, secondaryContainer = accent.soft, onSecondaryContainer = accent.onSoft,
    tertiary = orange, onTertiary = onOrange, tertiaryContainer = orangeSoft, onTertiaryContainer = onOrangeSoft,
    background = page, onBackground = text, surface = page, onSurface = text, surfaceVariant = field, onSurfaceVariant = quiet,
    surfaceTint = accent.main, inverseSurface = bar, inverseOnSurface = onBar,
    error = red, onError = onRed, errorContainer = redSoft, onErrorContainer = onRedSoft,
    outline = edge, outlineVariant = line, scrim = Color.Black,
    surfaceBright = card, surfaceDim = page,
    surfaceContainerLowest = card, surfaceContainerLow = page, surfaceContainer = card,
    surfaceContainerHigh = over, surfaceContainerHighest = field,
)

/** The app's own colours, not the wallpaper's: white cards on light grey, and dark grey cards on black. */
object Brand {
    val Light: ColorScheme = scheme(
        accentLight,
        page = Color(0xFFF2F2F7), card = Color.White, over = Color.White, field = Color(0xFFE9E9EB), line = Color(0xFFD3D3D7),
        edge = Color(0xFF85858B), text = Color.Black, quiet = Color(0xFF66666C),
        red = Color(0xFFC9001A), onRed = Color.White, redSoft = Color(0xFFFFE4E4), onRedSoft = Color(0xFF7A0010),
        orange = Color(0xFF9A5200), onOrange = Color.White, orangeSoft = Color(0xFFFFEFD9), onOrangeSoft = Color(0xFF4A2A00),
        bar = Color(0xFF2C2C2E), onBar = Color.White, barAccent = Color(0xFF7ABBFF),
    )

    val Dark: ColorScheme = scheme(
        accentDark,
        page = Color.Black, card = Color(0xFF1C1C1E), over = Color(0xFF2C2C2E), field = Color(0xFF2C2C2E), line = Color(0xFF38383B),
        edge = Color(0xFF85858B), text = Color.White, quiet = Color(0xFFAEAEB2),
        red = Color(0xFFFF7A73), onRed = Color(0xFF4A0005), redSoft = Color(0xFF451315), onRedSoft = Color(0xFFFFDAD8),
        orange = Color(0xFFFFB454), onOrange = Color(0xFF402500), orangeSoft = Color(0xFF38270F), onOrangeSoft = Color(0xFFFFE2BC),
        bar = Color(0xFF3A3A3D), onBar = Color.White, barAccent = Color(0xFF7ABBFF),
    )

    /** For OLED screens: the cards are nearly black too, told apart by a thin edge ([Signals.rim]). */
    val Amoled: ColorScheme = Dark.copy(
        surfaceVariant = Color(0xFF1C1C1E),
        outlineVariant = Color(0xFF2C2C2F),
        surfaceBright = Color(0xFF0B0B0D),
        surfaceContainerLowest = Color(0xFF0B0B0D),
        surfaceContainer = Color(0xFF0B0B0D),
        surfaceContainerHigh = Color(0xFF1C1C1E),
        surfaceContainerHighest = Color(0xFF1C1C1E),
    )

    private val raisedDark = Dark.raised(page = 0xFF1C1C1E, card = 0xFF2C2C2E, over = 0xFF363638, field = 0xFF3A3A3C, line = 0xFF464649)
    private val raisedAmoled = Amoled.raised(page = 0xFF0B0B0D, card = 0xFF1C1C1E, over = 0xFF2C2C2E, field = 0xFF2C2C2E, line = 0xFF38383B)

    /** In the dark, a sheet and the cards on it are one step lighter than the [page] they lie on. */
    fun raised(page: ColorScheme): ColorScheme = when (page) {
        Dark -> raisedDark
        Amoled -> raisedAmoled
        else -> page
    }
}

private fun ColorScheme.raised(page: Long, card: Long, over: Long, field: Long, line: Long) = copy(
    background = Color(page), surface = Color(page), surfaceContainerLow = Color(page),
    surfaceContainer = Color(card), surfaceContainerLowest = Color(card), surfaceBright = Color(card),
    surfaceVariant = Color(field), surfaceContainerHigh = Color(over), surfaceContainerHighest = Color(field), outlineVariant = Color(line),
)

/**
 * The colours that Material has no role for. [on], [off] and [good] say how something is: a switch, a run that worked.
 * [fill] is the accent for symbols and round buttons; text needs the deeper `primary`. [faint] is for symbols next to a
 * chosen one, [pale] for arrows, handles and what can't be used right now. [blank]: a value in a sentence that isn't chosen yet.
 *
 * [paper] is the page behind the coloured cards and [field] the search field on it, [bar] the strips above and below a page,
 * [panel] and [panelField] the same at the bottom of the editor. [wire] is the line from one step to the next, [split] the
 * thick line in a step that is unfolded, [knob] and [cross] the small round x. [rim]: the edge of a card, if it needs one.
 *
 * [strong]: the phone is set to more contrast.
 */
@Immutable
data class Signals(
    val on: Color, val off: Color, val good: Color, val fill: Color, val faint: Color, val pale: Color, val blank: Color,
    val paper: Color, val field: Color, val bar: Color, val panel: Color, val panelField: Color,
    val wire: Color, val split: Color, val knob: Color, val cross: Color, val rim: Color? = null, val strong: Boolean = false,
) {
    companion object {
        val Light = Signals(
            on = Color(0xFF34C759), off = Color(0xFFE3E3E6), good = Color(0xFF1E8E3E), fill = Color(0xFF007AFF),
            faint = Color(0xFF8A8A8E), pale = Color(0xFFC4C4C8), blank = Color(0xFF3D8FE8),
            paper = Color.White, field = Color(0xFFEEEEF0), bar = Color(0xFFF9F9F9), panel = Color(0xFFF9F9F9), panelField = Color(0xFFE9E9EB),
            wire = Color(0xFFA0A0A5), split = Color(0xFFEFEFF1), knob = Color(0xFFE3E3E6), cross = Color(0xFF6C6C72),
        )
        val Dark = Signals(
            on = Color(0xFF30D158), off = Color(0xFF39393D), good = Color(0xFF35B15B), fill = Color(0xFF0A84FF),
            faint = Color(0xFF8E8E93), pale = Color(0xFF5A5A5E), blank = Color(0xFF3F86CC),
            paper = Color.Black, field = Color(0xFF1C1C1E), bar = Color(0xFF161618), panel = Color(0xFF2C2C2E), panelField = Color(0xFF3E3E41),
            wire = Color(0xFF747578), split = Color(0xFF313136), knob = Color(0xFF3D3D40), cross = Color(0xFFD5D5DA),
        )
        val Amoled = Dark.copy(bar = Color.Black, panel = Color(0xFF1C1C1E), panelField = Color(0xFF2C2C2E), rim = Color(0xFF2C2C2F))
    }
}

private val LocalSignals = staticCompositionLocalOf { Signals.Light }

/** The app's [Signals], next to Material's own `colorScheme`. */
val MaterialTheme.signals: Signals
    @Composable get() = LocalSignals.current

/** The size of every text in one table, in the phone's own font. Only the tabs and the cards have anything below 14. */
private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)

private val type = Typography(
    displayLarge = style(52, 60), // the clock's hour and minute
    displayMedium = style(40, 48),
    displaySmall = style(34, 41, FontWeight.Bold), // a page's title
    headlineLarge = style(34, 41, FontWeight.Bold),
    headlineMedium = style(28, 34, FontWeight.Bold),
    headlineSmall = style(22, 28, FontWeight.Bold), // the name of an automation in the editor
    titleLarge = style(20, 26, FontWeight.Medium), // a sentence with its values
    titleMedium = style(17, 22, FontWeight.SemiBold),
    titleSmall = style(16, 21, FontWeight.SemiBold), // a group's header
    bodyLarge = style(17, 22),
    bodyMedium = style(15, 20),
    bodySmall = style(14, 19), // explanations
    labelLarge = style(17, 22, FontWeight.Medium), // buttons
    labelMedium = style(14, 18, FontWeight.Medium),
    labelSmall = style(12, 15, FontWeight.Medium), // the names of the tabs
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(14.dp),
)

/** Colours, text sizes and corners for the whole app, in the theme picked in Settings. */
@Composable
fun CueletTheme(content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val colors = when {
        !ThemeSettings.isDark(systemDark) -> Signals.Light
        ThemeSettings.mode == ThemeMode.AMOLED -> Signals.Amoled
        else -> Signals.Dark
    }
    val strong = strongContrast()
    val scheme = ThemeSettings.scheme(systemDark)
    val signals = remember(colors, strong) {
        if (strong) colors.copy(strong = true, faint = scheme.onSurfaceVariant, pale = scheme.outline, blank = scheme.primary) else colors
    }
    CompositionLocalProvider(LocalSignals provides signals) { Themed(scheme, content) }
}

/** The same for a sheet, which lies on top of a page. */
@Composable
fun RaisedTheme(content: @Composable () -> Unit) = Themed(Brand.raised(MaterialTheme.colorScheme), content)

/** The page goes on below Android's own bars, and the symbols in them go with the app's theme, not with the phone's. */
@Composable
fun ComponentActivity.BarsInTheme() {
    val dark = ThemeSettings.isDark(isSystemInDarkTheme())
    DisposableEffect(dark) {
        val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
        enableEdgeToEdge(bars, bars)
        window.isNavigationBarContrastEnforced = false
        onDispose {}
    }
}

@Composable
private fun Themed(scheme: ColorScheme, content: @Composable () -> Unit) = MaterialTheme(scheme, shapes, type) {
    CompositionLocalProvider(LocalIndication provides Highlight(scheme.onSurface), LocalContentColor provides scheme.onBackground, content = content)
}

/** Whether the phone is set to stronger colours, in Settings › Accessibility. */
@Composable
private fun strongContrast(): Boolean {
    val ctx = LocalContext.current
    val modes = remember(ctx) { ctx.getSystemService(UiModeManager::class.java) }
    var strong by remember(modes) { mutableStateOf(modes.contrast >= 0.5f) }
    DisposableEffect(modes) {
        val watch = UiModeManager.ContrastChangeListener { strong = it >= 0.5f }
        modes.addContrastChangeListener(ctx.mainExecutor, watch)
        onDispose { modes.removeContrastChangeListener(watch) }
    }
    return strong
}

/** The theme mode the user picked. SYSTEM follows the phone's light/dark setting. */
enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

/** The theme choice, saved on the phone. Snapshot state so the app recolours the moment it changes. */
object ThemeSettings {
    private const val PREFS = "settings"
    private const val KEY = "theme_mode"
    private const val CLASSIC = "classic"

    var mode by mutableStateOf(ThemeMode.SYSTEM)
        private set

    /** Whether the app shows its pages in the classic design: those in the package `classic`. */
    var classic by mutableStateOf(false)
        private set

    fun load(ctx: Context) {
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        mode = saved?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM
        classic = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(CLASSIC, false)
    }

    fun set(ctx: Context, value: ThemeMode) {
        mode = value
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value.name).apply()
    }

    fun setClassic(ctx: Context, on: Boolean) {
        classic = on
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(CLASSIC, on).apply()
    }

    /**
     * For what Android itself draws: the start screen, and the menu over marked text. Telling it with setApplicationNightMode
     * would also change what the app is told about the phone, and an If that asks for dark mode would get Cuelet's own.
     */
    val style: Int get() = when (mode) {
        ThemeMode.SYSTEM -> R.style.Cuelet
        ThemeMode.LIGHT -> R.style.CueletLight
        ThemeMode.DARK, ThemeMode.AMOLED -> R.style.CueletDark
    }

    /** The scheme to apply now. [systemDark] is the phone's dark-mode setting (used only for SYSTEM). */
    fun scheme(systemDark: Boolean): ColorScheme = when (mode) {
        ThemeMode.SYSTEM -> if (systemDark) Brand.Dark else Brand.Light
        ThemeMode.LIGHT -> Brand.Light
        ThemeMode.DARK -> Brand.Dark
        ThemeMode.AMOLED -> Brand.Amoled
    }

    /** Whether the current theme is a dark one (for status-bar icon colour, etc.). */
    fun isDark(systemDark: Boolean): Boolean = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        else -> true
    }
}
