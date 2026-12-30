package com.samhith.aurio.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ===================================================================================
// The Samhith palette, shared with the portfolio and CodeStream: pearl, silver, gold, obsidian.
// - Gold fills carry obsidian text and icons (ClayOnPrimary); white on gold is too faint to read.
// - Gold text and icons on a light page use the deeper bronze (ClayAccentText).
// ===================================================================================

val ClayBackground = Color(0x00F4F2F8)       // Transparent canvas exposing living AppleAmbientGlassCanvas
val ClaySurface = Color(0xEAFFFFFF)          // 92% translucent white frosted glass surface
val ClaySheet = Color(0xFFFAF9FC)            // Dialogs and sheets: solid, so the page behind never shows through
val ClaySurfaceSoft = Color(0xD4F4F2F8)      // 83% translucent white gradient base
val ClayCard = Color(0xEEFFFFFF)             // 93% frosted glass card surface
val ClayLabel = Color(0xFF101115)            // High-contrast deep Apple charcoal text (100% readable)
val ClaySecondaryLabel = Color(0xFF67637A)   // Refined subtitle and secondary label
val ClayInactiveIcon = Color(0xFF7F7A96)     // Inactive navigation & icon tint

// Gold
val ClayPrimary = Color(0xFFC99D54)          // Gold
val ClayPrimaryLight = Color(0xFFE4BD70)     // Bright gold
val ClayPrimaryDark = Color(0xFFAF8756)      // Deep gold
val ClayAccentText = Color(0xFF8A6535)       // Bronze: accent text and icons on light surfaces
val ClayOnPrimary = Color(0xFF101115)        // Obsidian: text and icons on gold
val ClayError = Color(0xFFC0392B)            // Problems only
val ClayPrimaryGlow = Color(0x35C99D54)      // Ambient colored glow

// Category accents: champagne, marble and silver
val ClayPeach = Color(0xFFD4A95A)            // Liked songs, hearts, favorites
val ClayPeachDark = Color(0xFF8A6535)
val ClayPeachLight = Color(0xFFF3E3C3)

val ClayMint = Color(0xFFAD8C69)             // Spotify import, success
val ClayMintDark = Color(0xFF8A6535)
val ClayMintLight = Color(0xFFEFE8DC)

val ClayLilac = Color(0xFFB3AEC2)            // Downloads, rooms, playlists
val ClayLilacDark = Color(0xFF746F8E)
val ClayLilacLight = Color(0xFFEAE6F4)

val ClayYellow = Color(0xFFE4BD70)           // Stars, highlights
val ClayYellowDark = Color(0xFFD4A95A)

// Inset Trough / Input Background
val ClayInset = Color(0x78DEDAEA)            // Translucent debossed glass input & search trough
val ClayInsetBorder = Color(0x50D6D3E4)

// Shadow & Highlight Colors
val ClayShadowDark = Color(0x229691B1)       // Soft bottom-right diffuse shadow
val ClayShadowAmbient = Color(0x109691B1)    // Ambient surrounding shadow
val ClayHighlight = Color(0xE8FFFFFF)        // Top-left specular highlight

// Backwards-compatible Apple/Metallic Aliases so all components inherit Clay Theme
val AppleBackground = ClayBackground
val AppleLabel = ClayLabel
val AppleSecondaryLabel = ClaySecondaryLabel
val AppleMain = ClayPrimary
val AppleGray = ClaySecondaryLabel
val AppleSilver = ClayPrimary
val AppleSilverLight = ClayPrimaryLight
val AppleSilverDark = ClayPrimaryDark
val AppleSilverUltraLight = ClaySurfaceSoft
val AppleBlue = ClayPrimary
val AppleBlueLight = ClayPrimaryLight
val AppleOnAccent = ClayOnPrimary
val AppleSurface = ClaySurface
val AppleSurfaceGlass = Color(0xF4FFFFFF)
val AppleFill = ClayInset
val AppleSeparator = Color(0xFFD6D3E4)
val AppleGreen = ClayMintDark
val AppleRed = Color(0xFFC0392B)

// ===================================================================================
// Claymorphic 3D Gradients & Light Brushes
// ===================================================================================

// Gold gradient (for active pills, floating bubble, CTA buttons)
val ClayPrimaryGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFE4BD70),
        Color(0xFFD0A459),
        Color(0xFFBF924C)
    )
)

// Soft White Translucent Apple Glass Gradient (for cards, unselected pills, containers)
val ClayCardGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xE0FFFFFF),
        Color(0xBAF8F6FB),
        Color(0x98EAE6F4)
    )
)

// Inset Glass Trough Gradient (for search bar, inputs, debossed slots)
val ClayInsetGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0x45DEDAEA),
        Color(0x5CEAE6F4),
        Color(0x70F4F2F8)
    )
)

// Champagne Gradient (for Liked Songs, Hearts)
val ClayPeachGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFF8EED9),
        Color(0xFFF0DDB6),
        Color(0xFFE4C78F)
    )
)

// Marble Gradient (for Spotify import)
val ClayMintGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFF6F1EA),
        Color(0xFFEBE0D3),
        Color(0xFFDCCBB6)
    )
)

// Silver Gradient (for Downloads, Room bubbles)
val ClayLilacGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFF4F2F8),
        Color(0xFFE2DEED),
        Color(0xFFCBC6DA)
    )
)

// ===================================================================================
// Apple Liquid Glass & Frosted Glass Palette (iOS 18 / Apple Music Vibrancy)
// ===================================================================================

val AppleGlassUltraThin = Color(0x66FFFFFF)          // 40% frosted glass (toolbars, search bar)
val AppleGlassThin = Color(0x94FFFFFF)               // 58% frosted glass (cards, pills)
val AppleGlassRegular = Color(0xC2FFFFFF)            // 76% frosted glass (containers, player sheet)
val AppleGlassThick = Color(0xE8FFFFFF)              // 91% frosted glass (dialogs, full player)
val AppleGlassModal = Color(0xF2FAF9FC)              // 95% modal sheet glass
val AppleGlassDarkTint = Color(0x38101115)           // Translucent dark glass for controls
val AppleGlassDarkPanel = Color(0x70101115)          // Deep frosted dark glass
val AppleGlassBorderHighlight = Color(0xE6FFFFFF)    // 90% brilliant white specular rim
val AppleGlassBorderMid = Color(0x66FFFFFF)          // 40% edge refraction
val AppleGlassBorderShadow = Color(0x289691B1)       // Translucent edge shadow

// Apple Glass Primary Accents
val AppleGlassBlue = Color(0xFFC99D54)               // Gold
val AppleGlassCyan = Color(0xFFE4BD70)               // Bright gold
val AppleGlassGlow = Color(0x40C99D54)               // Soft gold light

// Aliased Apple Gradients to Glass Gradients
val ApplePrimaryGradient = ClayPrimaryGradient
val AppleSilverGlossGradient = ClayPrimaryGradient
val AppleWhiteCardGradient = ClayCardGradient

val AppleGlassCardGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xD8FFFFFF),                           // Top-left reflective sheen
        Color(0xA6FAF8FC),                           // Mid translucent diffusion
        Color(0x8CEFECF6)                            // Bottom-right soft glass tint
    )
)

val AppleGlassPillGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xEEFFFFFF),
        Color(0xBAF4F2F8)
    )
)

val AppleGlassActiveGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xFFE4BD70),
        Color(0xFFD0A459),
        Color(0xFFBF924C)
    )
)

val AppleGlassInsetGradient = Brush.linearGradient(
    colors = listOf(
        Color(0x52FFFFFF),
        Color(0x75FFFFFF)
    )
)

val AppleDarkPillGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF1C1E26),
        Color(0xFF16171D),
        Color(0xFF101115)
    )
)

val AppleGlassShine = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.65f),
        Color.White.copy(alpha = 0.15f),
        Color.Transparent
    )
)

val AppleCardBorderGradient = Brush.linearGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.90f),
        Color.White.copy(alpha = 0.40f),
        Color(0xFFB3AEC2).copy(alpha = 0.25f)
    )
)
