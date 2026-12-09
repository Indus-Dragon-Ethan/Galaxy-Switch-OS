package com.galaxyswitchos.com

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ControllerFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()

    private fun rawKey(code: Int) {
        val time=SystemClock.uptimeMillis()
        for(action in intArrayOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP)) {
            val event=KeyEvent(time,SystemClock.uptimeMillis(),action,code,0,0,-1,0,0,InputDevice.SOURCE_GAMEPAD)
            assertTrue("Gamepad event was rejected",instrumentation.uiAutomation.injectInputEvent(event,true))
        }
    }
    private fun key(code: Int) {
        ui.waitForIdle();rawKey(code);ui.waitForIdle()
    }
    private fun stick(x: Float,y: Float) {
        val time=SystemClock.uptimeMillis()
        val properties=MotionEvent.PointerProperties().apply {id=0;toolType=MotionEvent.TOOL_TYPE_UNKNOWN}
        val coordinates=MotionEvent.PointerCoords().apply {
            setAxisValue(MotionEvent.AXIS_X,x);setAxisValue(MotionEvent.AXIS_Y,y)
        }
        val event=MotionEvent.obtain(time,time,MotionEvent.ACTION_MOVE,1,arrayOf(properties),arrayOf(coordinates),0,0,1f,1f,-1,0,InputDevice.SOURCE_JOYSTICK,0)
        try {assertTrue(instrumentation.uiAutomation.injectInputEvent(event,true))} finally {event.recycle()}
    }
    private fun selected(tag: String) {ui.onNodeWithTag(tag,useUnmergedTree=true).assertIsSelected()}
    private fun exists(tag: String)=runCatching { ui.onAllNodesWithTag(tag,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun touch(tag: String) {ui.onNodeWithTag(tag,useUnmergedTree=true).performTouchInput {click()};ui.waitForIdle()}

    private fun assertContentEndpoint(end: Boolean) {
        ui.waitUntil(5000) {
            val axis=ui.onNodeWithTag("settings-content-scroll",useUnmergedTree=true).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
            if(end) kotlin.math.abs(axis.value()-axis.maxValue())<.5f else axis.value()<.5f
        }
    }

    @Test fun quickPanelOpensWithHomeStartAndControllerAdjustsVolumeAndCloses() {
        ui.waitUntil(15000) {exists("home-dock-6")}
        val audio=ui.activity.getSystemService(android.media.AudioManager::class.java)
        val original=audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        try {
            ui.runOnIdle {ui.activity.sendBroadcast(android.content.Intent(HomeModeContract.OPEN_PANEL).setPackage(ui.activity.packageName))}
            ui.waitUntil(5000) {ui.onAllNodesWithContentDescription("Configuración rápida").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithContentDescription("Configuración rápida").assertIsDisplayed()
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            assertTrue(audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)<=original)
            ui.onNodeWithTag("control-panel-selection-1",useUnmergedTree=true).assertIsSelected()
            key(KeyEvent.KEYCODE_BUTTON_B)
            ui.onNodeWithContentDescription("Configuración rápida").assertDoesNotExist()
            ui.onNodeWithTag("home-dock-6",useUnmergedTree=true).assertExists()
        } finally {audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,original,0)}
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun accountFieldEditingDoesNotNavigateTheSettingsBehindTheKeyboard() {
        ui.waitUntil(15000) {exists("home-dock-6")}
        touch("home-dock-6");touch("settings-category-1")
        key(KeyEvent.KEYCODE_BUTTON_A)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.onNodeWithText("‹ Metadatos").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        val client=ui.onNodeWithText("Client ID")
        client.assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(5000) {launcherKeyboardVisible(ui.activity.window.decorView)}
        client.performKeyInput {
            pressKey(androidx.compose.ui.input.key.Key.DirectionLeft)
            pressKey(androidx.compose.ui.input.key.Key.DirectionRight)
        }
        client.assertIsFocused()
        client.performImeAction()
        ui.waitUntil(5000) {!launcherKeyboardVisible(ui.activity.window.decorView)}
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        val secret=ui.onNodeWithText("Client Secret")
        secret.assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_A)
        secret.performKeyInput {pressKey(androidx.compose.ui.input.key.Key.DirectionLeft)}
        secret.assertIsFocused()
        secret.performImeAction()
        ui.waitUntil(5000) {!launcherKeyboardVisible(ui.activity.window.decorView)}
        key(KeyEvent.KEYCODE_BUTTON_B)
        ui.onNodeWithContentDescription("Steam").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_BUTTON_A)
        val apiKey=ui.onNodeWithText("Clave API")
        apiKey.performTouchInput {click()}
        ui.waitUntil(5000) {launcherKeyboardVisible(ui.activity.window.decorView)}
        apiKey.assertIsFocused()
        apiKey.performImeAction()
        ui.waitUntil(5000) {!launcherKeyboardVisible(ui.activity.window.decorView)}
    }

    @Test fun settingsShowAScrollRailOnlyWhenTheContentCanScroll() {
        ui.waitUntil(15000) {exists("home-dock-6")}
        touch("home-dock-6")
        ui.onNodeWithTag("settings-scroll-rail").assertDoesNotExist()
        touch("settings-category-2")
        ui.onNodeWithTag("settings-scroll-rail").assertIsDisplayed()
        touch("settings-category-0")
        ui.onNodeWithTag("settings-scroll-rail").assertDoesNotExist()
    }

    @Test fun accountsFollowTheSameControllerNavigationAsOtherSettingsCategories() {
        ui.waitUntil(15000) {exists("home-dock-6")}
        touch("home-dock-6");touch("settings-category-1")
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.onNodeWithContentDescription("Steam").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_UP)
        ui.onNodeWithContentDescription("Steam").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        ui.onNodeWithContentDescription("RetroAchievements").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        ui.onNodeWithContentDescription("IGDB").assertIsFocused()
        ui.onNodeWithText("Confirmar").performClick();ui.waitForIdle()
        ui.onNodeWithText("‹ Metadatos").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        ui.onNodeWithText("Client ID").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        ui.onNodeWithText("Client Secret").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        fun focusedButton(label: String)=ui.onNodeWithText(label,substring=false).fetchSemanticsNode().config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Focused) {false}
        assertTrue("Down must enter the nearest button in the action row",listOf("Guardar y comprobar","Guardar","Desvincular").any {focusedButton(it)})
        repeat(2) {if(!focusedButton("Guardar y comprobar")) key(KeyEvent.KEYCODE_DPAD_LEFT)}
        ui.onNodeWithText("Guardar y comprobar").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        ui.onNodeWithText("Guardar",substring=false).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        ui.onNodeWithText("Guardar y comprobar").assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_B)
        ui.onNodeWithContentDescription("Steam").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_LEFT);selected("settings-category-1")
        key(KeyEvent.KEYCODE_DPAD_UP);selected("settings-category-0")
        key(KeyEvent.KEYCODE_DPAD_DOWN);selected("settings-category-1")
    }

    @Test fun sourceAccountsOpenInlineAndArtworkOpensFromDetails() {
        ui.waitUntil(15000) { exists("home-dock-6") }
        touch("home-dock-6")
        touch("settings-category-1")
        ui.onNodeWithText("IGDB").performClick()
        ui.onNodeWithText("Client ID").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_B)
        ui.onNodeWithText("SteamGridDB").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_B)
        key(KeyEvent.KEYCODE_BUTTON_B)
        ui.waitUntil(5000) { exists("home-slot-0") }
        key(KeyEvent.KEYCODE_BUTTON_R1)
        ui.waitUntil(20000) {exists("library-entry-0")}
        key(KeyEvent.KEYCODE_BUTTON_X)
        ui.waitUntil(5000) {exists("details-category-0")}
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.onNodeWithText("Scrapear juego").assertExists()
        ui.onNodeWithTag("game-artwork-window",useUnmergedTree=true).assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(5000) {exists("game-artwork-window")}
        ui.onNodeWithTag("details-category-1",useUnmergedTree=true).assertDoesNotExist()
        SystemClock.sleep(350)
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "artwork-window-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
        key(KeyEvent.KEYCODE_BUTTON_R1)
        ui.onNodeWithText("Hero").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_B)
        ui.waitUntil(5000) {exists("details-category-1")}
    }

    @Test fun homeReturnRestoresHomeChromeAndPageNavigation() {
        ui.waitUntil(15000) {exists("home-slot-0")}
        key(KeyEvent.KEYCODE_BUTTON_R1)
        ui.waitUntil(20000) {exists("library-entry-0")}
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(10000) {exists("game-page")}
        ui.onNodeWithTag("home-tab-0",useUnmergedTree=true).assertDoesNotExist()
        val originalIntent=ui.activity.intent
        instrumentation.runOnMainSync {
            MainActivity::class.java.getDeclaredMethod("onNewIntent",android.content.Intent::class.java).apply {isAccessible=true}
                .invoke(ui.activity,android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME))
        }
        ui.waitUntil(10000) {exists("home-tab-0") && !exists("game-page")}
        selected("home-tab-0")
        ui.onNodeWithTag("home-dock-0",useUnmergedTree=true).assertIsDisplayed()
        ui.onNodeWithText("Jugar").assertIsDisplayed()
        key(KeyEvent.KEYCODE_BUTTON_R1);selected("home-tab-1")
        key(KeyEvent.KEYCODE_BUTTON_L1);selected("home-tab-0")
        instrumentation.runOnMainSync {ui.activity.intent=originalIntent}
    }

    @Test fun libraryGamePageSupportsControllerAndReturnsToSelection() {
        ui.waitUntil(15000) { exists("home-slot-0") }
        key(KeyEvent.KEYCODE_BUTTON_R1)
        ui.waitUntil(20000) { exists("library-entry-0") }
        ui.onNodeWithText("Confirmar").assertExists()
        touch("library-entry-0")
        ui.onNodeWithTag("game-page",useUnmergedTree=true).assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(5000) { exists("game-page") }
        selected("game-action-Jugar")
        ui.onNodeWithTag("library-name-bubble",useUnmergedTree=true).assertDoesNotExist()
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "game-review-top.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
            }
            bitmap.recycle()
        }
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        ui.onNodeWithText(" Ver más").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.onAllNodesWithText("Cerrar").onLast().performClick()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        selected("game-gallery-0")
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "game-review-gallery.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
            }
            bitmap.recycle()
        }
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        selected("game-gallery-0")
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.onNodeWithTag("game-page",useUnmergedTree=true).assertExists()
        key(KeyEvent.KEYCODE_BUTTON_R1)
        selected("game-gallery-1")
        key(KeyEvent.KEYCODE_BUTTON_X)
        ui.onNodeWithTag("game-fullscreen-media",useUnmergedTree=true).assertExists()
        ui.onAllNodesWithText("Cerrar").onLast().performClick()
        key(KeyEvent.KEYCODE_BUTTON_B)
        ui.waitUntil(5000) { exists("library-entry-0") }
        selected("library-entry-0")
    }

    @Test fun returningFromDockSectionsImmediatelySelectsTheFirstCarouselTile() {
        ui.waitUntil(15000) { exists("home-dock-4") }
        for (index in listOf(4, 6)) {
            touch("home-dock-$index")
            key(KeyEvent.KEYCODE_BUTTON_B)
            ui.waitUntil(5000) { exists("home-dock-$index") }
            val end = SystemClock.uptimeMillis() + 1000
            while (SystemClock.uptimeMillis() < end) {
                ui.waitForIdle()
                selected("home-slot-0")
                ui.onNodeWithTag("home-dock-$index", useUnmergedTree = true).assertIsNotSelected()
                SystemClock.sleep(50)
            }
        }
    }


    @Test fun dockOpenHintWorksByTouchAndController() {
        ui.waitUntil(15000) { exists("home-slot-0") }
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(4) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        selected("home-dock-4")
        ui.onNodeWithText("Abrir").performClick()
        ui.waitUntil(5000) { exists("applications-entry-0") }
        key(KeyEvent.KEYCODE_BUTTON_B)
        selected("home-slot-0")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(4) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        selected("home-dock-4")
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(5000) { exists("applications-entry-0") }
    }

    @Test fun controllerKeepsWorkingAcrossPagesDialogsAndSections() {
        ui.waitUntil(15000) {exists("home-slot-0")}
        selected("home-slot-0")
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        selected("home-slot-1")
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        selected("home-slot-0")
        stick(1f,0f);stick(0f,0f);ui.waitForIdle()
        selected("home-slot-1")
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_UP)
        selected("home-slot-1")

        val firstWidth=ui.onNodeWithTag("home-tab-0").getUnclippedBoundsInRoot().let {it.right-it.left}
        val secondWidth=ui.onNodeWithTag("home-tab-1").getUnclippedBoundsInRoot().let {it.right-it.left}
        repeat(3) {
            key(KeyEvent.KEYCODE_BUTTON_R1)
            selected("home-tab-1")
            if(exists("library-entry-1")) {
                key(KeyEvent.KEYCODE_DPAD_RIGHT);selected("library-entry-1")
                key(KeyEvent.KEYCODE_DPAD_UP);selected("library-entry-1")
            }
            key(KeyEvent.KEYCODE_BUTTON_L1)
            selected("home-tab-0")
            key(KeyEvent.KEYCODE_DPAD_RIGHT);selected("home-slot-2")
            key(KeyEvent.KEYCODE_DPAD_LEFT);selected("home-slot-1")
            assertEquals(firstWidth,ui.onNodeWithTag("home-tab-0").getUnclippedBoundsInRoot().let {it.right-it.left})
            assertEquals(secondWidth,ui.onNodeWithTag("home-tab-1").getUnclippedBoundsInRoot().let {it.right-it.left})
        }
        repeat(6) {rawKey(KeyEvent.KEYCODE_BUTTON_R1);rawKey(KeyEvent.KEYCODE_BUTTON_L1)}
        rawKey(KeyEvent.KEYCODE_DPAD_RIGHT);ui.waitForIdle();selected("home-slot-2")
        key(KeyEvent.KEYCODE_DPAD_LEFT);selected("home-slot-1")
        key(KeyEvent.KEYCODE_BUTTON_R1)
        if(exists("library-entry-0")) {
            repeat(5) {rawKey(KeyEvent.KEYCODE_DPAD_RIGHT)}
            repeat(5) {rawKey(KeyEvent.KEYCODE_DPAD_LEFT)}
            repeat(2) {rawKey(KeyEvent.KEYCODE_DPAD_DOWN)}
            repeat(2) {rawKey(KeyEvent.KEYCODE_DPAD_UP)}
            ui.waitForIdle();selected("library-entry-0")
        }
        key(KeyEvent.KEYCODE_BUTTON_L1)
        touch("home-tab-1")
        key(KeyEvent.KEYCODE_BUTTON_L1)
        key(KeyEvent.KEYCODE_DPAD_LEFT);selected("home-slot-0")

        touch("home-dock-6")
        val firstCategoryTop=ui.onNodeWithTag("settings-category-0",useUnmergedTree=true).getUnclippedBoundsInRoot().top
        for(index in 1..4) {
            key(KeyEvent.KEYCODE_DPAD_DOWN);selected("settings-category-"+index)
            assertEquals("Visible categories should not move",firstCategoryTop,
                ui.onNodeWithTag("settings-category-0",useUnmergedTree=true).getUnclippedBoundsInRoot().top)
        }
        for(index in 5..9) {key(KeyEvent.KEYCODE_DPAD_DOWN);selected("settings-category-"+index)}
        val viewport=ui.onNodeWithTag("settings-categories-viewport",useUnmergedTree=true).getUnclippedBoundsInRoot()
        val lastCategory=ui.onNodeWithTag("settings-category-9",useUnmergedTree=true).getUnclippedBoundsInRoot()
        assertTrue("Last category must be fully visible",lastCategory.bottom.value<=viewport.bottom.value+.5f && lastCategory.top.value>=viewport.top.value-.5f)
        repeat(9) {key(KeyEvent.KEYCODE_DPAD_UP)}
        selected("settings-category-0")
        assertEquals(firstCategoryTop,ui.onNodeWithTag("settings-category-0",useUnmergedTree=true).getUnclippedBoundsInRoot().top)
        touch("settings-category-3")
        key(KeyEvent.KEYCODE_BUTTON_A)
        val hasConsole=exists("settings-console-0")
        if(hasConsole) {
            selected("settings-console-0")
            assertContentEndpoint(false)
            val count=instrumentation.targetContext.getSharedPreferences("library_preferences",0).getStringSet("consoles",emptySet()).orEmpty().size
            repeat(count/4) {key(KeyEvent.KEYCODE_DPAD_DOWN)}
            repeat(count%4) {key(KeyEvent.KEYCODE_DPAD_RIGHT)}
            selected("settings-add-console");assertContentEndpoint(true)
            repeat(count%4) {key(KeyEvent.KEYCODE_DPAD_LEFT)}
            repeat(count/4) {key(KeyEvent.KEYCODE_DPAD_UP)}
            selected("settings-console-0");assertContentEndpoint(false)
        } else selected("settings-add-console")
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(5000) {exists("console-dialog")}
        selected("console-section-0")
        stick(0f,1f);stick(0f,0f);ui.waitForIdle();selected("console-section-1")
        stick(0f,-1f);stick(0f,0f);ui.waitForIdle();selected("console-section-0")
        repeat(3) {rawKey(KeyEvent.KEYCODE_DPAD_DOWN)}
        repeat(3) {rawKey(KeyEvent.KEYCODE_DPAD_UP)}
        ui.waitForIdle();selected("console-section-0")
        key(KeyEvent.KEYCODE_DPAD_DOWN);selected("console-section-1")
        key(KeyEvent.KEYCODE_DPAD_DOWN);selected("console-section-2")
        key(KeyEvent.KEYCODE_DPAD_UP);selected("console-section-1")
        key(KeyEvent.KEYCODE_DPAD_UP);selected("console-section-0")
        key(KeyEvent.KEYCODE_BUTTON_A)
        val before=ui.onAllNodes(isSelected(),useUnmergedTree=true).fetchSemanticsNodes()
            .first {it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) {""}.startsWith("console-choice-")}
            .config[androidx.compose.ui.semantics.SemanticsProperties.TestTag].substringAfterLast('-').toInt()
        key(KeyEvent.KEYCODE_DPAD_DOWN);selected("console-choice-"+(before+1))
        key(KeyEvent.KEYCODE_DPAD_UP);selected("console-choice-"+before)
        key(KeyEvent.KEYCODE_BUTTON_B);selected("console-section-0")
        key(KeyEvent.KEYCODE_BUTTON_B)
        ui.onNodeWithTag("console-dialog").assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_B)
        touch("settings-category-2")
        key(KeyEvent.KEYCODE_BUTTON_A)
        fun focusWallpaperWithController() {
            repeat(10) {
                if(ui.onAllNodesWithTag("settings-wallpaper",useUnmergedTree=true).fetchSemanticsNodes().any {it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Selected) {false}}) return
                key(KeyEvent.KEYCODE_DPAD_DOWN)
            }
            selected("settings-wallpaper")
        }
        focusWallpaperWithController()
        selected("settings-wallpaper")
        stick(0f,-1f);stick(0f,0f);ui.waitForIdle()
        stick(0f,1f);stick(0f,0f);ui.waitForIdle();selected("settings-wallpaper")
        ui.onNodeWithTag("settings-wallpaper",useUnmergedTree=true).assertIsDisplayed()
        repeat(8) {key(KeyEvent.KEYCODE_DPAD_UP)}
        assertContentEndpoint(false)
        focusWallpaperWithController()
        selected("settings-wallpaper");ui.onNodeWithTag("settings-wallpaper",useUnmergedTree=true).assertIsDisplayed()
        key(KeyEvent.KEYCODE_BUTTON_B);selected("settings-category-2")
        key(KeyEvent.KEYCODE_BUTTON_B)
        key(KeyEvent.KEYCODE_DPAD_RIGHT);selected("home-slot-1")

        instrumentation.runOnMainSync {invalidateLauncherApplicationsCache()}
        touch("home-dock-4")
        ui.waitUntil(10000) {exists("applications-entry-0")}
        key(KeyEvent.KEYCODE_DPAD_RIGHT);selected("applications-entry-2")
        key(KeyEvent.KEYCODE_DPAD_DOWN);selected("applications-entry-3")
        key(KeyEvent.KEYCODE_DPAD_UP);selected("applications-entry-2")
        key(KeyEvent.KEYCODE_BUTTON_X);selected("details-category-0")
        key(KeyEvent.KEYCODE_DPAD_DOWN);selected("details-category-1")
        key(KeyEvent.KEYCODE_BUTTON_A);selected("details-artwork")
        ui.onNodeWithTag("details-artwork",useUnmergedTree=true).assertIsDisplayed()
        key(KeyEvent.KEYCODE_BUTTON_B);selected("details-category-1")
        key(KeyEvent.KEYCODE_BUTTON_B)
        key(KeyEvent.KEYCODE_DPAD_RIGHT);selected("applications-entry-4")
        key(KeyEvent.KEYCODE_DPAD_LEFT);selected("applications-entry-2")
        key(KeyEvent.KEYCODE_BUTTON_B)
        key(KeyEvent.KEYCODE_DPAD_LEFT);selected("home-slot-0")
        key(KeyEvent.KEYCODE_BUTTON_X)
        if(exists("details-category-0")) {
            key(KeyEvent.KEYCODE_DPAD_DOWN);selected("details-category-1")
            key(KeyEvent.KEYCODE_BUTTON_A);selected("details-artwork")
            key(KeyEvent.KEYCODE_BUTTON_B);selected("details-category-1")
            key(KeyEvent.KEYCODE_DPAD_UP);selected("details-category-0")
            key(KeyEvent.KEYCODE_BUTTON_B)
            key(KeyEvent.KEYCODE_DPAD_RIGHT);selected("home-slot-1")
        }
    }
}
