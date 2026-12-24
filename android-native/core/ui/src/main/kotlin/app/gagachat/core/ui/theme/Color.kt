package app.gagachat.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * GaGa Chat design tokens (design system v4 — "GaGa Logo Green").
 *
 * The v3 identity is a layered, four-palette language. [GagaPalette.EMERALD] is
 * the default and the identity the app ships with: the exact GaGa logo-green primary, a
 * warm gold secondary and a clear ocean-blue tertiary over soft green-tinted
 * neutrals. Aurora (iris violet), Midnight (cobalt) and Sunset (terracotta)
 * remain first-class alternatives the user can pick in Settings → Appearance.
 *
 * Every value here is the *GaGa Logo Green* baseline. Other palettes resolve through
 * [colorSchemeFor] / [extraColorsFor] in `Palette.kt`, so a screen that reads
 * `MaterialTheme.colorScheme` or `GagaTheme.accents` re-tints automatically.
 *
 * Every foreground/background pair is verified at >= 4.5:1 by
 * `ColorContrastTest` (all four palettes, light and dark); accents are
 * additionally passed through [readableAccent] on their real 12% container.
 */

// ---------------------------------------------------------------------------
// Brand — GaGa Logo Green
// ---------------------------------------------------------------------------
val GagaEmerald = Color(0xFF00C300)
val GagaEmeraldDeep = Color(0xFF00C300)
val GagaEmeraldDark = Color(0xFF00C300)
val GagaEmeraldLight = Color(0xFFB8FFB8)
val GagaEmeraldContainer = Color(0xFFE0FFE0)

/** Historical alias kept for source compatibility; prefer [GagaEmerald]. */
val GagaIris = GagaEmerald

/**
 * Legacy token name retained because dozens of call sites read it as "the brand
 * accent". It now resolves to the GaGa logo-green primary; new code should prefer
 * `MaterialTheme.colorScheme.primary` or [GagaEmerald].
 */
val GagaGreen = GagaEmerald
val GagaGreenDark = GagaEmeraldDark
val GagaGreenDeep = GagaEmeraldDeep
val GagaGreenLight = GagaEmeraldLight
val GagaGreenContainer = GagaEmeraldContainer

val GagaTeal = Color(0xFF0E7C8C)
val GagaTealDark = Color(0xFF075E6A)

// ---------------------------------------------------------------------------
// Light neutrals — green-tinted paper, never pure grey
// ---------------------------------------------------------------------------
val LightBackground = Color(0xFFF7FBF8)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFECF4EF)
val LightOutline = Color(0xFFD3E0D8)
val LightOutlineStrong = Color(0xFF5E7066)
val LightOnSurface = Color(0xFF0F1A14)
val LightOnSurfaceVariant = Color(0xFF3D4C43)

// Light elevation ramp: one monotonic step per surface tier so nested cards
// stay visually distinct instead of collapsing into a single flat tone.
val LightSurfaceLowest = Color(0xFFFFFFFF)
val LightSurfaceLow = Color(0xFFF4FAF6)
val LightSurfaceContainer = Color(0xFFEFF7F2)
val LightSurfaceHigh = Color(0xFFEBF4EE)
val LightSurfaceHighest = Color(0xFFE7F0EA)

// ---------------------------------------------------------------------------
// Dark neutrals — deep forest
// ---------------------------------------------------------------------------
val DarkBackground = Color(0xFF08120D)
val DarkSurface = Color(0xFF0D1812)
val DarkSurfaceVariant = Color(0xFF22332A)
val DarkOutline = Color(0xFF34473C)
val DarkOutlineStrong = Color(0xFF8A9C91)
val DarkOnSurface = Color(0xFFE1EAE4)
val DarkOnSurfaceVariant = Color(0xFFBFCFC5)

// Dark elevation ramp: each tier lifts a few percent in luminance so stacked
// surfaces read as depth rather than as one flat block.
val DarkSurfaceLowest = Color(0xFF06100B)
val DarkSurfaceLow = Color(0xFF111E16)
val DarkSurfaceContainer = Color(0xFF18281E)
val DarkSurfaceHigh = Color(0xFF202F26)
val DarkSurfaceHighest = Color(0xFF283A30)

// ---------------------------------------------------------------------------
// Chat bubbles
// ---------------------------------------------------------------------------
// Outgoing bubbles carry a soft emerald wash so the brand hue is present in the
// busiest surface in the app; incoming bubbles stay neutral for readability.
// Text pairs are checked against the actual background in ColorContrastTest.
val OutgoingBubbleLight = Color(0xFFD5F3E2)
val OutgoingBubbleDark = Color(0xFF1E4A38)
val IncomingBubbleLight = Color(0xFFFFFFFF)
val IncomingBubbleDark = Color(0xFF1B2C23)

// ---------------------------------------------------------------------------
// Status / semantic
// ---------------------------------------------------------------------------
val StatusOnline = Color(0xFF00C300)
val StatusAway = Color(0xFF8A5A00)
val StatusBusy = Color(0xFFB3261E)
val StatusOffline = Color(0xFF5E7066)
val ErrorRed = Color(0xFFB3261E)
val WarningAmber = Color(0xFFF5A623)
val SuccessGreen = Color(0xFF00C300)

// ---------------------------------------------------------------------------
// Supporting accent ramp (light theme values)
// ---------------------------------------------------------------------------
// Ten hues, one per semantic job. Dark-theme counterparts live below and are
// deliberately *lighter* tints: on a dark surface a dark accent would be
// auto-corrected to near-white by readableAccent and lose its hue.
val AccentBrandLight = Color(0xFF00C300)      // chats, security, support
val AccentOceanLight = Color(0xFF1B5FA8)      // calls, search, profile
val AccentSkyLight = Color(0xFF0E7C8C)        // add friends, sent requests
val AccentVioletLight = Color(0xFF6B3FD4)     // GaGa AI, QR, accessibility
val AccentPlumLight = Color(0xFFA63A87)       // contacts, broadcast lists
val AccentAmberLight = Color(0xFF8A6200)      // notifications, premium
val AccentTangerineLight = Color(0xFFB45309)  // rewards, terms
val AccentRoseLight = Color(0xFFB3261E)       // blocked users, danger rows
val AccentSlateLight = Color(0xFF3E5A6B)      // settings, neutral utility
val AccentGoldLight = Color(0xFF8A6A00)       // staking, wallet earnings

// Supporting accent ramp (dark theme values)
val AccentBrandDark = Color(0xFF00C300)
val AccentOceanDark = Color(0xFF9CCBFF)
val AccentSkyDark = Color(0xFF7FD8E6)
val AccentVioletDark = Color(0xFFC9B6FF)
val AccentPlumDark = Color(0xFFF2A6D8)
val AccentAmberDark = Color(0xFFFFCE84)
val AccentTangerineDark = Color(0xFFFFB27A)
val AccentRoseDark = Color(0xFFFFB4AB)
val AccentSlateDark = Color(0xFFA9C3D2)
val AccentGoldDark = Color(0xFFF5D27A)

// ---------------------------------------------------------------------------
// Gold "PRO" badge
// ---------------------------------------------------------------------------
// A warm *fill* gold (not a text gold) that carries dark brown text in both
// themes; contrast is 7.0:1, well above the 4.5:1 gate.
val GagaGoldFill = Color(0xFFF5A623)
val GagaOnGold = Color(0xFF4A2B00)

// ---------------------------------------------------------------------------
// Gradients — the v3 signature
// ---------------------------------------------------------------------------
// A single diagonal emerald ramp is used for primary actions, the selected
// navigation pill and brand headers. The aurora ramp is reserved for hero
// surfaces so it stays special instead of decorating every card.
val BrandGradientStartLight = Color(0xFF00C300)
val BrandGradientEndLight = Color(0xFF00C300)
val BrandGradientStartDark = Color(0xFF00C300)
val BrandGradientEndDark = Color(0xFF00C300)

val AuroraGradientStartLight = Color(0xFF00C300)
val AuroraGradientMidLight = Color(0xFF0E7C8C)
val AuroraGradientEndLight = Color(0xFF8A5A00)
val AuroraGradientStartDark = Color(0xFF7BE0AF)
val AuroraGradientMidDark = Color(0xFF4FD6C6)
val AuroraGradientEndDark = Color(0xFFF0C24E)

// ---------------------------------------------------------------------------
// Overlays
// ---------------------------------------------------------------------------
// Protect white labels and controls even over the brightest photo.
val MediaLabelScrim = Color.Black.copy(alpha = 0.68f)

// A stable charcoal menu in both themes; white labels stay readable over chat media.
val ContextMenuSurface = Color(0xFF2A3630)
val ContextMenuContent = Color(0xFFFFFFFF)
val ContextMenuSecondary = Color(0xFFD9E2DC)
val ContextMenuDanger = Color(0xFFFFB4AB)
