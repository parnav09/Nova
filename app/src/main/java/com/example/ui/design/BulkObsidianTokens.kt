package com.example.ui.design

import androidx.compose.ui.graphics.Color

/**
 * Quiet dark-luxury obsidian token set scoped exclusively to Bulk Import and harmonized DetailsScreen surfaces.
 * Keeps global Theme/Color tokens and Home Watchlist completely untouched.
 */
object BulkObsidianTokens {
    // Layered obsidian surfaces
    val CanvasVoid = Color(0xFF0A0B0D)
    val SurfaceElevated = Color(0xFF101216)
    val SurfaceSubtle = Color(0xFF161A20)
    val SurfaceCardPressed = Color(0xFF191D24)
    val Scrim = Color(0xCC060709)

    // Brushed-silver hairlines
    val BorderHairline = Color(0x19FFFFFF)       // ~10% white
    val BorderHairlineSubtle = Color(0x12FFFFFF) // ~7% white
    val BorderActive = Color(0x73D9C9A3)         // 45% muted champagne-ivory
    val BorderActiveSoft = Color(0x47D9C9A3)     // 28% muted champagne-ivory

    // Single restrained primary accent: muted champagne-ivory
    val AccentIvory = Color(0xFFD9C9A3)
    val AccentIvorySoft = Color(0x1AD9C9A3)      // ~10% subtle tonal fill (solid reserved for primary CTAs)
    val AccentIvoryMuted = Color(0xB8D9C9A3)     // ~72% secondary ivory ink

    // High-contrast quiet ink hierarchy
    val TextPrimary = Color(0xFFF2F0EC)
    val TextSecondary = Color(0xFF9CA1AA)
    val TextMuted = Color(0xFF636973)
    val OnAccentInk = Color(0xFF0A0B0D)

    // Desaturated semantic tints (tonal borders/labels only — never neon fills)
    val StatusSage = Color(0xFF7DA894)           // Finished / Verified / Added
    val StatusSageSoft = Color(0x1F7DA894)
    val StatusLinen = Color(0xFFC6B792)          // Airing / Watching
    val StatusLinenSoft = Color(0x1FC6B792)
    val StatusSlate = Color(0xFF8F9BB0)          // Upcoming / Plan
    val StatusSlateSoft = Color(0x1F8F9BB0)
    val StatusRosewood = Color(0xFFB8817D)       // Needs Check / Clear / Error
    val StatusRosewoodSoft = Color(0x1FB8817D)
}
