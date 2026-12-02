package com.clawdbridge.app

import androidx.compose.ui.graphics.Color
import com.clawdbridge.app.media.ArtworkBlurHelper
import com.clawdbridge.app.state.BackgroundStyle
import com.clawdbridge.app.state.LyricsColorMode
import com.clawdbridge.app.state.LyricsReadabilityGuard
import com.clawdbridge.app.state.PlayerBackgroundMode
import com.clawdbridge.app.state.PlayerStyleConfig
import com.clawdbridge.app.ui.components.relativeLuminance
import com.clawdbridge.app.ui.components.resolveLyricsPalette
import com.clawdbridge.app.ui.theme.resolvePlayerZoneContrastTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerContrastAndLyricsTest {

    @Test
    fun `measureTextureLuminance distinguishes dark top and bright bottom halves`() {
        val width = 40
        val height = 40
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val rgb = if (y < height / 2) 0xFF0A0D14.toInt() else 0xFFF4EFEA.toInt()
            for (x in 0 until width) {
                pixels[y * width + x] = rgb
            }
        }

        val metrics = ArtworkBlurHelper.measureTextureLuminance(pixels, width, height)
        assertTrue("Top half must stay dark: ${metrics.topMeanLuminance}", metrics.topMeanLuminance < 0.15f)
        assertTrue("Bottom half must be bright: ${metrics.bottomMeanLuminance}", metrics.bottomMeanLuminance > 0.80f)
        assertEquals(0f, metrics.topBrightFraction, 0.01f)
        assertEquals(1f, metrics.bottomBrightFraction, 0.01f)
    }

    @Test
    fun `resolvePlayerZoneContrastTheme keeps top bar white and bottom controls dark on split dark-top light-bottom blur`() {
        val theme = resolvePlayerZoneContrastTheme(
            hasMedia = true,
            backgroundMode = PlayerBackgroundMode.BLUR,
            backgroundStyle = BackgroundStyle.BLUR,
            vibrancyFloat = 0.5f,
            isLyricsMode = false,
            preferLightLyricsBackdrop = false,
            effectiveAccent = Color(0xFFF3D5C0), // bright pastel peach accent
            dot1 = Color(0xFF141820),
            cardTint = Color(0xFF1A1E28),
            gridNinePalette = emptyList(),
            meanLuminance = 0.45f,
            brightFraction = 0.45f,
            topMeanLuminance = 0.08f,
            topBrightFraction = 0.02f,
            bottomMeanLuminance = 0.88f,
            bottomBrightFraction = 0.96f
        )

        assertFalse("Dark top zone should keep white top icons", theme.isLightTop)
        assertTrue("Bright bottom zone should flip controls and title to dark ink", theme.isLightBottom)
        assertTrue("Bottom primary title ink must be dark", relativeLuminance(theme.bottomPrimary) < 0.20f)
        assertTrue("Pastel accent must be darkened for contrast on bright bottom", relativeLuminance(theme.bottomAccent) < 0.35f)
        assertTrue("Top primary ink must remain light", relativeLuminance(theme.topPrimary) > 0.70f)
    }

    @Test
    fun `resolvePlayerZoneContrastTheme adapts both top and bottom on full white cover and stays dark-bg on dark cover`() {
        val fullLightTheme = resolvePlayerZoneContrastTheme(
            hasMedia = true,
            backgroundMode = PlayerBackgroundMode.BLUR,
            backgroundStyle = BackgroundStyle.BLUR,
            vibrancyFloat = 0.5f,
            isLyricsMode = false,
            preferLightLyricsBackdrop = false,
            effectiveAccent = Color(0xFFE5E7EB),
            dot1 = Color(0xFFF5F5F5),
            cardTint = Color(0xFFE5E5E5),
            gridNinePalette = emptyList(),
            meanLuminance = 0.90f,
            brightFraction = 0.95f,
            topMeanLuminance = 0.88f,
            topBrightFraction = 0.94f,
            bottomMeanLuminance = 0.91f,
            bottomBrightFraction = 0.96f
        )
        assertTrue(fullLightTheme.isLightTop)
        assertTrue(fullLightTheme.isLightBottom)
        assertTrue(relativeLuminance(fullLightTheme.topPrimary) < 0.20f)
        assertTrue(relativeLuminance(fullLightTheme.bottomPrimary) < 0.20f)

        val darkTheme = resolvePlayerZoneContrastTheme(
            hasMedia = true,
            backgroundMode = PlayerBackgroundMode.BLUR,
            backgroundStyle = BackgroundStyle.BLUR,
            vibrancyFloat = 0.5f,
            isLyricsMode = false,
            preferLightLyricsBackdrop = false,
            effectiveAccent = Color(0xFF34D399),
            dot1 = Color(0xFF0E131B),
            cardTint = Color(0xFF141820),
            gridNinePalette = emptyList(),
            meanLuminance = 0.12f,
            brightFraction = 0.05f,
            topMeanLuminance = 0.10f,
            topBrightFraction = 0.04f,
            bottomMeanLuminance = 0.14f,
            bottomBrightFraction = 0.06f
        )
        assertFalse(darkTheme.isLightTop)
        assertFalse(darkTheme.isLightBottom)
        assertTrue(relativeLuminance(darkTheme.topPrimary) > 0.70f)
        assertTrue(relativeLuminance(darkTheme.bottomPrimary) > 0.70f)
    }

    @Test
    fun `resolveLyricsPalette keeps inactive lines dark when active gradient text is dark on bright backdrop`() {
        val styleConfig = PlayerStyleConfig(
            backgroundMode = PlayerBackgroundMode.BLUR,
            lyricsColorMode = LyricsColorMode.COVER_GRADIENT,
            lyricsReadabilityGuard = LyricsReadabilityGuard.AUTO,
            lyricsAdaptiveContrastEnabled = true,
            lyricsDarkTextThreshold = 0.45f
        )
        val palette = resolveLyricsPalette(
            styleConfig = styleConfig,
            hasMedia = true,
            accentColorHex = "#E8D5E0",
            accentColorsHex = listOf("#F5E9EC", "#D8C0CE", "#A48096"),
            extendedColorsHex = listOf("#F5E9EC", "#E8D5E0", "#382230"),
            playerAccent = Color(0xFFE8D5E0),
            dot1 = Color(0xFFF5E9EC),
            dot2 = Color(0xFFD8C0CE),
            dot3 = Color(0xFF6B4258),
            backgroundStyle = BackgroundStyle.BLUR,
            backdropMeanLuminance = 0.76f,
            backdropBrightFraction = 0.80f,
            backdropPeakLuminance = 0.96f,
            cloudPalette = listOf(Color(0xFFF5E9EC), Color(0xFFE8D5E0), Color(0xFF6B4258))
        )

        assertTrue("Active text should be dark on bright backdrop", palette.isDarkText)
        assertTrue(
            "Inactive lines must stay dark rather than flipping to Color.White (lum=${relativeLuminance(palette.inactiveColor)})",
            relativeLuminance(palette.inactiveColor) < 0.25f
        )
    }
}
