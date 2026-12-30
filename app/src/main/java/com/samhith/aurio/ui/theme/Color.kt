package com.samhith.aurio.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ===================================================================================
// Claymorphism Palette — Soft, Inflated, 3D Tactile Aesthetic
// 1. #F0EFF6 — Soft Warm / Lavender-tinted Pastel Canvas
// 2. #2C2C38 — Soft Deep Charcoal Primary Text & High Contrast Elements
// 3. #7A96FE / #6C5CE7 — Signature Periwinkle / Sky Clay Accent
// 4. Pastel Clay Accents: Peach (#FFB2B2), Mint (#B0ECC8), Lilac (#D4CCFC)
// ===================================================================================

val ClayBackground = Color(0x00F0EFF6)       // Transparent canvas exposing living AppleAmbientGlassCanvas
val ClaySurface = Color(0xEAFFFFFF)          // 92% translucent white frosted glass surface
val ClaySheet = Color(0xFFF8F8FD)            // Dialogs and sheets: solid, so the page behind never shows through
val ClaySurfaceSoft = Color(0xD4F6F5FB)      // 83% translucent white gradient base
val ClayCard = Color(0xEEFFFFFF)             // 93% frosted glass card surface
val ClayLabel = Color(0xFF1C1C26)            // High-contrast deep Apple charcoal text (100% readable)
val ClaySecondaryLabel = Color(0xFF747488)   // Refined subtitle and secondary label
val ClayInactiveIcon = Color(0xFF8E8EA0)     // Inactive navigation & icon tint

// Signature Clay / Apple Glass Primary Colors
val ClayPrimary = Color(0xFF6B88FE)          // Vibrant Apple periwinkle / blue glass
val ClayPrimaryLight = Color(0xFF96AEFF)     // Specular light highlight gradient
val ClayPrimaryDark = Color(0xFF4E6CE8)      // Deep shadow gradient
val ClayPrimaryGlow = Color(0x356B88FE)      // Ambient colored glow

// Pastel Clay Category Accents
val ClayPeach = Color(0xFFFFB8B8)            // Liked songs, hearts, favorites
val ClayPeachDark = Color(0xFFFA9292)
val ClayPeachLight = Color(0xFFFFD4D4)

val ClayMint = Color(0xFFB0ECC8)             // Spotify import, success
val ClayMintDark = Color(0xFF7CDAA2)
val ClayMintLight = Color(0xFFD6F8E4)

val ClayLilac = Color(0xFFD4CCFC)            // Downloads, rooms, playlists
val ClayLilacDark = Color(0xFFB0A2F8)
val ClayLilacLight = Color(0xFFEBE7FE)

val ClayYellow = Color(0xFFFFE082)           // Stars, highlights
val ClayYellowDark = Color(0xFFFFCA28)

// Inset Trough / Input Background
val ClayInset = Color(0x70E6E4EE)            // Translucent debossed glass input & search trough
val ClayInsetBorder = Color(0x50D8D5E4)

// Shadow & Highlight Colors
val ClayShadowDark = Color(0x228C90AB)       // Soft bottom-right diffuse shadow
val ClayShadowAmbient = Color(0x10707490)    // Ambient surrounding shadow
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
val AppleOnAccent = Color.White
val AppleSurface = ClaySurface
val AppleSurfaceGlass = Color(0xF4FFFFFF)
val AppleFill = ClayInset
val AppleSeparator = Color(0xFFDCD9E8)
val AppleGreen = ClayMintDark
val AppleRed = Color(0xFFFF5252)

// ===================================================================================
// Claymorphic 3D Gradients & Light Brushes
// ===================================================================================

// Primary Periwinkle Clay Gradient (for active pills, floating bubble, CTA buttons)
val ClayPrimaryGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF9FB6FF),
        Color(0xFF7A96FE),
        Color(0xFF5E79EB)
    )
)

// Soft White Translucent Apple Glass Gradient (for cards, unselected pills, containers)
val ClayCardGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xE0FFFFFF),
        Color(0xBAF6F5FD),
        Color(0x98ECEAF8)
    )
)

// Inset Glass Trough Gradient (for search bar, inputs, debossed slots)
val ClayInsetGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0x45E2E0EB),
        Color(0x5CECEAF4),
        Color(0x70F4F3F9)
    )
)

// Pastel Peach Clay Gradient (for Liked Songs, Hearts)
val ClayPeachGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFFFD4D4),
        Color(0xFFFFB8B8),
        Color(0xFFFA9292)
    )
)

// Pastel Mint Clay Gradient (for Spotify import)
val ClayMintGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFD6F8E4),
        Color(0xFFB0ECC8),
        Color(0xFF86E0A8)
    )
)

// Pastel Lilac Clay Gradient (for Downloads, Room bubbles)
val ClayLilacGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFEBE7FE),
        Color(0xFFD4CCFC),
        Color(0xFFB5A7F8)
    )
)

// ===================================================================================
// Apple Liquid Glass & Frosted Glass Palette (iOS 18 / Apple Music Vibrancy)
// ===================================================================================

val AppleGlassUltraThin = Color(0x66FFFFFF)          // 40% frosted glass (toolbars, search bar)
val AppleGlassThin = Color(0x94FFFFFF)               // 58% frosted glass (cards, pills)
val AppleGlassRegular = Color(0xC2FFFFFF)            // 76% frosted glass (containers, player sheet)
val AppleGlassThick = Color(0xE8FFFFFF)              // 91% frosted glass (dialogs, full player)
val AppleGlassModal = Color(0xF2FAF9FE)              // 95% modal sheet glass
val AppleGlassDarkTint = Color(0x38181824)           // Translucent dark glass for controls
val AppleGlassDarkPanel = Color(0x7014141E)          // Deep frosted dark glass
val AppleGlassBorderHighlight = Color(0xE6FFFFFF)    // 90% brilliant white specular rim
val AppleGlassBorderMid = Color(0x66FFFFFF)          // 40% edge refraction
val AppleGlassBorderShadow = Color(0x286E7494)       // Translucent edge shadow

// Apple Glass Primary Accents
val AppleGlassBlue = Color(0xFF6B8AFF)               // Vibrant Apple glass blue
val AppleGlassCyan = Color(0xFF4AC7F0)               // Cyan refraction
val AppleGlassGlow = Color(0x407A96FE)               // Neon colored ambient backlight

// Aliased Apple Gradients to Glass Gradients
val ApplePrimaryGradient = ClayPrimaryGradient
val AppleSilverGlossGradient = ClayPrimaryGradient
val AppleWhiteCardGradient = ClayCardGradient

val AppleGlassCardGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xD8FFFFFF),                           // Top-left reflective sheen
        Color(0xA6F8F7FD),                           // Mid translucent diffusion
        Color(0x8CF0EDFA)                            // Bottom-right soft glass tint
    )
)

val AppleGlassPillGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xEEFFFFFF),
        Color(0xBAF6F4FD)
    )
)

val AppleGlassActiveGradient = Brush.linearGradient(
    colors = listOf(
        Color(0xFF8BA5FF),
        Color(0xFF6887FE),
        Color(0xFF4F72F7)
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
        Color(0xFF2C2C38),
        Color(0xFF1E1E28),
        Color(0xFF14141E)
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
        Color(0xFFC0BCDC).copy(alpha = 0.25f)
    )
)
