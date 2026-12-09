package com.galaxyswitchos.com

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class HomeCarouselLayoutTest {
    @get:Rule val ui = createComposeRule()

    @Test fun returningHomeDoesNotKeepThePreviousSectionDuringTheFade() {
        val route = androidx.compose.runtime.mutableStateOf("Biblioteca")
        val generation = androidx.compose.runtime.mutableIntStateOf(0)
        ui.setContent {
            LauncherTransition(route.value, softPage = true, resetKey = generation.intValue) {
                androidx.compose.material3.Text(it)
            }
        }
        ui.onNodeWithText("Biblioteca").assertIsDisplayed()
        ui.mainClock.autoAdvance = false
        ui.runOnIdle {
            route.value = "Inicio"
            generation.intValue++
        }
        ui.mainClock.advanceTimeByFrame()
        ui.onNodeWithText("Biblioteca").assertDoesNotExist()
        ui.onNodeWithText("Inicio").assertIsDisplayed()
    }

    @Test fun narrowStripesDoNotOverrideTheMajorityBehindTheTitle() {
        fun foreground(base: Int,stripe: Int): Color {
            val pixels=IntArray(120*60) {index->if(index/120 in 20..34) stripe else base}
            return wallpaperForeground(WallpaperContrastMap(pixels,120,60),120,60,Rect(0f,0f,120f,60f),Color.Black,false)
        }
        assertEquals(Color.White,foreground(android.graphics.Color.BLACK,android.graphics.Color.WHITE))
        assertEquals(Color.Black,foreground(android.graphics.Color.WHITE,android.graphics.Color.BLACK))
    }
    @Test fun lastTileAndLongTitleMirrorTheFirstEndpoint() {
        val width=2400f
        val end=homeCarouselMaxOffset(width)
        assertEquals(159f,width-(159f+11*406f+384f-end),.01f)
        for(titleWidth in listOf(200f,900f,1800f)) {
            val first=homeCarouselTitleLeft(0,width,titleWidth,0f,end)
            val last=homeCarouselTitleLeft(11,width,titleWidth,end,end)
            assertEquals(first,width-last-titleWidth,.01f)
        }
    }
}
