package com.galaxyswitchos.com

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class ControllerNavigationTest {
    @Test fun neutralNoiseDoesNotNavigate() {
        val resolver=ControllerDirectionResolver()
        for(x in listOf(-.3f,0f,.3f)) for(y in listOf(-.3f,0f,.3f)) assertNull(resolver.resolve(x,y))
    }
    @Test fun cardinalDirectionsAndReversal() {
        val resolver=ControllerDirectionResolver()
        assertEquals(ControllerDirection.RIGHT,resolver.resolve(.9f,.1f))
        assertEquals(ControllerDirection.LEFT,resolver.resolve(-.9f,.1f))
        assertEquals(ControllerDirection.DOWN,resolver.resolve(.1f,.9f))
        assertEquals(ControllerDirection.UP,resolver.resolve(.1f,-.9f))
    }
    @Test fun diagonalNoiseDoesNotChangeAxisUntilClearlyIntended() {
        val resolver=ControllerDirectionResolver()
        assertEquals(ControllerDirection.RIGHT,resolver.resolve(.8f,.1f))
        assertEquals(ControllerDirection.RIGHT,resolver.resolve(.7f,.75f))
        assertEquals(ControllerDirection.RIGHT,resolver.resolve(.72f,.70f))
        assertEquals(ControllerDirection.DOWN,resolver.resolve(.5f,.95f))
        assertEquals(ControllerDirection.DOWN,resolver.resolve(.7f,.72f))
    }
    @Test fun releasingTheStickStopsMovementAndAllowsANewDirection() {
        val resolver=ControllerDirectionResolver()
        resolver.resolve(1f,0f)
        assertNull(resolver.resolve(.2f,.1f))
        assertNull(resolver.resolve(.4f,.4f))
        assertEquals(ControllerDirection.UP,resolver.resolve(0f,-.8f))
        resolver.reset()
        assertNull(resolver.direction)
    }
    private val controls=mapOf(
        "theme:left" to Rect(0f,0f,100f,40f),
        "theme:right" to Rect(300f,0f,400f,40f),
        "color:left" to Rect(0f,100f,50f,140f),
        "color:right" to Rect(320f,100f,370f,140f),
        "wallpaper" to Rect(0f,220f,120f,260f)
    )
    @Test fun movingDownChoosesTheControlBelowRatherThanJumpingToTheLeft() {
        assertEquals("color:right",directionalControlTarget("theme:right",controls,ControllerDirection.DOWN))
        assertEquals("theme:right",directionalControlTarget("color:right",controls,ControllerDirection.UP))
    }
    @Test fun horizontalMovementStaysOnTheSameRow() {
        assertEquals("color:right",directionalControlTarget("color:left",controls,ControllerDirection.RIGHT))
        assertNull(directionalControlTarget("wallpaper",controls,ControllerDirection.RIGHT))
        assertNull(directionalControlTarget("theme:left",controls,ControllerDirection.UP))
    }
}
