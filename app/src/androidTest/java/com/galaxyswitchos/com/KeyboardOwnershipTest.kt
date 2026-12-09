package com.galaxyswitchos.com

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyswitchos.com.ui.theme.GalaxySwitchOSTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyboardOwnershipTest {
    @get:Rule val ui=createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private fun key(code: Int) {
        val now=android.os.SystemClock.uptimeMillis()
        for(action in listOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP)) {
            assertTrue(instrumentation.uiAutomation.injectInputEvent(KeyEvent(now,android.os.SystemClock.uptimeMillis(),action,code,0,0,-1,0,0,InputDevice.SOURCE_GAMEPAD),true))
        }
        instrumentation.waitForIdleSync()
    }
    private fun stick(x: Float) {
        val now=android.os.SystemClock.uptimeMillis()
        val properties=MotionEvent.PointerProperties().apply {id=0}
        val coords=MotionEvent.PointerCoords().apply {setAxisValue(MotionEvent.AXIS_X,x)}
        val event=MotionEvent.obtain(now,now,MotionEvent.ACTION_MOVE,1,arrayOf(properties),arrayOf(coords),0,0,1f,1f,-1,0,InputDevice.SOURCE_JOYSTICK,0)
        try {assertTrue(instrumentation.uiAutomation.injectInputEvent(event,true))} finally {event.recycle()}
        instrumentation.waitForIdleSync()
    }
    @Test fun keyboardOwnsStickAndButtonsInsideLauncherDialog() {
        org.junit.Assume.assumeTrue(android.provider.Settings.Secure.getString(instrumentation.targetContext.contentResolver,"default_input_method")?.startsWith("com.keyboard.com/")==true)
        ui.runOnUiThread {ui.activity.requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE}
        var draft=""
        var launcherKeys=0
        var triggerShow: ()->Unit = {}
        ui.setContent {
            GalaxySwitchOSTheme {
                Dialog(onDismissRequest={},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
                    ImmersiveDialogChrome()
                    val requester=remember {FocusRequester()}
                    val keyboard=LocalSoftwareKeyboardController.current
                    var value by remember {mutableStateOf("")}
                    triggerShow={keyboard?.show()}
                    Box(Modifier.fillMaxSize().controllerKeyInput {
                        if(it.nativeKeyEvent.keyCode in listOf(KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_BUTTON_X,KeyEvent.KEYCODE_BUTTON_B)) launcherKeys++
                        false
                    }.controllerEntryFocus()) {
                        OutlinedTextField(value,{value=it;draft=it},singleLine=true,
                            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(showKeyboardOnFocus=false),
                            modifier=Modifier.testTag("ime-probe").focusRequester(requester))
                    }
                    LaunchedEffect(Unit) {withFrameNanos {};requester.requestFocus()}
                }
            }
        }
        ui.waitForIdle()
        ui.runOnIdle {triggerShow()}
        android.os.SystemClock.sleep(700)
        stick(1f);stick(0f)
        key(KeyEvent.KEYCODE_BUTTON_L2)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_BUTTON_R1)
        stick(1f);stick(0f)
        key(KeyEvent.KEYCODE_BUTTON_B)
        key(KeyEvent.KEYCODE_BUTTON_X)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        stick(1f);stick(0f)
        key(KeyEvent.KEYCODE_BUTTON_B)
        key(KeyEvent.KEYCODE_BUTTON_A)
        key(KeyEvent.KEYCODE_BUTTON_START)
        ui.waitUntil(5000) {draft.isNotEmpty()}
        assertEquals("s",draft)
        assertEquals("The launcher must not navigate behind the IME",0,launcherKeys)
        android.os.SystemClock.sleep(400)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("Closing the IME must return navigation to the launcher",launcherKeys > 0)
        assertEquals("s",draft)
    }
    @Test fun showingKeyboardStopsHeldStickAndBlocksUnhandledControllerEvents() {
        org.junit.Assume.assumeTrue(android.provider.Settings.Secure.getString(instrumentation.targetContext.contentResolver,"default_input_method")?.startsWith("com.keyboard.com/")==true)
        ui.runOnUiThread {ui.activity.requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE}
        var hostKeys=0
        var shortcuts=0
        lateinit var window: android.view.Window
        var showKeyboard: () -> Unit = {}
        var hideKeyboard: () -> Unit = {}
        val shortcut=ControlPanelShortcut {shortcuts++}
        ui.setContent { GalaxySwitchOSTheme {
            Dialog(onDismissRequest={},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
                ImmersiveDialogChrome()
                val view=androidx.compose.ui.platform.LocalView.current
                SideEffect {window=(view.parent as androidx.compose.ui.window.DialogWindowProvider).window}
                val requester=remember {FocusRequester()}
                val keyboard=LocalSoftwareKeyboardController.current
                var value by remember {mutableStateOf("")}
                showKeyboard={keyboard?.show()};hideKeyboard={keyboard?.hide()}
                Box(Modifier.fillMaxSize().onPreviewKeyEvent {
                    if(it.nativeKeyEvent.isLauncherControllerInput()) {hostKeys++;true} else false
                }) {
                    OutlinedTextField(value,{value=it},singleLine=true,
                        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(showKeyboardOnFocus=false),
                        modifier=Modifier.focusRequester(requester))
                }
                LaunchedEffect(Unit) {withFrameNanos {};requester.requestFocus()}
            }
        } }
        fun motion(x: Float) {
            ui.runOnIdle {
                val now=android.os.SystemClock.uptimeMillis()
                val properties=MotionEvent.PointerProperties().apply {id=0}
                val coords=MotionEvent.PointerCoords().apply {setAxisValue(MotionEvent.AXIS_X,x)}
                val event=MotionEvent.obtain(now,now,MotionEvent.ACTION_MOVE,1,arrayOf(properties),arrayOf(coords),0,0,1f,1f,-1,0,InputDevice.SOURCE_JOYSTICK,0)
                try {window.callback.dispatchGenericMotionEvent(event)} finally {event.recycle()}
            }
        }
        fun keyboardVisible(): Boolean {var visible=false;ui.runOnIdle {visible=launcherKeyboardVisible(window.decorView)};return visible}
        ui.waitForIdle()
        ui.runOnIdle {shortcut.attach(window) {shortcuts++};hideKeyboard()}
        ui.waitUntil(5000) {!keyboardVisible()}
        try {
            motion(1f)
            ui.runOnIdle {assertTrue(hostKeys>0);showKeyboard()}
            ui.waitUntil(5000) {keyboardVisible()}
            var before=0
            ui.runOnIdle {before=hostKeys}
            android.os.SystemClock.sleep(500)
            ui.runOnIdle {assertEquals("Held-stick repeats must stop when the IME opens",before,hostKeys)}
            motion(1f)
            ui.runOnIdle {
                listOf(KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_BUTTON_START,KeyEvent.KEYCODE_BUTTON_MODE).forEach {code ->
                    listOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP).forEach {action ->
                        val now=android.os.SystemClock.uptimeMillis()
                        assertTrue(window.callback.dispatchKeyEvent(KeyEvent(now,now,action,code,0,0,-1,0,0,InputDevice.SOURCE_GAMEPAD)))
                    }
                }
                assertEquals("Unhandled gamepad input must not reach raw Compose handlers",before,hostKeys)
                assertEquals("Keyboard input must not open the profile or panel",0,shortcuts)
                val now=android.os.SystemClock.uptimeMillis()
                window.callback.dispatchKeyEvent(KeyEvent(now,now,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_B,0,0,-1,0,0,InputDevice.SOURCE_GAMEPAD))
                hideKeyboard()
            }
            ui.waitUntil(5000) {!keyboardVisible()}
            ui.runOnIdle {
                listOf(KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_BUTTON_START).forEach {code ->
                    val now=android.os.SystemClock.uptimeMillis()
                    window.callback.dispatchKeyEvent(KeyEvent(now,now,KeyEvent.ACTION_UP,code,0,0,-1,0,0,InputDevice.SOURCE_GAMEPAD))
                }
                assertEquals("Releasing IME-owned buttons must not activate the launcher",before,hostKeys)
                assertEquals(0,shortcuts)
            }
            motion(1f)
            ui.runOnIdle {assertEquals("A held stick must return to neutral before the launcher resumes",before,hostKeys)}
            motion(0f);motion(1f);motion(0f)
            ui.runOnIdle {assertTrue(hostKeys>before)}
        } finally {ui.runOnIdle {shortcut.detach()}}
    }

    // Run IME integration tests in the host process: instrumenting the IME itself restarts its service.
    @Test fun gamepadButtonsDoNotOpenHiddenKeyboardOrStealHostControls() {
        org.junit.Assume.assumeTrue(android.provider.Settings.Secure.getString(instrumentation.targetContext.contentResolver,"default_input_method")?.startsWith("com.keyboard.com/")==true)
        lateinit var editor: android.widget.EditText
        val received=mutableListOf<Int>()
        ui.activityRule.scenario.onActivity { activity ->
            activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            editor=object: android.widget.EditText(activity) {
                override fun onKeyDown(code: Int,event: KeyEvent): Boolean {
                    if(event.isFromSource(InputDevice.SOURCE_GAMEPAD)) {received.add(code);return true}
                    return super.onKeyDown(code,event)
                }
                override fun onKeyUp(code: Int,event: KeyEvent): Boolean {
                    return event.isFromSource(InputDevice.SOURCE_GAMEPAD) || super.onKeyUp(code,event)
                }
            }.apply {inputType=android.text.InputType.TYPE_CLASS_TEXT;showSoftInputOnFocus=false}
            activity.setContentView(editor)
            editor.requestFocus()
        }
        var ready=false
        repeat(20) {
            instrumentation.runOnMainSync {ready=editor.hasWindowFocus() && ui.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java).isActive(editor)}
            if(!ready)android.os.SystemClock.sleep(100)
        }
        assertTrue(ready)
        android.os.SystemClock.sleep(200)
        val codes=listOf(KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_BUTTON_X,KeyEvent.KEYCODE_BUTTON_L2,KeyEvent.KEYCODE_BUTTON_SELECT)
        codes.forEach {key(it)}
        android.os.SystemClock.sleep(400)
        instrumentation.runOnMainSync {
            assertEquals(codes,received)
            assertFalse("The IME must stay hidden",editor.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime())==true)
            assertEquals("",editor.text.toString())
        }
    }
}
