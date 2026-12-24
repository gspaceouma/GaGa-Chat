package app.gagachat.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * User-selectable colour identities (design system v4).
 *
 * The palette only changes colour — never layout, spacing or component
 * structure — so every screen keeps its existing composition while the whole
 * app re-tints. [EMERALD] is the default and the identity the app ships with.
 */
enum class GagaPalette(
    val id: String,
    val label: String,
    val description: String,
) {
    AURORA(
        id = "aurora",
        label = "Aurora",
        description = "Iris violet with aurora teal — the GaGa signature",
    ),
    EMERALD(
        id = "emerald",
        label = "GaGa Logo Green",
        description = "Exact GaGa logo green with neutral charcoal contrast",
    ),
    MIDNIGHT(
        id = "midnight",
        label = "Midnight",
        description = "Deep ocean blue with electric cyan",
    ),
    SUNSET(
        id = "sunset",
        label = "Sunset",
        description = "Terracotta and rose — warm and expressive",
    ),
    ;

    companion object {
        fun fromId(id: String?): GagaPalette =
            entries.firstOrNull { it.id == id } ?: EMERALD
    }
}

/** The three colours shown in the Appearance picker swatch. */
val GagaPalette.previewSwatches: List<Color>
    get() = when (this) {
        GagaPalette.AURORA -> listOf(Color(0xFF5B4BE8), Color(0xFF0B6E67), Color(0xFFB23A48))
        GagaPalette.EMERALD -> listOf(Color(0xFF00C300), Color(0xFF8A5A00), Color(0xFF1B5FA8))
        GagaPalette.MIDNIGHT -> listOf(Color(0xFF1D4ED8), Color(0xFF00696E), Color(0xFF7A3FA8))
        GagaPalette.SUNSET -> listOf(Color(0xFFB23A0F), Color(0xFF8A5A00), Color(0xFF7A3F8F))
    }

/**
 * A complete, contrast-verified palette for one theme. Kept internal: callers
 * consume a Material [ColorScheme] plus [GagaExtraColors].
 */
internal data class PaletteSpec(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val inverseSurface: Color,
    val inverseOnSurface: Color,
    val inversePrimary: Color,
    val outgoingBubble: Color,
    val onOutgoingBubble: Color,
    val incomingBubble: Color,
    val onIncomingBubble: Color,
    val statusOnline: Color,
    val statusAway: Color,
    val statusBusy: Color,
    val statusOffline: Color,
    val success: Color,
    val warning: Color,
    val accents: GagaAccents,
    val brandGradientStart: Color,
    val brandGradientEnd: Color,
    val auroraGradient: List<Color>,
)

private fun hex(value: Long) = Color(value)

private val AuroraLightSpec = PaletteSpec(
    primary = hex(0xFF5B4BE8), onPrimary = hex(0xFFFFFFFF),
    primaryContainer = hex(0xFFE7E3FF), onPrimaryContainer = hex(0xFF1A1259),
    secondary = hex(0xFF0B6E67), onSecondary = hex(0xFFFFFFFF),
    secondaryContainer = hex(0xFFD3F3EE), onSecondaryContainer = hex(0xFF04332F),
    tertiary = hex(0xFFB23A48), onTertiary = hex(0xFFFFFFFF),
    tertiaryContainer = hex(0xFFFFDDE1), onTertiaryContainer = hex(0xFF3F0010),
    background = hex(0xFFFBFAFF), onBackground = hex(0xFF15131F),
    surface = hex(0xFFFFFFFF), onSurface = hex(0xFF15131F),
    surfaceVariant = hex(0xFFF0EDF9), onSurfaceVariant = hex(0xFF474257),
    outline = hex(0xFF6F6885), outlineVariant = hex(0xFFD8D3E8),
    surfaceContainerLowest = hex(0xFFFFFFFF), surfaceContainerLow = hex(0xFFF8F6FE),
    surfaceContainer = hex(0xFFF4F1FC), surfaceContainerHigh = hex(0xFFF0EDF9),
    surfaceContainerHighest = hex(0xFFEBE7F5),
    error = hex(0xFFB3261E), onError = hex(0xFFFFFFFF),
    errorContainer = hex(0xFFF9DEDC), onErrorContainer = hex(0xFF410E0B),
    inverseSurface = hex(0xFF232030), inverseOnSurface = hex(0xFFF3F0FA),
    inversePrimary = hex(0xFFC3BCFF),
    outgoingBubble = hex(0xFFE4DFFF), onOutgoingBubble = hex(0xFF1B1440),
    incomingBubble = hex(0xFFFFFFFF), onIncomingBubble = hex(0xFF15131F),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFF8A5A00),
    statusBusy = hex(0xFFB3261E), statusOffline = hex(0xFF6B6580),
    success = hex(0xFF202820), warning = hex(0xFF8C5000),
    accents = LightAccents,
    brandGradientStart = BrandGradientStartLight, brandGradientEnd = BrandGradientEndLight,
    auroraGradient = listOf(AuroraGradientStartLight, AuroraGradientMidLight, AuroraGradientEndLight),
)

private val AuroraDarkSpec = PaletteSpec(
    primary = hex(0xFFC3BCFF), onPrimary = hex(0xFF2A1F7A),
    primaryContainer = hex(0xFF3A2FA0), onPrimaryContainer = hex(0xFFE7E3FF),
    secondary = hex(0xFF6FE3D2), onSecondary = hex(0xFF003731),
    secondaryContainer = hex(0xFF0B4F49), onSecondaryContainer = hex(0xFFB8F5EC),
    tertiary = hex(0xFFFFB3BC), onTertiary = hex(0xFF5F1120),
    tertiaryContainer = hex(0xFF7E2433), onTertiaryContainer = hex(0xFFFFDDE1),
    background = hex(0xFF0C0A14), onBackground = hex(0xFFE7E3F0),
    surface = hex(0xFF110E1B), onSurface = hex(0xFFE7E3F0),
    surfaceVariant = hex(0xFF262233), onSurfaceVariant = hex(0xFFC9C3DA),
    outline = hex(0xFF928CA6), outlineVariant = hex(0xFF3A3448),
    surfaceContainerLowest = hex(0xFF08060F), surfaceContainerLow = hex(0xFF15111F),
    surfaceContainer = hex(0xFF1B1627), surfaceContainerHigh = hex(0xFF221C30),
    surfaceContainerHighest = hex(0xFF2A2339),
    error = hex(0xFFFFB4AB), onError = hex(0xFF690005),
    errorContainer = hex(0xFF93000A), onErrorContainer = hex(0xFFFFDAD6),
    inverseSurface = hex(0xFFE7E3F0), inverseOnSurface = hex(0xFF232030),
    inversePrimary = hex(0xFF5B4BE8),
    outgoingBubble = hex(0xFF3A2F7A), onOutgoingBubble = hex(0xFFE7E3F0),
    incomingBubble = hex(0xFF1E1A29), onIncomingBubble = hex(0xFFE7E3F0),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFFFFCE84),
    statusBusy = hex(0xFFFFB4AB), statusOffline = hex(0xFFC9C3DA),
    success = hex(0xFF00C300), warning = hex(0xFFFFCE84),
    accents = DarkAccents,
    brandGradientStart = BrandGradientStartDark, brandGradientEnd = BrandGradientEndDark,
    auroraGradient = listOf(AuroraGradientStartDark, AuroraGradientMidDark, AuroraGradientEndDark),
)

private val EmeraldDarkSpec = PaletteSpec(
    primary = hex(0xFF00C300), onPrimary = hex(0xFF001500),
    primaryContainer = hex(0xFF202820), onPrimaryContainer = hex(0xFFE0FFE0),
    secondary = hex(0xFFF0C24E), onSecondary = hex(0xFF3F2E00),
    secondaryContainer = hex(0xFF5A4400), onSecondaryContainer = hex(0xFFFFE08A),
    tertiary = hex(0xFF9CCBFF), onTertiary = hex(0xFF003258),
    tertiaryContainer = hex(0xFF1B4A7A), onTertiaryContainer = hex(0xFFD6E7FF),
    background = hex(0xFF111111), onBackground = hex(0xFFE8E8E8),
    surface = hex(0xFF171717), onSurface = hex(0xFFE8E8E8),
    surfaceVariant = hex(0xFF2A2A2A), onSurfaceVariant = hex(0xFFC4C4C4),
    outline = hex(0xFFB0B0B0), outlineVariant = hex(0xFF444444),
    surfaceContainerLowest = hex(0xFF0B0B0B), surfaceContainerLow = hex(0xFF1D1D1D),
    surfaceContainer = hex(0xFF242424), surfaceContainerHigh = hex(0xFF2D2D2D),
    surfaceContainerHighest = hex(0xFF363636),
    error = hex(0xFFFFB4AB), onError = hex(0xFF690005),
    errorContainer = hex(0xFF93000A), onErrorContainer = hex(0xFFFFDAD6),
    inverseSurface = hex(0xFFE8E8E8), inverseOnSurface = hex(0xFF171717),
    inversePrimary = hex(0xFF00C300),
    outgoingBubble = hex(0xFF292929), onOutgoingBubble = hex(0xFFE8E8E8),
    incomingBubble = hex(0xFF252525), onIncomingBubble = hex(0xFFE8E8E8),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFFFFCE84),
    statusBusy = hex(0xFFFFB4AB), statusOffline = hex(0xFFC4C4C4),
    success = hex(0xFF00C300), warning = hex(0xFFFFCE84),
    accents = GagaAccents(
        brand = hex(0xFF00C300), ocean = hex(0xFF9CCBFF), sky = hex(0xFF7FD8E6),
        violet = hex(0xFFC9B6FF), plum = hex(0xFFF2A6D8), amber = hex(0xFFFFCE84),
        tangerine = hex(0xFFFFB27A), rose = hex(0xFFFFB4AB), slate = hex(0xFFA9C3D2),
        gold = hex(0xFFF5D27A),
    ),
    brandGradientStart = hex(0xFF00C300), brandGradientEnd = hex(0xFF00C300),
    auroraGradient = listOf(hex(0xFF00C300), hex(0xFF4FD6C6), hex(0xFFF0C24E)),
)

private val EmeraldLightSpec = PaletteSpec(
    // The exact logo green is the brand accent; neutral charcoal is used for
    // readable text and icon foregrounds on bright or pale surfaces.
    primary = hex(0xFF202820), onPrimary = hex(0xFFFFFFFF),
    primaryContainer = hex(0xFFE0FFE0), onPrimaryContainer = hex(0xFF171717),
    secondary = hex(0xFF8A5A00), onSecondary = hex(0xFFFFFFFF),
    secondaryContainer = hex(0xFFFFEBC2), onSecondaryContainer = hex(0xFF2C1A00),
    tertiary = hex(0xFF1B5FA8), onTertiary = hex(0xFFFFFFFF),
    tertiaryContainer = hex(0xFFD6E7FF), onTertiaryContainer = hex(0xFF001B3A),
    background = hex(0xFFF7F8F7), onBackground = hex(0xFF171717),
    surface = hex(0xFFFFFFFF), onSurface = hex(0xFF171717),
    surfaceVariant = hex(0xFFF0F2F0), onSurfaceVariant = hex(0xFF454A45),
    outline = hex(0xFF626962), outlineVariant = hex(0xFFD7DCD7),
    surfaceContainerLowest = hex(0xFFFFFFFF), surfaceContainerLow = hex(0xFFFAFBFA),
    surfaceContainer = hex(0xFFF2F4F2), surfaceContainerHigh = hex(0xFFECEFEC),
    surfaceContainerHighest = hex(0xFFE6E9E6),
    error = hex(0xFFB3261E), onError = hex(0xFFFFFFFF),
    errorContainer = hex(0xFFF9DEDC), onErrorContainer = hex(0xFF410E0B),
    inverseSurface = hex(0xFF242424), inverseOnSurface = hex(0xFFE8E8E8),
    inversePrimary = hex(0xFF00C300),
    outgoingBubble = hex(0xFFDFF5DF), onOutgoingBubble = hex(0xFF171717),
    incomingBubble = hex(0xFFFFFFFF), onIncomingBubble = hex(0xFF171717),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFF8A5A00),
    statusBusy = hex(0xFFB3261E), statusOffline = hex(0xFF626962),
    success = hex(0xFF202820), warning = hex(0xFF8C5000),
    accents = GagaAccents(
        brand = hex(0xFF00C300), ocean = hex(0xFF1B5FA8), sky = hex(0xFF0E7C8C),
        violet = hex(0xFF6B3FD4), plum = hex(0xFFA63A87), amber = hex(0xFF8A6200),
        tangerine = hex(0xFFB45309), rose = hex(0xFFB3261E), slate = hex(0xFF3E5A6B),
        gold = hex(0xFF8A6A00),
    ),
    brandGradientStart = hex(0xFF00C300), brandGradientEnd = hex(0xFF00C300),
    auroraGradient = listOf(hex(0xFF00C300), hex(0xFF0E7C8C), hex(0xFF8A5A00)),
)

private val MidnightLightSpec = PaletteSpec(
    primary = hex(0xFF1D4ED8), onPrimary = hex(0xFFFFFFFF),
    primaryContainer = hex(0xFFDCE4FF), onPrimaryContainer = hex(0xFF00164E),
    secondary = hex(0xFF00696E), onSecondary = hex(0xFFFFFFFF),
    secondaryContainer = hex(0xFFCDEDEF), onSecondaryContainer = hex(0xFF002022),
    tertiary = hex(0xFF7A3FA8), onTertiary = hex(0xFFFFFFFF),
    tertiaryContainer = hex(0xFFF0DBFF), onTertiaryContainer = hex(0xFF2B0A45),
    background = hex(0xFFF8FAFF), onBackground = hex(0xFF10131C),
    surface = hex(0xFFFFFFFF), onSurface = hex(0xFF10131C),
    surfaceVariant = hex(0xFFEDF1FA), onSurfaceVariant = hex(0xFF414A5C),
    outline = hex(0xFF5F6B80), outlineVariant = hex(0xFFD5DDEB),
    surfaceContainerLowest = hex(0xFFFFFFFF), surfaceContainerLow = hex(0xFFF6F9FF),
    surfaceContainer = hex(0xFFF2F6FE), surfaceContainerHigh = hex(0xFFEDF2FB),
    surfaceContainerHighest = hex(0xFFE8EDF8),
    error = hex(0xFFB3261E), onError = hex(0xFFFFFFFF),
    errorContainer = hex(0xFFF9DEDC), onErrorContainer = hex(0xFF410E0B),
    inverseSurface = hex(0xFF1B2233), inverseOnSurface = hex(0xFFEDF2FB),
    inversePrimary = hex(0xFFA9C4FF),
    outgoingBubble = hex(0xFFDDE6FF), onOutgoingBubble = hex(0xFF0A1B45),
    incomingBubble = hex(0xFFFFFFFF), onIncomingBubble = hex(0xFF10131C),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFF8A5A00),
    statusBusy = hex(0xFFB3261E), statusOffline = hex(0xFF5F6B80),
    success = hex(0xFF202820), warning = hex(0xFF8C5000),
    accents = GagaAccents(
        brand = hex(0xFF1D4ED8), ocean = hex(0xFF0B5FA8), sky = hex(0xFF0E7C8C),
        violet = hex(0xFF7A3FA8), plum = hex(0xFFA63A87), amber = hex(0xFF8A6200),
        tangerine = hex(0xFFB45309), rose = hex(0xFFB3261E), slate = hex(0xFF3E5A6B),
        gold = hex(0xFF8A6A00),
    ),
    brandGradientStart = hex(0xFF2F6BF0), brandGradientEnd = hex(0xFF1339A8),
    auroraGradient = listOf(hex(0xFF1D4ED8), hex(0xFF00696E), hex(0xFF7A3FA8)),
)

private val MidnightDarkSpec = PaletteSpec(
    primary = hex(0xFFA9C4FF), onPrimary = hex(0xFF002B75),
    primaryContainer = hex(0xFF163A9E), onPrimaryContainer = hex(0xFFDCE4FF),
    secondary = hex(0xFF6FD4D9), onSecondary = hex(0xFF00373A),
    secondaryContainer = hex(0xFF005055), onSecondaryContainer = hex(0xFFB8ECEF),
    tertiary = hex(0xFFD9B8FF), onTertiary = hex(0xFF431C63),
    tertiaryContainer = hex(0xFF5A2D7E), onTertiaryContainer = hex(0xFFF0DBFF),
    background = hex(0xFF070B14), onBackground = hex(0xFFDEE4F2),
    surface = hex(0xFF0C111C), onSurface = hex(0xFFDEE4F2),
    surfaceVariant = hex(0xFF1E2637), onSurfaceVariant = hex(0xFFBCC6DA),
    outline = hex(0xFF8792A8), outlineVariant = hex(0xFF2E394D),
    surfaceContainerLowest = hex(0xFF050810), surfaceContainerLow = hex(0xFF0F1521),
    surfaceContainer = hex(0xFF151C2B), surfaceContainerHigh = hex(0xFF1C2434),
    surfaceContainerHighest = hex(0xFF242D40),
    error = hex(0xFFFFB4AB), onError = hex(0xFF690005),
    errorContainer = hex(0xFF93000A), onErrorContainer = hex(0xFFFFDAD6),
    inverseSurface = hex(0xFFDEE4F2), inverseOnSurface = hex(0xFF1B2233),
    inversePrimary = hex(0xFF1D4ED8),
    outgoingBubble = hex(0xFF243A6E), onOutgoingBubble = hex(0xFFDEE4F2),
    incomingBubble = hex(0xFF19202E), onIncomingBubble = hex(0xFFDEE4F2),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFFFFCE84),
    statusBusy = hex(0xFFFFB4AB), statusOffline = hex(0xFFBCC6DA),
    success = hex(0xFF00C300), warning = hex(0xFFFFCE84),
    accents = GagaAccents(
        brand = hex(0xFFA9C4FF), ocean = hex(0xFF8CC4FF), sky = hex(0xFF7FD8E6),
        violet = hex(0xFFD9B8FF), plum = hex(0xFFF2A6D8), amber = hex(0xFFFFCE84),
        tangerine = hex(0xFFFFB27A), rose = hex(0xFFFFB4AB), slate = hex(0xFFA9C3D2),
        gold = hex(0xFFF5D27A),
    ),
    brandGradientStart = hex(0xFFC0D4FF), brandGradientEnd = hex(0xFF5B8AF0),
    auroraGradient = listOf(hex(0xFFA9C4FF), hex(0xFF6FD4D9), hex(0xFFD9B8FF)),
)

private val SunsetLightSpec = PaletteSpec(
    primary = hex(0xFFB23A0F), onPrimary = hex(0xFFFFFFFF),
    primaryContainer = hex(0xFFFFDBCC), onPrimaryContainer = hex(0xFF3A0C00),
    secondary = hex(0xFF8A5A00), onSecondary = hex(0xFFFFFFFF),
    secondaryContainer = hex(0xFFFFEBC2), onSecondaryContainer = hex(0xFF2C1A00),
    tertiary = hex(0xFF7A3F8F), onTertiary = hex(0xFFFFFFFF),
    tertiaryContainer = hex(0xFFF4DBFF), onTertiaryContainer = hex(0xFF2E0A3A),
    background = hex(0xFFFFFBF8), onBackground = hex(0xFF1F120D),
    surface = hex(0xFFFFFFFF), onSurface = hex(0xFF1F120D),
    surfaceVariant = hex(0xFFF7EEE9), onSurfaceVariant = hex(0xFF55433A),
    outline = hex(0xFF7A665B), outlineVariant = hex(0xFFE4D5CC),
    surfaceContainerLowest = hex(0xFFFFFFFF), surfaceContainerLow = hex(0xFFFDF7F3),
    surfaceContainer = hex(0xFFFAF3EE), surfaceContainerHigh = hex(0xFFF6EDE7),
    surfaceContainerHighest = hex(0xFFF2E8E2),
    error = hex(0xFFB3261E), onError = hex(0xFFFFFFFF),
    errorContainer = hex(0xFFF9DEDC), onErrorContainer = hex(0xFF410E0B),
    inverseSurface = hex(0xFF2E1D16), inverseOnSurface = hex(0xFFFBEFE9),
    inversePrimary = hex(0xFFFFB59B),
    outgoingBubble = hex(0xFFFFDFD2), onOutgoingBubble = hex(0xFF3D1405),
    incomingBubble = hex(0xFFFFFFFF), onIncomingBubble = hex(0xFF1F120D),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFF8A5A00),
    statusBusy = hex(0xFFB3261E), statusOffline = hex(0xFF7A665B),
    success = hex(0xFF202820), warning = hex(0xFF8C5000),
    accents = GagaAccents(
        brand = hex(0xFFB23A0F), ocean = hex(0xFF1B5FA8), sky = hex(0xFF0E7C8C),
        violet = hex(0xFF7A3F8F), plum = hex(0xFFA63A87), amber = hex(0xFF8A6200),
        tangerine = hex(0xFFB45309), rose = hex(0xFFB3261E), slate = hex(0xFF3E5A6B),
        gold = hex(0xFF8A6A00),
    ),
    brandGradientStart = hex(0xFFD4551F), brandGradientEnd = hex(0xFF8E2A08),
    auroraGradient = listOf(hex(0xFFB23A0F), hex(0xFF8A5A00), hex(0xFF7A3F8F)),
)

private val SunsetDarkSpec = PaletteSpec(
    primary = hex(0xFFFFB59B), onPrimary = hex(0xFF5A1A00),
    primaryContainer = hex(0xFF7E2B0A), onPrimaryContainer = hex(0xFFFFDBCC),
    secondary = hex(0xFFF0C24E), onSecondary = hex(0xFF3F2E00),
    secondaryContainer = hex(0xFF5A4400), onSecondaryContainer = hex(0xFFFFE08A),
    tertiary = hex(0xFFE3B8F5), onTertiary = hex(0xFF4A1C5E),
    tertiaryContainer = hex(0xFF63307A), onTertiaryContainer = hex(0xFFF4DBFF),
    background = hex(0xFF140B08), onBackground = hex(0xFFF0E2DB),
    surface = hex(0xFF1A100C), onSurface = hex(0xFFF0E2DB),
    surfaceVariant = hex(0xFF32231D), onSurfaceVariant = hex(0xFFD6C3B9),
    outline = hex(0xFFA08A7E), outlineVariant = hex(0xFF4A382F),
    surfaceContainerLowest = hex(0xFF100805), surfaceContainerLow = hex(0xFF1A100C),
    surfaceContainer = hex(0xFF21150F), surfaceContainerHigh = hex(0xFF2B1D16),
    surfaceContainerHighest = hex(0xFF3A2A22),
    error = hex(0xFFFFB4AB), onError = hex(0xFF690005),
    errorContainer = hex(0xFF93000A), onErrorContainer = hex(0xFFFFDAD6),
    inverseSurface = hex(0xFFF0E2DB), inverseOnSurface = hex(0xFF2E1D16),
    inversePrimary = hex(0xFFB23A0F),
    outgoingBubble = hex(0xFF5A2A18), onOutgoingBubble = hex(0xFFF0E2DB),
    incomingBubble = hex(0xFF2A1B15), onIncomingBubble = hex(0xFFF0E2DB),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFFFFCE84),
    statusBusy = hex(0xFFFFB4AB), statusOffline = hex(0xFFD6C3B9),
    success = hex(0xFF00C300), warning = hex(0xFFFFCE84),
    accents = GagaAccents(
        brand = hex(0xFFFFB59B), ocean = hex(0xFF9CCBFF), sky = hex(0xFF7FD8E6),
        violet = hex(0xFFE3B8F5), plum = hex(0xFFF2A6D8), amber = hex(0xFFFFCE84),
        tangerine = hex(0xFFFFB27A), rose = hex(0xFFFFB4AB), slate = hex(0xFFA9C3D2),
        gold = hex(0xFFF5D27A),
    ),
    brandGradientStart = hex(0xFFFFC7B3), brandGradientEnd = hex(0xFFD4682F),
    auroraGradient = listOf(hex(0xFFFFB59B), hex(0xFFF0C24E), hex(0xFFE3B8F5)),
)

internal fun specFor(palette: GagaPalette, dark: Boolean): PaletteSpec = when (palette) {
    GagaPalette.AURORA -> if (dark) AuroraDarkSpec else AuroraLightSpec
    GagaPalette.EMERALD -> if (dark) EmeraldDarkSpec else EmeraldLightSpec
    GagaPalette.MIDNIGHT -> if (dark) MidnightDarkSpec else MidnightLightSpec
    GagaPalette.SUNSET -> if (dark) SunsetDarkSpec else SunsetLightSpec
}

internal fun colorSchemeFor(palette: GagaPalette, dark: Boolean): ColorScheme {
    val s = specFor(palette, dark)
    val scheme = if (dark) {
        darkColorScheme(
            primary = s.primary, onPrimary = s.onPrimary,
            primaryContainer = s.primaryContainer, onPrimaryContainer = s.onPrimaryContainer,
            secondary = s.secondary, onSecondary = s.onSecondary,
            secondaryContainer = s.secondaryContainer, onSecondaryContainer = s.onSecondaryContainer,
            tertiary = s.tertiary, onTertiary = s.onTertiary,
            tertiaryContainer = s.tertiaryContainer, onTertiaryContainer = s.onTertiaryContainer,
            background = s.background, onBackground = s.onBackground,
            surface = s.surface, onSurface = s.onSurface,
            surfaceVariant = s.surfaceVariant, onSurfaceVariant = s.onSurfaceVariant,
            outline = s.outline, outlineVariant = s.outlineVariant,
            surfaceTint = s.primary,
            inverseSurface = s.inverseSurface, inverseOnSurface = s.inverseOnSurface,
            inversePrimary = s.inversePrimary,
            error = s.error, onError = s.onError,
            errorContainer = s.errorContainer, onErrorContainer = s.onErrorContainer,
        )
    } else {
        lightColorScheme(
            primary = s.primary, onPrimary = s.onPrimary,
            primaryContainer = s.primaryContainer, onPrimaryContainer = s.onPrimaryContainer,
            secondary = s.secondary, onSecondary = s.onSecondary,
            secondaryContainer = s.secondaryContainer, onSecondaryContainer = s.onSecondaryContainer,
            tertiary = s.tertiary, onTertiary = s.onTertiary,
            tertiaryContainer = s.tertiaryContainer, onTertiaryContainer = s.onTertiaryContainer,
            background = s.background, onBackground = s.onBackground,
            surface = s.surface, onSurface = s.onSurface,
            surfaceVariant = s.surfaceVariant, onSurfaceVariant = s.onSurfaceVariant,
            outline = s.outline, outlineVariant = s.outlineVariant,
            surfaceTint = s.primary,
            inverseSurface = s.inverseSurface, inverseOnSurface = s.inverseOnSurface,
            inversePrimary = s.inversePrimary,
            error = s.error, onError = s.onError,
            errorContainer = s.errorContainer, onErrorContainer = s.onErrorContainer,
        )
    }
    return scheme.copy(
        surfaceContainerLowest = s.surfaceContainerLowest,
        surfaceContainerLow = s.surfaceContainerLow,
        surfaceContainer = s.surfaceContainer,
        surfaceContainerHigh = s.surfaceContainerHigh,
        surfaceContainerHighest = s.surfaceContainerHighest,
    )
}

internal fun extraColorsFor(palette: GagaPalette, dark: Boolean): GagaExtraColors {
    val s = specFor(palette, dark)
    return GagaExtraColors(
        outgoingBubble = s.outgoingBubble,
        incomingBubble = s.incomingBubble,
        onOutgoingBubble = s.onOutgoingBubble,
        onIncomingBubble = s.onIncomingBubble,
        statusOnline = s.statusOnline,
        statusAway = s.statusAway,
        statusBusy = s.statusBusy,
        statusOffline = s.statusOffline,
        success = s.success,
        warning = s.warning,
        accents = s.accents,
        brandGradientStart = s.brandGradientStart,
        brandGradientEnd = s.brandGradientEnd,
        auroraGradient = s.auroraGradient,
    )
}private val MidnightDarkSpec = PaletteSpec(
    primary = hex(0xFFA9C4FF), onPrimary = hex(0xFF002B75),
    primaryContainer = hex(0xFF163A9E), onPrimaryContainer = hex(0xFFDCE4FF),
    secondary = hex(0xFF6FD4D9), onSecondary = hex(0xFF00373A),
    secondaryContainer = hex(0xFF005055), onSecondaryContainer = hex(0xFFB8ECEF),
    tertiary = hex(0xFFD9B8FF), onTertiary = hex(0xFF431C63),
    tertiaryContainer = hex(0xFF5A2D7E), onTertiaryContainer = hex(0xFFF0DBFF),
    background = hex(0xFF070B14), onBackground = hex(0xFFDEE4F2),
    surface = hex(0xFF0C111C), onSurface = hex(0xFFDEE4F2),
    surfaceVariant = hex(0xFF1E2637), onSurfaceVariant = hex(0xFFBCC6DA),
    outline = hex(0xFF8792A8), outlineVariant = hex(0xFF2E394D),
    surfaceContainerLowest = hex(0xFF050810), surfaceContainerLow = hex(0xFF0F1521),
    surfaceContainer = hex(0xFF151C2B), surfaceContainerHigh = hex(0xFF1C2434),
    surfaceContainerHighest = hex(0xFF242D40),
    error = hex(0xFFFFB4AB), onError = hex(0xFF690005),
    errorContainer = hex(0xFF93000A), onErrorContainer = hex(0xFFFFDAD6),
    inverseSurface = hex(0xFFDEE4F2), inverseOnSurface = hex(0xFF1B2233),
    inversePrimary = hex(0xFF1D4ED8),
    outgoingBubble = hex(0xFF243A6E), onOutgoingBubble = hex(0xFFDEE4F2),
    incomingBubble = hex(0xFF19202E), onIncomingBubble = hex(0xFFDEE4F2),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFFFFCE84),
    statusBusy = hex(0xFFFFB4AB), statusOffline = hex(0xFFBCC6DA),
    success = hex(0xFF00C300), warning = hex(0xFFFFCE84),
    accents = GagaAccents(
        brand = hex(0xFFA9C4FF), ocean = hex(0xFF8CC4FF), sky = hex(0xFF7FD8E6),
        violet = hex(0xFFD9B8FF), plum = hex(0xFFF2A6D8), amber = hex(0xFFFFCE84),
        tangerine = hex(0xFFFFB27A), rose = hex(0xFFFFB4AB), slate = hex(0xFFA9C3D2),
        gold = hex(0xFFF5D27A),
    ),
    brandGradientStart = hex(0xFFC0D4FF), brandGradientEnd = hex(0xFF5B8AF0),
    auroraGradient = listOf(hex(0xFFA9C4FF), hex(0xFF6FD4D9), hex(0xFFD9B8FF)),
)

private val SunsetLightSpec = PaletteSpec(
    primary = hex(0xFFB23A0F), onPrimary = hex(0xFFFFFFFF),
    primaryContainer = hex(0xFFFFDBCC), onPrimaryContainer = hex(0xFF3A0C00),
    secondary = hex(0xFF8A5A00), onSecondary = hex(0xFFFFFFFF),
    secondaryContainer = hex(0xFFFFEBC2), onSecondaryContainer = hex(0xFF2C1A00),
    tertiary = hex(0xFF7A3F8F), onTertiary = hex(0xFFFFFFFF),
    tertiaryContainer = hex(0xFFF4DBFF), onTertiaryContainer = hex(0xFF2E0A3A),
    background = hex(0xFFFFFBF8), onBackground = hex(0xFF1F120D),
    surface = hex(0xFFFFFFFF), onSurface = hex(0xFF1F120D),
    surfaceVariant = hex(0xFFF7EEE9), onSurfaceVariant = hex(0xFF55433A),
    outline = hex(0xFF7A665B), outlineVariant = hex(0xFFE4D5CC),
    surfaceContainerLowest = hex(0xFFFFFFFF), surfaceContainerLow = hex(0xFFFDF7F3),
    surfaceContainer = hex(0xFFFAF3EE), surfaceContainerHigh = hex(0xFFF6EDE7),
    surfaceContainerHighest = hex(0xFFF2E8E2),
    error = hex(0xFFB3261E), onError = hex(0xFFFFFFFF),
    errorContainer = hex(0xFFF9DEDC), onErrorContainer = hex(0xFF410E0B),
    inverseSurface = hex(0xFF2E1D16), inverseOnSurface = hex(0xFFFBEFE9),
    inversePrimary = hex(0xFFFFB59B),
    outgoingBubble = hex(0xFFFFDFD2), onOutgoingBubble = hex(0xFF3D1405),
    incomingBubble = hex(0xFFFFFFFF), onIncomingBubble = hex(0xFF1F120D),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFF8A5A00),
    statusBusy = hex(0xFFB3261E), statusOffline = hex(0xFF7A665B),
    success = hex(0xFF00C300), warning = hex(0xFF8C5000),
    accents = GagaAccents(
        brand = hex(0xFFB23A0F), ocean = hex(0xFF1B5FA8), sky = hex(0xFF0E7C8C),
        violet = hex(0xFF7A3F8F), plum = hex(0xFFA63A87), amber = hex(0xFF8A6200),
        tangerine = hex(0xFFB45309), rose = hex(0xFFB3261E), slate = hex(0xFF3E5A6B),
        gold = hex(0xFF8A6A00),
    ),
    brandGradientStart = hex(0xFFD4551F), brandGradientEnd = hex(0xFF8E2A08),
    auroraGradient = listOf(hex(0xFFB23A0F), hex(0xFF8A5A00), hex(0xFF7A3F8F)),
)

private val SunsetDarkSpec = PaletteSpec(
    primary = hex(0xFFFFB59B), onPrimary = hex(0xFF5A1A00),
    primaryContainer = hex(0xFF7E2B0A), onPrimaryContainer = hex(0xFFFFDBCC),
    secondary = hex(0xFFF0C24E), onSecondary = hex(0xFF3F2E00),
    secondaryContainer = hex(0xFF5A4400), onSecondaryContainer = hex(0xFFFFE08A),
    tertiary = hex(0xFFE3B8F5), onTertiary = hex(0xFF4A1C5E),
    tertiaryContainer = hex(0xFF63307A), onTertiaryContainer = hex(0xFFF4DBFF),
    background = hex(0xFF140B08), onBackground = hex(0xFFF0E2DB),
    surface = hex(0xFF1A100C), onSurface = hex(0xFFF0E2DB),
    surfaceVariant = hex(0xFF32231D), onSurfaceVariant = hex(0xFFD6C3B9),
    outline = hex(0xFFA08A7E), outlineVariant = hex(0xFF4A382F),
    surfaceContainerLowest = hex(0xFF100805), surfaceContainerLow = hex(0xFF1A100C),
    surfaceContainer = hex(0xFF21150F), surfaceContainerHigh = hex(0xFF2B1D16),
    surfaceContainerHighest = hex(0xFF3A2A22),
    error = hex(0xFFFFB4AB), onError = hex(0xFF690005),
    errorContainer = hex(0xFF93000A), onErrorContainer = hex(0xFFFFDAD6),
    inverseSurface = hex(0xFFF0E2DB), inverseOnSurface = hex(0xFF2E1D16),
    inversePrimary = hex(0xFFB23A0F),
    outgoingBubble = hex(0xFF5A2A18), onOutgoingBubble = hex(0xFFF0E2DB),
    incomingBubble = hex(0xFF2A1B15), onIncomingBubble = hex(0xFFF0E2DB),
    statusOnline = hex(0xFF00C300), statusAway = hex(0xFFFFCE84),
    statusBusy = hex(0xFFFFB4AB), statusOffline = hex(0xFFD6C3B9),
    success = hex(0xFF00C300), warning = hex(0xFFFFCE84),
    accents = GagaAccents(
        brand = hex(0xFFFFB59B), ocean = hex(0xFF9CCBFF), sky = hex(0xFF7FD8E6),
        violet = hex(0xFFE3B8F5), plum = hex(0xFFF2A6D8), amber = hex(0xFFFFCE84),
        tangerine = hex(0xFFFFB27A), rose = hex(0xFFFFB4AB), slate = hex(0xFFA9C3D2),
        gold = hex(0xFFF5D27A),
    ),
    brandGradientStart = hex(0xFFFFC7B3), brandGradientEnd = hex(0xFFD4682F),
    auroraGradient = listOf(hex(0xFFFFB59B), hex(0xFFF0C24E), hex(0xFFE3B8F5)),
)

internal fun specFor(palette: GagaPalette, dark: Boolean): PaletteSpec = when (palette) {
    GagaPalette.AURORA -> if (dark) AuroraDarkSpec else AuroraLightSpec
    GagaPalette.EMERALD -> if (dark) EmeraldDarkSpec else EmeraldLightSpec
    GagaPalette.MIDNIGHT -> if (dark) MidnightDarkSpec else MidnightLightSpec
    GagaPalette.SUNSET -> if (dark) SunsetDarkSpec else SunsetLightSpec
}

internal fun colorSchemeFor(palette: GagaPalette, dark: Boolean): ColorScheme {
    val s = specFor(palette, dark)
    val scheme = if (dark) {
        darkColorScheme(
            primary = s.primary, onPrimary = s.onPrimary,
            primaryContainer = s.primaryContainer, onPrimaryContainer = s.onPrimaryContainer,
            secondary = s.secondary, onSecondary = s.onSecondary,
            secondaryContainer = s.secondaryContainer, onSecondaryContainer = s.onSecondaryContainer,
            tertiary = s.tertiary, onTertiary = s.onTertiary,
            tertiaryContainer = s.tertiaryContainer, onTertiaryContainer = s.onTertiaryContainer,
            background = s.background, onBackground = s.onBackground,
            surface = s.surface, onSurface = s.onSurface,
            surfaceVariant = s.surfaceVariant, onSurfaceVariant = s.onSurfaceVariant,
            outline = s.outline, outlineVariant = s.outlineVariant,
            surfaceTint = s.primary,
            inverseSurface = s.inverseSurface, inverseOnSurface = s.inverseOnSurface,
            inversePrimary = s.inversePrimary,
            error = s.error, onError = s.onError,
            errorContainer = s.errorContainer, onErrorContainer = s.onErrorContainer,
        )
    } else {
        lightColorScheme(
            primary = s.primary, onPrimary = s.onPrimary,
            primaryContainer = s.primaryContainer, onPrimaryContainer = s.onPrimaryContainer,
            secondary = s.secondary, onSecondary = s.onSecondary,
            secondaryContainer = s.secondaryContainer, onSecondaryContainer = s.onSecondaryContainer,
            tertiary = s.tertiary, onTertiary = s.onTertiary,
            tertiaryContainer = s.tertiaryContainer, onTertiaryContainer = s.onTertiaryContainer,
            background = s.background, onBackground = s.onBackground,
            surface = s.surface, onSurface = s.onSurface,
            surfaceVariant = s.surfaceVariant, onSurfaceVariant = s.onSurfaceVariant,
            outline = s.outline, outlineVariant = s.outlineVariant,
            surfaceTint = s.primary,
            inverseSurface = s.inverseSurface, inverseOnSurface = s.inverseOnSurface,
            inversePrimary = s.inversePrimary,
            error = s.error, onError = s.onError,
            errorContainer = s.errorContainer, onErrorContainer = s.onErrorContainer,
        )
    }
    return scheme.copy(
        surfaceContainerLowest = s.surfaceContainerLowest,
        surfaceContainerLow = s.surfaceContainerLow,
        surfaceContainer = s.surfaceContainer,
        surfaceContainerHigh = s.surfaceContainerHigh,
        surfaceContainerHighest = s.surfaceContainerHighest,
    )
}

internal fun extraColorsFor(palette: GagaPalette, dark: Boolean): GagaExtraColors {
    val s = specFor(palette, dark)
    return GagaExtraColors(
        outgoingBubble = s.outgoingBubble,
        incomingBubble = s.incomingBubble,
        onOutgoingBubble = s.onOutgoingBubble,
        onIncomingBubble = s.onIncomingBubble,
        statusOnline = s.statusOnline,
        statusAway = s.statusAway,
        statusBusy = s.statusBusy,
        statusOffline = s.statusOffline,
        success = s.success,
        warning = s.warning,
        accents = s.accents,
        brandGradientStart = s.brandGradientStart,
        brandGradientEnd = s.brandGradientEnd,
        auroraGradient = s.auroraGradient,
    )
}
