package com.galaxyswitchos.com

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class VisualBehaviorTest {
    @Test fun trailerVisibilityFollowsTheScrollableViewport() {
        val viewport=androidx.compose.ui.geometry.Rect(0f,190f,2400f,955f)
        assertTrue(trailerVisible(androidx.compose.ui.geometry.Rect(1600f,510f,2100f,795f),viewport))
        assertTrue(trailerVisible(androidx.compose.ui.geometry.Rect(1600f,170f,2100f,455f),viewport))
        assertFalse(trailerVisible(androidx.compose.ui.geometry.Rect(1600f,-300f,2100f,-15f),viewport))
        assertFalse(trailerVisible(androidx.compose.ui.geometry.Rect.Zero,viewport))
    }
    @Test fun trailerDocumentKeepsAnUnmutedControllablePlayer() {
        val html=gameTrailerDocument("M7lc1UVf-VE")
        assertTrue(html.contains("galaxyPlayer.pauseVideo()"))
        assertTrue(html.contains("galaxyPlayer.playVideo()"))
        assertTrue(html.contains("galaxyPlayer.unMute()"))
        assertFalse(html.contains("stopVideo()"))
        assertThrows(IllegalArgumentException::class.java) {gameTrailerDocument("invalid<script>")}
    }

    @Test fun artworkAccentIgnoresAWhiteBorderAndTransparentPixels() {
        val pixels=IntArray(200) {if(it<150) 0xFFFFFFFF.toInt() else if(it<190) 0xFFFF0000.toInt() else 0x000000FF}
        val color=dominantArtworkColor(pixels)
        assertTrue(color.red>color.green*2)
        assertTrue(color.red>color.blue*2)
    }
    @Test fun dominantColorFollowsTheLargestColoredRegion() {
        val pixels=IntArray(100) {if(it<70) 0xFF0000FF.toInt() else 0xFFFF0000.toInt()}
        val color=dominantArtworkColor(pixels)
        assertTrue(color.blue>color.red*2)
    }
    @Test fun informationPanelAlwaysSupportsReadableWhiteText() {
        for(pixel in listOf(0xFFFF0000,0xFF00FF00,0xFF0000FF,0xFFFFFF00,0xFFFFFFFF,0xFF000000)) {
            val color=dominantArtworkColor(IntArray(30) {pixel.toInt()})
            assertTrue(1.05f/(color.luminance()+.05f)>=4.5f)
        }
    }
    @Test fun partiallyFilledLastRowStillOccupiesOneCompleteGridRow() {
        val metrics=gridScrollRailMetrics(13,6,100,20,220,10,10,0,70,true,true)
        assertEquals(.5f,metrics.position,.001f)
        assertEquals(220f/360f,metrics.visibleFraction,.001f)
    }
    @Test fun changingGridColumnsRecalculatesTheWholeScrollRange() {
        val metrics=gridScrollRailMetrics(13,4,100,20,220,10,10,4,10,true,true)
        assertEquals(.5f,metrics.position,.001f)
        assertEquals(220f/480f,metrics.visibleFraction,.001f)
    }
    @Test fun railReachesBothEndsAndFillsTheTrackWhenEverythingFits() {
        assertEquals(0f,gridScrollRailMetrics(13,6,100,20,220,10,10,0,0,false,true).position,0f)
        assertEquals(1f,gridScrollRailMetrics(13,6,100,20,220,10,10,6,20,true,false).position,0f)
        assertEquals(1f,gridScrollRailMetrics(12,6,100,20,240,10,10,0,0,false,false).visibleFraction,0f)
    }
    @Test fun scrollablePanelUsesItsMeasuredViewportRatherThanAFixedThumb() {
        val metrics=scrollRailMetrics(400f,800f,200f)
        assertEquals(.5f,metrics.position,.001f)
        assertEquals(.2f,metrics.visibleFraction,.001f)
        assertEquals(1f,scrollRailMetrics(800f,800f,200f).position,0f)
        assertEquals(1f,scrollRailMetrics(0f,0f,200f).visibleFraction,0f)
    }
    @Test fun visibleCategoriesDoNotScrollAndHiddenEdgesRevealOnlyWhatIsNeeded() {
        assertEquals(0f,revealScrollDelta(140f,96f,0f,600f),0f)
        assertEquals(0f,revealScrollDelta(504f,96f,0f,600f),0f)
        assertEquals(36f,revealScrollDelta(540f,96f,0f,600f),0f)
        assertEquals(-10f,revealScrollDelta(-10f,96f,0f,600f),0f)
        assertEquals(8f,revealScrollDelta(504f,96f,0f,600f,8f),0f)
    }

    @Test fun wallpaperRegionsChooseIndependentBlackAndWhiteText() {
        val map = WallpaperContrastMap(intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 2, 1)
        assertEquals(androidx.compose.ui.graphics.Color.White, wallpaperForeground(map, 200, 100,
            androidx.compose.ui.geometry.Rect(0f, 0f, 80f, 40f), androidx.compose.ui.graphics.Color.Black, false))
        assertEquals(androidx.compose.ui.graphics.Color.Black, wallpaperForeground(map, 200, 100,
            androidx.compose.ui.geometry.Rect(120f, 0f, 200f, 40f), androidx.compose.ui.graphics.Color.Black, false))
    }
    @Test fun wallpaperContrastSamplesTheVisibleCrop() {
        val map = WallpaperContrastMap(IntArray(8) { if (it % 4 in 1..2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }, 4, 2)
        assertEquals(androidx.compose.ui.graphics.Color.White, wallpaperForeground(map, 100, 100,
            androidx.compose.ui.geometry.Rect(0f, 0f, 100f, 100f), androidx.compose.ui.graphics.Color.Black, false))
    }
    @Test fun wallpaperContrastIncludesTheActualHomeGradient() {
        val map = WallpaperContrastMap(intArrayOf(0xFFFFFFFF.toInt()), 1, 1)
        val bounds = androidx.compose.ui.geometry.Rect(0f, 75f, 100f, 100f)
        assertEquals(androidx.compose.ui.graphics.Color.White, wallpaperForeground(map, 100, 100, bounds,
            androidx.compose.ui.graphics.Color.Black, true))
        assertEquals(androidx.compose.ui.graphics.Color.Black, wallpaperForeground(map, 100, 100, bounds,
            androidx.compose.ui.graphics.Color.Black, false))
    }
    @Test fun monochromeAccentsRemainReadableOnBothThemes() {
        for (surface in listOf(androidx.compose.ui.graphics.Color.White, androidx.compose.ui.graphics.Color.Black)) {
            for (accent in listOf(androidx.compose.ui.graphics.Color.White, androidx.compose.ui.graphics.Color.Black)) {
                val ink = readableAccent(accent, surface)
                val contrast = (maxOf(ink.luminance(), surface.luminance()) + .05f) /
                    (minOf(ink.luminance(), surface.luminance()) + .05f)
                assertTrue(contrast >= 4.5f)
                assertTrue(isMonochromeAccent(accent))
            }
        }
    }

    @Test fun wallpaperBlendMatchesTheReferenceAndHasSoftEndpoints() {
        assertEquals(0f, homeWallpaperFadeAlpha(284f / 1080f), .001f)
        assertEquals(.5f, homeWallpaperFadeAlpha(532f / 1080f), .001f)
        assertEquals(1f, homeWallpaperFadeAlpha(780f / 1080f), .001f)
        assertTrue(homeWallpaperFadeAlpha(294f / 1080f) < .001f)
        assertTrue(homeWallpaperFadeAlpha(770f / 1080f) > .999f)
        var previous = 0f
        for (y in 0..1080) {
            val opacity = homeWallpaperFadeAlpha(y / 1080f)
            assertTrue(opacity >= previous - .00001f)
            previous = opacity
        }
    }

    @Test fun upperWallpaperFitKeepsBothEdgesOfPanoramicImagesVisible() {
        val map = WallpaperContrastMap(intArrayOf(
            0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt()
        ), 4, 1)
        assertEquals(androidx.compose.ui.graphics.Color.White, wallpaperForeground(map, 100, 100,
            androidx.compose.ui.geometry.Rect(0f, 0f, 20f, 10f), androidx.compose.ui.graphics.Color.Black, true))
        assertEquals(androidx.compose.ui.graphics.Color.White, wallpaperForeground(map, 100, 100,
            androidx.compose.ui.geometry.Rect(80f, 0f, 100f, 10f), androidx.compose.ui.graphics.Color.Black, true))
    }

    @Test fun shortWallpapersFillTheWidthRatherThanStretchingSidePixels() {
        val map = WallpaperContrastMap(IntArray(16) {
            if (it % 4 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }, 4, 4)
        assertEquals(androidx.compose.ui.graphics.Color.White, wallpaperForeground(map, 100, 100,
            androidx.compose.ui.geometry.Rect(0f, 0f, 20f, 10f), androidx.compose.ui.graphics.Color.Black, true))
        assertEquals(androidx.compose.ui.graphics.Color.Black, wallpaperForeground(map, 100, 100,
            androidx.compose.ui.geometry.Rect(26f, 0f, 30f, 10f), androidx.compose.ui.graphics.Color.Black, true))
    }
}
