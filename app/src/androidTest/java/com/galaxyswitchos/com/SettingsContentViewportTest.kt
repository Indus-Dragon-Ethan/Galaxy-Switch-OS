package com.galaxyswitchos.com

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyswitchos.com.ui.theme.GalaxySwitchOSTheme
import org.junit.Before
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsContentViewportTest {
    @get:Rule val ui=createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val fixtureName="settings_viewport_test_fixture"
    @Before fun keepTheTestHostInLandscape() {
        ui.activityRule.scenario.onActivity {
            it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        instrumentation.waitForIdleSync()
        ui.waitUntil(5000) {
            instrumentation.targetContext.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        }
        instrumentation.waitForIdleSync()
    }
    @After fun cleanup() {instrumentation.targetContext.deleteSharedPreferences(fixtureName)}

    private fun key(code: Int) {
        ui.waitForIdle()
        val time=SystemClock.uptimeMillis()
        for(action in intArrayOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP))
            assertTrue(instrumentation.uiAutomation.injectInputEvent(KeyEvent(time,SystemClock.uptimeMillis(),action,code,0,0,-1,0,0,InputDevice.SOURCE_GAMEPAD),true))
        ui.waitForIdle()
    }
    private fun endpoint(end: Boolean) {
        ui.waitUntil(5000) {
            val axis=ui.onNodeWithTag("settings-content-scroll",useUnmergedTree=true).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            if(end) kotlin.math.abs(axis.value()-axis.maxValue())<.5f else axis.value()<.5f
        }
    }
    @Test fun configuredConsoleRowsShowBothTheHeaderAndTheFullBottomMargin() {
        val consoles=setOf("Atari 2600","Atari 5200","Atari 7800","Atari Lynx","Atari Jaguar","Game Boy","Game Boy Color","Game Boy Advance","Nintendo 64","Nintendo Switch")
        instrumentation.targetContext.getSharedPreferences(fixtureName,0).edit().clear().putStringSet("consoles",consoles).commit()
        ui.setContent {
            val activityContext=LocalContext.current
            val fixtureContext=remember(activityContext) {
                object: ContextWrapper(activityContext) {
                    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                        super.getSharedPreferences(if(name=="library_preferences") fixtureName else name,mode)
                }
            }
            GalaxySwitchOSTheme(darkTheme=false) {
                CompositionLocalProvider(LocalContext provides fixtureContext) {
                    SettingsScreen(themeMode="light",onThemeModeChange={},outlineColor=Color(0xFF1683FF),onOutlineColorChange={},
                        hasWallpaper=false,onPickWallpaper={},onRemoveWallpaper={},onBack={},onRomsSaved={})
                }
            }
        }
        ui.onNodeWithTag("settings-category-3",useUnmergedTree=true).performTouchInput {click()}
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.onNodeWithTag("settings-console-0",useUnmergedTree=true).assertIsSelected()
        endpoint(false)
        repeat(consoles.size/5) {key(KeyEvent.KEYCODE_DPAD_DOWN)}
        repeat(consoles.size%5) {key(KeyEvent.KEYCODE_DPAD_RIGHT)}
        ui.onNodeWithTag("settings-add-console",useUnmergedTree=true).assertIsSelected()
        endpoint(true)
        val viewport=ui.onNodeWithTag("settings-content-scroll",useUnmergedTree=true).getUnclippedBoundsInRoot()
        val bottom=ui.onNodeWithTag("settings-add-console",useUnmergedTree=true).getUnclippedBoundsInRoot()
        assertTrue("Bottom padding must remain visible, not just the button's edge",bottom.bottom<=viewport.bottom-8.dp)
        repeat(consoles.size%5) {key(KeyEvent.KEYCODE_DPAD_LEFT)}
        repeat(consoles.size/5) {key(KeyEvent.KEYCODE_DPAD_UP)}
        ui.onNodeWithTag("settings-console-0",useUnmergedTree=true).assertIsSelected()
        endpoint(false)
        ui.onNodeWithText("Consolas").assertIsDisplayed()
        val header=ui.onNodeWithText("Consolas").getUnclippedBoundsInRoot()
        assertTrue("Header and top padding must return",header.top>=viewport.top+8.dp)
    }

    @Test fun consoleSaveCompletesBeforeTheSetupWindowCloses() {
        instrumentation.targetContext.getSharedPreferences(fixtureName,0).edit().clear().commit()
        var saved=false
        ui.setContent {
            val activity=LocalContext.current
            val fixture=remember(activity) {object: ContextWrapper(activity) {
                override fun getSharedPreferences(name: String,mode: Int): SharedPreferences=super.getSharedPreferences(if(name=="library_preferences") fixtureName else name,mode)
            }}
            CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
                SettingsScreen(themeMode="light",onThemeModeChange={},outlineColor=Color(0xFF1683FF),onOutlineColorChange={},hasWallpaper=false,onPickWallpaper={},onRemoveWallpaper={},onBack={},onRomsSaved={saved=true})
            }}
        }
        ui.onNodeWithTag("settings-category-3",useUnmergedTree=true).performClick()
        ui.onNodeWithTag("settings-add-console",useUnmergedTree=true).performClick()
        ui.onNodeWithTag("console-choice-0",useUnmergedTree=true).performClick()
        key(KeyEvent.KEYCODE_BUTTON_Y)
        ui.waitUntil(20000) {saved}
        ui.waitUntil(5000) {ui.onAllNodesWithTag("console-dialog",useUnmergedTree=true).fetchSemanticsNodes().isEmpty()}
        ui.onNodeWithTag("console-dialog",useUnmergedTree=true).assertDoesNotExist()
        assertEquals(1,instrumentation.targetContext.getSharedPreferences(fixtureName,0).getStringSet("consoles",emptySet())!!.size)
        invalidateLibraryEntries()
    }

    @Test fun temporaryTransparencyCanBeToggledByTouchAndController() {
        val enabled = mutableStateOf(false)
        val changes = mutableListOf<Boolean>()
        ui.setContent {
            GalaxySwitchOSTheme(darkTheme = false) {
                SettingsScreen(
                    themeMode = "light", onThemeModeChange = {}, outlineColor = Color(0xFF1683FF),
                    onOutlineColorChange = {}, hasWallpaper = true, onPickWallpaper = {},
                    onRemoveWallpaper = {}, onBack = {}, onRomsSaved = {},
                    temporaryTransparencyEnabled = enabled.value,
                    onTemporaryTransparencyChange = { value ->
                        changes += value
                        enabled.value = value
                    }
                )
            }
        }
        ui.onNodeWithTag("settings-category-2", useUnmergedTree = true).performClick()
        val toggle = ui.onNodeWithTag("settings-temporary-transparency", useUnmergedTree = true)
        toggle.performScrollTo().performTouchInput { click() }
        ui.runOnIdle { assertEquals(listOf(true), changes) }
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.runOnIdle { assertEquals(listOf(true, false), changes) }
        toggle.assertIsSelected()
    }

    @Test fun declassifyingAnApplicationRemovesItFromRecentGames() {
        val context = object : ContextWrapper(instrumentation.targetContext) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                super.getSharedPreferences(fixtureName, mode)
        }
        val id = "app:classification-fixture"
        val item = RecentLibraryItem(id, "Fixture", packageName = context.packageName)
        LauncherItemMetadata.setGame(context, id, false, true)
        RecentLibraryItems.record(context, item)
        assertEquals(listOf(id), RecentLibraryItems.read(context).map { it.id })
        LauncherItemMetadata.setGame(context, id, false, false)
        assertTrue(RecentLibraryItems.read(context).isEmpty())
        RecentLibraryItems.record(context, item)
        assertTrue(RecentLibraryItems.read(context).isEmpty())
    }

    @Test fun profilePhotoCanBeChosenByControllerAndRemovedByTouch() {
        val hasPhoto = mutableStateOf(true)
        var pickCount = 0
        ui.setContent {
            GalaxySwitchOSTheme(darkTheme = false) {
                SettingsScreen(
                    themeMode = "light", onThemeModeChange = {}, outlineColor = Color(0xFF1683FF),
                    onOutlineColorChange = {}, hasWallpaper = false, onPickWallpaper = {},
                    onRemoveWallpaper = {}, onBack = {}, onRomsSaved = {},
                    hasProfileImage = hasPhoto.value, onPickProfileImage = { pickCount++ },
                    onRemoveProfileImage = { hasPhoto.value = false }
                )
            }
        }
        ui.onNodeWithTag("settings-category-2", useUnmergedTree = true).performClick()
        ui.onNodeWithTag("settings-profile-image", useUnmergedTree = true)
            .performScrollTo().performTouchInput { click() }
        ui.runOnIdle { assertEquals(1, pickCount) }
        key(KeyEvent.KEYCODE_BUTTON_A)
        ui.runOnIdle { assertEquals(2, pickCount) }
        ui.onNodeWithTag("settings-remove-profile-image", useUnmergedTree = true)
            .performScrollTo().performTouchInput { click() }
        ui.onNodeWithTag("settings-remove-profile-image", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithTag("settings-profile-image", useUnmergedTree = true).assertIsSelected()
    }
}
