package dev.ygkali.vocalchat.studio

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import android.app.Activity
import dev.ygkali.vocalchat.AppSettingsRepository.ThemeMode
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// Iris and twilight: one violet identity, tempered for evening use.
internal fun oklch(lightness: Double, chroma: Double, hue: Double): Color {
    val a = chroma * cos(Math.toRadians(hue))
    val b = chroma * sin(Math.toRadians(hue))
    val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val s = (lightness - 0.0894841775 * a - 1.2914855480 * b).pow(3)
    fun channel(value: Double): Float = (if (value <= 0.0031308) 12.92 * value
        else 1.055 * value.pow(1.0 / 2.4) - 0.055).coerceIn(0.0, 1.0).toFloat()
    return Color(channel(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
        channel(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
        channel(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s))
}

private val Light = lightColorScheme(
    primary = oklch(.52, .18, 290.0), onPrimary = oklch(.99, .004, 290.0),
    primaryContainer = oklch(.94, .05, 286.0), onPrimaryContainer = oklch(.34, .12, 290.0),
    secondary = oklch(.48, .04, 294.0), onSecondary = oklch(.99, .004, 290.0),
    secondaryContainer = oklch(.93, .03, 290.0), onSecondaryContainer = oklch(.30, .05, 290.0),
    tertiary = oklch(.50, .15, 250.0), tertiaryContainer = oklch(.86, .12, 91.0),
    background = oklch(.98, .005, 290.0), onBackground = oklch(.24, .015, 290.0),
    surface = oklch(.98, .005, 290.0), onSurface = oklch(.24, .015, 290.0),
    surfaceVariant = oklch(.94, .008, 290.0), onSurfaceVariant = oklch(.45, .018, 290.0),
    surfaceContainer = oklch(.96, .006, 290.0), surfaceContainerLow = oklch(.99, .003, 290.0),
    surfaceContainerHigh = oklch(.93, .008, 290.0),
    outline = oklch(.58, .015, 290.0), outlineVariant = oklch(.87, .012, 290.0),
    error = oklch(.48, .18, 25.0), errorContainer = oklch(.95, .025, 25.0),
    onErrorContainer = oklch(.38, .12, 25.0),
)
private val Dark = darkColorScheme(
    primary = oklch(.80, .12, 290.0), onPrimary = oklch(.22, .06, 290.0),
    primaryContainer = oklch(.34, .08, 290.0), onPrimaryContainer = oklch(.92, .05, 290.0),
    secondary = oklch(.78, .04, 292.0), onSecondary = oklch(.24, .02, 290.0),
    secondaryContainer = oklch(.30, .03, 290.0), onSecondaryContainer = oklch(.91, .02, 290.0),
    tertiary = oklch(.82, .12, 245.0), tertiaryContainer = oklch(.44, .08, 85.0),
    background = oklch(.18, .008, 290.0), onBackground = oklch(.92, .008, 290.0),
    surface = oklch(.18, .008, 290.0), onSurface = oklch(.92, .008, 290.0),
    surfaceVariant = oklch(.28, .009, 290.0), onSurfaceVariant = oklch(.76, .012, 290.0),
    surfaceContainer = oklch(.23, .008, 290.0), surfaceContainerLow = oklch(.21, .008, 290.0),
    surfaceContainerHigh = oklch(.29, .009, 290.0),
    outline = oklch(.62, .01, 290.0), outlineVariant = oklch(.36, .01, 290.0),
    error = oklch(.80, .10, 25.0), errorContainer = oklch(.30, .07, 25.0),
    onErrorContainer = oklch(.90, .05, 25.0),
)
private val Type = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 27.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
)

@Composable
fun StudioTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}
