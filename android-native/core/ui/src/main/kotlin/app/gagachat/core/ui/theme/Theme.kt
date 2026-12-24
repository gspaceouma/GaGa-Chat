package app.gagachat.core.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import app.gagachat.core.ui.i18n.GagaLanguages
import app.gagachat.core.ui.i18n.LocalGagaStrings
import app.gagachat.core.ui.i18n.gagaStringsFor

/**
 * The app's supporting accent ramp. Ten semantic hues, resolved per theme and
 * per [GagaPalette].
 *
 * Screens must read these through [GagaTheme.accents] instead of hard-coding a
 * hex value, so a single edit re-tints every surface that shares the job
 * ("everything that means *calls* is ocean blue").
 */
data class GagaAccents(
    val brand: Color,
    val ocean: Color,
    val sky: Color,
    val violet: Color,
    val plum: Color,
    val amber: Color,
    val tangerine: Color,
    val rose: Color,
    val slate: Color,
    val gold: Color,
)

internal val LightAccents = GagaAccents(
    brand = AccentBrandLight,
    ocean = AccentOceanLight,
    sky = AccentSkyLight,
    violet = AccentVioletLight,
    plum = AccentPlumLight,
    amber = AccentAmberLight,
    tangerine = AccentTangerineLight,
    rose = AccentRoseLight,
    slate = AccentSlateLight,
    gold = AccentGoldLight,
)

internal val DarkAccents = GagaAccents(
    brand = AccentBrandDark,
    ocean = AccentOceanDark,
    sky = AccentSkyDark,
    violet = AccentVioletDark,
    plum = AccentPlumDark,
    amber = AccentAmberDark,
    tangerine = AccentTangerineDark,
    rose = AccentRoseDark,
    slate = AccentSlateDark,
    gold = AccentGoldDark,
)

/**
 * Extra semantic colors that Material 3 does not model directly (chat bubbles,
 * presence dots, the accent ramp, the brand gradients). Exposed through a
 * CompositionLocal so components can read them without hard-coding
 * light/dark branches.
 */
data class GagaExtraColors(
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val onOutgoingBubble: Color,
    val onIncomingBubble: Color,
    val statusOnline: Color,
    val statusAway: Color,
    val statusBusy: Color,
    val statusOffline: Color,
    val success: Color,
    val warning: Color,
    val accents: GagaAccents,
    /** Diagonal GaGa logo-green ramp for primary actions and the selected nav pill. */
    val brandGradientStart: Color,
    val brandGradientEnd: Color,
    /** Three-stop signature ramp, reserved for hero surfaces. */
    val auroraGradient: List<Color>,
)

/** GaGa Logo Green is the shipped baseline; the legacy EMERALD preference ID remains for compatibility. */
internal val LightColors = colorSchemeFor(GagaPalette.EMERALD, dark = false)
internal val DarkColors = colorSchemeFor(GagaPalette.EMERALD, dark = true)
internal val LightExtraColors = extraColorsFor(GagaPalette.EMERALD, dark = false)
internal val DarkExtraColors = extraColorsFor(GagaPalette.EMERALD, dark = true)

val LocalGagaExtraColors = staticCompositionLocalOf { LightExtraColors }

object GagaTheme {
    val extraColors: GagaExtraColors
        @Composable get() = LocalGagaExtraColors.current

    /** The ten-hue supporting accent ramp for the current theme. */
    val accents: GagaAccents
        @Composable get() = LocalGagaExtraColors.current.accents

    /** GaGa logo-green gradient used by primary buttons and the selected navigation pill. */
    val brandGradient: Brush
        @Composable get() = Brush.linearGradient(
            listOf(
                LocalGagaExtraColors.current.brandGradientStart,
                LocalGagaExtraColors.current.brandGradientEnd,
            ),
        )

    /** Three-stop aurora gradient reserved for hero surfaces. */
    val auroraGradient: Brush
        @Composable get() = Brush.linearGradient(LocalGagaExtraColors.current.auroraGradient)
}

val LocalGagaLayoutSize = androidx.compose.runtime.staticCompositionLocalOf { app.gagachat.core.model.LayoutSize.COMPACT }

@Composable
fun GagaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    textScale: Float = 1f,
    languageCode: String = GagaLanguages.ENGLISH,
    layoutSize: app.gagachat.core.model.LayoutSize = app.gagachat.core.model.LayoutSize.COMPACT,
    palette: GagaPalette = GagaPalette.EMERALD,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> colorSchemeFor(palette, darkTheme)
    }
    val extraColors = extraColorsFor(palette, darkTheme)
    // Resolved from the persisted language so switching it re-renders every
    // surface that reads LocalGagaStrings without a resource re-resolve.
    val strings = gagaStringsFor(languageCode)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalGagaLayoutSize provides layoutSize,
        LocalGagaExtraColors provides extraColors,
        LocalGagaStrings provides strings,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = scaledTypography(textScale),
            shapes = GagaShapes,
            content = content,
        )
    }
}

/** Dark control colors for a black media canvas, without changing system-bar state. */
@Composable
fun GagaMediaTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGagaExtraColors provides DarkExtraColors) {
        MaterialTheme(
            colorScheme = DarkColors,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = content,
        )
    }
}
