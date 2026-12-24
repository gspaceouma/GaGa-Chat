package app.gagachat.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.*
import org.junit.Test

class ColorContrastTest {
    private fun readable(foreground: Color, background: Color) {
        assertTrue("Contrast ${contrastRatio(foreground, background)} is below 4.5:1", contrastRatio(foreground, background) >= 4.5)
    }

    private fun checkScheme(colors: ColorScheme) {
        with(colors) {
            readable(onPrimary, primary)
            readable(onPrimaryContainer, primaryContainer)
            readable(onSecondary, secondary)
            readable(onSecondaryContainer, secondaryContainer)
            readable(onTertiary, tertiary)
            readable(onTertiaryContainer, tertiaryContainer)
            readable(onSurface, surface)
            readable(onBackground, background)
            readable(onSurfaceVariant, surfaceVariant)
            readable(onSurfaceVariant, surfaceContainerHighest)
            readable(primary, surfaceContainerHighest)
            readable(secondary, surfaceContainerHighest)
            readable(tertiary, surfaceContainerHighest)
            readable(onError, error)
            readable(onErrorContainer, errorContainer)
            readable(inverseOnSurface, inverseSurface)
            readable(inversePrimary, inverseSurface)
        }
    }

    @Test fun lightAndDarkSemanticTextPairsAreReadable() {
        checkScheme(LightColors)
        checkScheme(DarkColors)
        for (extra in listOf(LightExtraColors, DarkExtraColors)) {
            readable(extra.onOutgoingBubble, extra.outgoingBubble)
            readable(extra.onIncomingBubble, extra.incomingBubble)
        }
        readable(LightExtraColors.success, LightColors.surfaceContainerHighest)
        readable(DarkExtraColors.success, DarkColors.surfaceContainerHighest)
        readable(LightExtraColors.warning, LightColors.surface)
        readable(DarkExtraColors.warning, DarkColors.surface)
    }

    /**
     * v3 gate: every user-selectable palette must clear the same 4.5:1 bar in
     * both themes. This is what lets Appearance offer four identities without
     * shipping an unreadable combination.
     */
    @Test fun everyPalettePassesInBothThemes() {
        for (palette in GagaPalette.entries) {
            for (dark in listOf(false, true)) {
                val label = "${'$'}{palette.label} dark=${'$'}dark"
                val scheme = colorSchemeFor(palette, dark)
                with(scheme) {
                    readable(onPrimary, primary)
                    readable(onPrimaryContainer, primaryContainer)
                    readable(onSecondary, secondary)
                    readable(onSecondaryContainer, secondaryContainer)
                    readable(onTertiary, tertiary)
                    readable(onTertiaryContainer, tertiaryContainer)
                    readable(onSurface, surface)
                    readable(onBackground, background)
                    readable(onSurfaceVariant, surfaceVariant)
                    readable(onSurfaceVariant, surfaceContainerHighest)
                    readable(primary, surfaceContainerHighest)
                    readable(secondary, surfaceContainerHighest)
                    readable(tertiary, surfaceContainerHighest)
                    readable(onError, error)
                    readable(onErrorContainer, errorContainer)
                    readable(inverseOnSurface, inverseSurface)
                    readable(inversePrimary, inverseSurface)
                }
                val extra = extraColorsFor(palette, dark)
                readable(extra.onOutgoingBubble, extra.outgoingBubble)
                readable(extra.onIncomingBubble, extra.incomingBubble)
                readable(extra.success, scheme.surfaceContainerHighest)
                readable(extra.warning, scheme.surface)
                assertTrue("${'$'}label metadata", contrastRatio(
                    extra.onIncomingBubble.copy(alpha = .78f), extra.incomingBubble,
                ) >= 4.5)
            }
        }
    }

    @Test fun paleToolIconsAndDarkModeAccentsAreAdjustedOnTheirActualContainer() {
        val accents = listOf(Color(0xFFDE8E48), Color(0xFFC4962C), Color(0xFF559A91), GagaGreen, Color(0xFF5268B5))
        for (scheme in listOf(LightColors, DarkColors)) {
            for (accent in accents) {
                val background = accent.copy(alpha = .12f).compositeOver(scheme.surface)
                readable(readableAccent(accent, background), background)
            }
        }
    }

    @Test fun readableAccentsStayUnchangedAndAlphaIsNotIgnored() {
        assertEquals(GagaGreen, readableAccent(GagaGreen, Color.White))
        val faded = Color.Black.copy(alpha = .1f)
        assertTrue(contrastRatio(faded, Color.White) < 2.0)
        readable(readableAccent(faded, Color.White), Color.White)
    }

    @Test fun whiteMediaLabelsRemainReadableEvenOverAWhitePhoto() {
        val darkestRequiredScrim = MediaLabelScrim.compositeOver(Color.White)
        readable(Color.White, darkestRequiredScrim)
    }

    @Test fun floatingMessageMenuLabelsAndDangerActionsAreReadable() {
        readable(ContextMenuContent, ContextMenuSurface)
        readable(ContextMenuSecondary, ContextMenuSurface)
        readable(ContextMenuDanger, ContextMenuSurface)
    }

    @Test fun chatMetadataRemainsReadableOnBothBubbleColors() {
        for (extra in listOf(LightExtraColors, DarkExtraColors)) {
            readable(extra.onIncomingBubble.copy(alpha = .78f), extra.incomingBubble)
            readable(extra.onOutgoingBubble.copy(alpha = .78f), extra.outgoingBubble)
        }
    }

    /**
     * The ten-hue accent ramp is the app's shared colour language. Every hue
     * must stay readable once rendered as a leading icon on its own 12% tinted
     * container (the pattern used by GagaSettingsRow / MoreScreen / Profile).
     */
    @Test fun accentRampStaysReadableOnItsTintedContainer() {
        for ((accents, scheme) in listOf(LightAccents to LightColors, DarkAccents to DarkColors)) {
            val ramp = listOf(
                accents.brand, accents.ocean, accents.sky, accents.violet, accents.plum,
                accents.amber, accents.tangerine, accents.rose, accents.slate, accents.gold,
            )
            for (accent in ramp) {
                val container = accent.copy(alpha = .12f).compositeOver(scheme.surface)
                readable(readableAccent(accent, container), container)
            }
        }
    }

    /**
     * Guards the elevation ramp: every surface tier must be a distinct tone, so
     * nested cards never collapse into one flat colour (the previous dark
     * palette had `surfaceContainerLow == surface`).
     */
    @Test fun surfaceElevationTiersAreDistinct() {
        for (scheme in listOf(LightColors, DarkColors)) {
            val tiers = listOf(
                scheme.surfaceContainerLowest,
                scheme.surfaceContainerLow,
                scheme.surfaceContainer,
                scheme.surfaceContainerHigh,
                scheme.surfaceContainerHighest,
            )
            assertEquals("Elevation ramp must have five distinct tiers", tiers.size, tiers.toSet().size)
        }
    }

    @Test fun shippedBrandUsesLogoGreenAndNeutralSurfaces() {
        assertEquals(Color(0xFF00C300), GagaEmerald)
        assertEquals(Color(0xFFF7F8F7), LightBackground)
        assertEquals(Color(0xFF101210), DarkBackground)
        assertEquals(Color(0xFF171A17), DarkSurface)
        assertEquals(Color(0xFF293329), OutgoingBubbleDark)
        assertEquals(Color(0xFF00C300), LightColors.primary)
        assertEquals(Color(0xFF00C300), DarkColors.primary)
    }

    @Test fun avatarInitialsStayReadableOnBrightAndDarkColors() {
        listOf(GagaGreen, GagaTeal, Color(0xFF43A047), Color(0xFF005C4B)).forEach {
            readable(readableAccent(Color.White, it), it)
        }
    }
}
