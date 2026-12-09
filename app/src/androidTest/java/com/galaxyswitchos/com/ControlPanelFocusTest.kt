package com.galaxyswitchos.com

import android.graphics.PixelFormat
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.galaxyswitchos.com.ui.theme.GalaxySwitchOSTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class ControlPanelFocusTest {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()

    @Test fun overlayKeepsUnderlyingWindowFocusedAndRoutesControllerWithoutWindowFocus() {
        ui.setContent {GalaxySwitchOSTheme {Box(Modifier.fillMaxSize())}}
        val input=ControlPanelInput()
        var closed=false
        var focusLosses=0
        val focusListener=android.view.ViewTreeObserver.OnWindowFocusChangeListener {focused->if(!focused) focusLosses++}
        lateinit var overlay: ComposeView
        val manager=ui.activity.getSystemService(WindowManager::class.java)
        ui.waitUntil(5000) {ui.activity.window.decorView.hasWindowFocus()}
        try {
            ui.runOnIdle {
                ui.activity.window.decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
                overlay=ComposeView(ui.activity).apply {
                    setViewTreeLifecycleOwner(ui.activity)
                    setViewTreeViewModelStoreOwner(ui.activity)
                    setViewTreeSavedStateRegistryOwner(ui.activity)
                    setContent {GalaxySwitchOSTheme {
                        ControlPanelWindow(false,{}, {closed=true},overlay=true,controllerInput=input)
                    }}
                }
                val params=WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,globalControlPanelWindowFlags(),PixelFormat.TRANSLUCENT).apply {
                    token=ui.activity.window.decorView.windowToken
                    title="Panel focus regression fixture"
                }
                manager.addView(overlay,params)
            }
            ui.waitUntil(5000) {input.handler!=null}
            ui.runOnIdle {
                assertTrue(ui.activity.window.decorView.hasWindowFocus())
                assertEquals(0,focusLosses)
                assertTrue(input.dispatch(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN)))
                input.dispatch(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN))
            }
            ui.onNodeWithTag("control-panel-selection-1",true).assertExists().assertIsSelected()
            ui.runOnIdle {
                input.dispatch(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_START))
                input.dispatch(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BUTTON_START))
                assertFalse(closed)
                input.dispatch(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_B))
            }
            ui.waitUntil(5000) {closed}
            ui.runOnIdle {assertEquals(0,focusLosses)}
        } finally {
            ui.runOnIdle {
                ui.activity.window.decorView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                if(overlay.isAttachedToWindow) {manager.removeView(overlay);overlay.disposeComposition()}
            }
        }
    }
}
