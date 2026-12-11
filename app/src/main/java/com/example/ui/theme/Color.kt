package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Expressive Crimson-Coral & Deep Obsidian Dark Palette
val PulseCrimson = Color(0xFFFF4D5E)
val PulseOnCrimson = Color(0xFF3F000D)
val PulseCrimsonContainer = Color(0xFF6B0F23)
val PulseOnCrimsonContainer = Color(0xFFFFD9DC)

val PulsePeach = Color(0xFFFFB4A2)
val PulseOnPeach = Color(0xFF4F1D10)
val PulsePeachContainer = Color(0xFF6E2F1E)
val PulseOnPeachContainer = Color(0xFFFFDAD2)

val PulseMint = Color(0xFF5CE1B8)
val PulseOnMint = Color(0xFF00382A)
val PulseMintContainer = Color(0xFF00513E)
val PulseOnMintContainer = Color(0xFF8EFCE0)

val ObsidianBg = Color(0xFF0E0E12)
val ObsidianSurface = Color(0xFF131319)
val ObsidianSurfaceLow = Color(0xFF181821)
val ObsidianSurfaceContainer = Color(0xFF1E1E29)
val ObsidianSurfaceHigh = Color(0xFF272736)
val ObsidianSurfaceHighest = Color(0xFF323244)
val ObsidianOutline = Color(0xFF4A4A60)
val ObsidianOutlineVariant = Color(0xFF2E2E3E)

// Light Expressive Palette
val PulseCrimsonLight = Color(0xFFD62839)
val PulseCrimsonContainerLight = Color(0xFFFFDAD9)
val PulseOnCrimsonContainerLight = Color(0xFF410008)
val PulsePeachLight = Color(0xFF9C422B)
val PulsePeachContainerLight = Color(0xFFFFDBD2)
val PulseMintLight = Color(0xFF006B54)
val PulseMintContainerLight = Color(0xFF8BF8D7)
val LightCanvas = Color(0xFFFDF8F8)
val LightSurfaceContainer = Color(0xFFF5ECEE)
val LightSurfaceHigh = Color(0xFFEDE2E5)

// SponsorBlock Scrubber Segment Semantic Colors
val SponsorColor = Color(0xFF00D400)
val IntroColor = Color(0xFF00FFFF)
val OutroColor = Color(0xFF0202ED)
val SelfPromoColor = Color(0xFFFFFF00)
val InteractionColor = Color(0xFFCC00FF)
val FillerColor = Color(0xFF7300FF)

fun sponsorCategoryColor(category: String): Color = when (category) {
    "sponsor" -> SponsorColor
    "intro" -> IntroColor
    "outro" -> OutroColor
    "selfpromo" -> SelfPromoColor
    "interaction" -> InteractionColor
    "filler", "music_offtopic" -> FillerColor
    else -> SponsorColor
}
