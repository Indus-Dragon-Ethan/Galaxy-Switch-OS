package com.galaxyswitchos.com

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import androidx.compose.foundation.focusable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs

// BLOQUE: DIRECCIONES Y RESOLUCIÓN DEL MANDO
internal enum class ControllerDirection {
    LEFT,
    RIGHT,
    UP,
    DOWN,
}

/** Resolve a stick to one cardinal direction, with hysteresis around diagonals and neutral. */
internal class ControllerDirectionResolver {
    var direction: ControllerDirection? = null
        private set

    fun reset() {
        direction = null
    }

    fun resolve(x: Float, y: Float): ControllerDirection? {
        val ax = abs(x)
        val ay = abs(y)
        val horizontal =
            direction == ControllerDirection.LEFT || direction == ControllerDirection.RIGHT
        val vertical = direction == ControllerDirection.UP || direction == ControllerDirection.DOWN
        val useHorizontal =
            when {
                horizontal && ax >= .30f -> !(ay >= .55f && ay > ax + .18f)
                vertical && ay >= .30f -> ax >= .55f && ax > ay + .18f
                maxOf(ax, ay) < .55f -> {
                    direction = null
                    return null
                }
                else -> ax >= ay
            }
        direction =
            if (useHorizontal) {
                if (ax < .30f) null
                else if (x < 0) ControllerDirection.LEFT else ControllerDirection.RIGHT
            } else {
                if (ay < .30f) null
                else if (y < 0) ControllerDirection.UP else ControllerDirection.DOWN
            }
        return direction
    }
}

/** Consume joystick motion before Android's independent X/Y synthesis can move focus twice. */
// BLOQUE: ENTRADA DEL MANDO EN LA VENTANA
internal class ControllerWindowCallback(
    private val window: Window,
    private val original: Window.Callback,
) : Window.Callback by original {
    private val handler = Handler(Looper.getMainLooper())
    private val resolver = ControllerDirectionResolver()
    private var deviceId = -1
    private var heldKey: KeyEvent? = null
    private var carouselStep = false
    fun markCarouselStep() { carouselStep = true }

    private var repeats = 0
    private var awaitingNeutral = false
    private val imeOwnedKeys = mutableSetOf<Int>()
    private val launcherPressedKeys = mutableSetOf<Int>()
    private val keyboardLayoutListener =
        android.view.ViewTreeObserver.OnGlobalLayoutListener {
            if (launcherKeyboardVisible(window.decorView)) suspendForKeyboard()
        }

    init {
        window.decorView.viewTreeObserver.addOnGlobalLayoutListener(keyboardLayoutListener)
    }

    private fun suspendForKeyboard() {
        awaitingNeutral = awaitingNeutral || resolver.direction != null
        stop()
        pendingFeedback.clear()
        launcherPressedKeys.clear()
    }

    private val pendingFeedback = mutableMapOf<Int, Long>()
    private val repeat =
        object : Runnable {
            override fun run() {
                if (launcherKeyboardVisible(window.decorView)) {
                    suspendForKeyboard()
                    return
                }
                val now = SystemClock.uptimeMillis()
                val key = heldKey
                if (key != null) {
                    dispatchWithSound(KeyEvent.changeTimeRepeat(key, now, ++repeats))
                    if (!carouselStep || heldKey == null) {
                        stop()
                        return
                    }
                } else {
                    emit(resolver.direction ?: return)
                }
                handler.postAtTime(this, now + if (carouselStep) 64L else 110L)
            }
        }

    private fun emit(direction: ControllerDirection) {
        if (launcherKeyboardVisible(window.decorView)) {
            suspendForKeyboard()
            return
        }
        val code =
            when (direction) {
                ControllerDirection.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                ControllerDirection.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
                ControllerDirection.UP -> KeyEvent.KEYCODE_DPAD_UP
                ControllerDirection.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            }
        val now = SystemClock.uptimeMillis()
        dispatchWithSound(
            KeyEvent(
                now,
                now,
                KeyEvent.ACTION_DOWN,
                code,
                repeats++,
                0,
                deviceId,
                0,
                0,
                InputDevice.SOURCE_DPAD,
            )
        )
        if (launcherKeyboardVisible(window.decorView)) {
            suspendForKeyboard()
            return
        }
        original.dispatchKeyEvent(
            KeyEvent(
                now,
                now,
                KeyEvent.ACTION_UP,
                code,
                0,
                0,
                deviceId,
                0,
                0,
                InputDevice.SOURCE_DPAD,
            )
        )
    }

    fun stop() {
        handler.removeCallbacks(repeat)
        heldKey = null
        resolver.reset()
        repeats = 0
    }

    fun detach() {
        stop()
        imeOwnedKeys.clear()
        launcherPressedKeys.clear()
        window.decorView.viewTreeObserver
            .takeIf { it.isAlive }
            ?.removeOnGlobalLayoutListener(keyboardLayoutListener)
        if (window.callback === this) window.callback = original
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (launcherKeyboardVisible(window.decorView)) {
            suspendForKeyboard()
            if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
                awaitingNeutral =
                    maxOf(
                        abs(event.getAxisValue(MotionEvent.AXIS_X)),
                        abs(event.getAxisValue(MotionEvent.AXIS_Y)),
                        abs(event.getAxisValue(MotionEvent.AXIS_HAT_X)),
                        abs(event.getAxisValue(MotionEvent.AXIS_HAT_Y)),
                    ) >= .30f
            }
            // The IME has already received input before this post-IME callback.
            // Consume unhandled controller motion so Android cannot synthesize launcher DPAD keys.
            return event.isFromSource(InputDevice.SOURCE_JOYSTICK) ||
                event.isFromSource(InputDevice.SOURCE_GAMEPAD) ||
                original.dispatchGenericMotionEvent(event)
        }
        if (
            !event.isFromSource(InputDevice.SOURCE_JOYSTICK) ||
                event.actionMasked != MotionEvent.ACTION_MOVE
        )
            return original.dispatchGenericMotionEvent(event)
        if (deviceId != event.deviceId) {
            stop()
            deviceId = event.deviceId
        }
        val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val hat = maxOf(abs(hx), abs(hy)) > .5f
        val x = if (hat) hx else event.getAxisValue(MotionEvent.AXIS_X)
        val y = if (hat) hy else event.getAxisValue(MotionEvent.AXIS_Y)
        if (awaitingNeutral) {
            if (maxOf(abs(x), abs(y)) < .30f) awaitingNeutral = false
            return true
        }
        val previous = resolver.direction
        val next = resolver.resolve(x, y)
        if (next != previous) {
            handler.removeCallbacks(repeat)
            repeats = 0
            if (next != null) {
                emit(next)
                handler.postDelayed(repeat, if (carouselStep) 140L else 320L)
            }
        }
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (launcherKeyboardVisible(window.decorView)) {
            suspendForKeyboard()
            if (event.isLauncherControllerInput()) {
                if (event.action == KeyEvent.ACTION_DOWN) imeOwnedKeys.add(event.keyCode)
                else if (event.action == KeyEvent.ACTION_UP) imeOwnedKeys.remove(event.keyCode)
                return true
            }
            return original.dispatchKeyEvent(event)
        }
        if (event.keyCode in imeOwnedKeys) {
            if (event.action == KeyEvent.ACTION_UP) imeOwnedKeys.remove(event.keyCode)
            return true
        }
        if (event.isLauncherControllerInput()) {
            if (event.action == KeyEvent.ACTION_DOWN) launcherPressedKeys.add(event.keyCode)
            else if (
                event.action == KeyEvent.ACTION_UP && !launcherPressedKeys.remove(event.keyCode)
            )
                return true
        }
        // Android otherwise treats Start as an activation key on focused Compose controls.
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_START) return true
        val held = heldKey
        if (held != null && held.keyCode == event.keyCode && held.deviceId == event.deviceId) {
            if (event.action == KeyEvent.ACTION_UP) stop()
            return true
        }
        if (held != null && event.action == KeyEvent.ACTION_UP) return dispatchWithSound(event)
        if ((held != null && event.action == KeyEvent.ACTION_DOWN) || event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT ||
            event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1)
            stop()
        val handled = dispatchWithSound(event)
        if (handled && carouselStep && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            heldKey = KeyEvent(event)
            handler.postDelayed(repeat, 140L)
        }
        return handled
    }

    private fun dispatchWithSound(event: KeyEvent): Boolean {
        val code = event.keyCode
        val before = LauncherAudio.actionVersion
        carouselStep = false
        val handled = original.dispatchKeyEvent(event)
        if (launcherKeyboardVisible(window.decorView)) {
            suspendForKeyboard()
            return handled
        }
        if (code == KeyEvent.KEYCODE_BUTTON_B || code == KeyEvent.KEYCODE_ESCAPE) {
            if (
                event.action == KeyEvent.ACTION_DOWN &&
                    event.repeatCount == 0 &&
                    handled &&
                    before == LauncherAudio.actionVersion
            ) {
                LauncherAudio.play(window.context, LauncherSound.BACK)
            }
            return handled
        }
        val fallback =
            when (code) {
                KeyEvent.KEYCODE_BUTTON_A,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER -> LauncherSound.CONFIRM
                KeyEvent.KEYCODE_BACK -> LauncherSound.BACK
                else -> null
            }
        if (fallback != null) {
            // Compose clickables can activate on release, while screen shortcuts activate on press.
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && handled) {
                pendingFeedback[code] = before
            } else if (event.action == KeyEvent.ACTION_UP) {
                val onPress = pendingFeedback.remove(code)
                if (
                    !event.isCanceled && onPress != null && onPress == LauncherAudio.actionVersion
                ) {
                    LauncherAudio.play(window.context, fallback)
                }
            }
        } else if (
            event.action == KeyEvent.ACTION_DOWN && handled && before == LauncherAudio.actionVersion
        ) {
            val sound =
                when (code) {
                    KeyEvent.KEYCODE_BUTTON_Y ->
                        LauncherSound.CONFIRM.takeIf { event.repeatCount == 0 }
                    in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT ->
                        LauncherSound.NAVIGATION
                    KeyEvent.KEYCODE_BUTTON_L1,
                    KeyEvent.KEYCODE_BUTTON_R1 ->
                        LauncherSound.SHOULDER.takeIf { event.repeatCount == 0 }
                    else -> null
                }
            sound?.let { LauncherAudio.play(window.context, it) }
        }
        return handled
    }

    override fun onPointerCaptureChanged(hasCapture: Boolean) =
        original.onPointerCaptureChanged(hasCapture)

    override fun onProvideKeyboardShortcuts(
        data: MutableList<android.view.KeyboardShortcutGroup>,
        menu: android.view.Menu?,
        deviceId: Int,
    ) = original.onProvideKeyboardShortcuts(data, menu, deviceId)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) {
            stop()
            pendingFeedback.clear()
            launcherPressedKeys.clear()
        }
        original.onWindowFocusChanged(hasFocus)
    }
}

internal fun attachControllerNavigation(window: Window): ControllerWindowCallback {
    return ControllerWindowCallback(window, window.callback).also { window.callback = it }
}

internal fun KeyEvent.isLauncherControllerInput(): Boolean =
    isFromSource(InputDevice.SOURCE_GAMEPAD) ||
        isFromSource(InputDevice.SOURCE_JOYSTICK) ||
        isFromSource(InputDevice.SOURCE_DPAD) ||
        KeyEvent.isGamepadButton(keyCode) ||
        device?.supportsSource(InputDevice.SOURCE_GAMEPAD) == true ||
        device?.supportsSource(InputDevice.SOURCE_JOYSTICK) == true

internal fun launcherKeyboardVisible(view: android.view.View): Boolean =
    androidx.core.view.ViewCompat.getRootWindowInsets(view)
        ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true

/** Choose within the same visible row horizontally, or the closest row vertically. */
// BLOQUE: DESTINO Y ESTADO DEL FOCO
internal fun directionalControlTarget(
    current: String,
    bounds: Map<String, androidx.compose.ui.geometry.Rect>,
    direction: ControllerDirection,
): String? {
    val origin = bounds[current] ?: return null
    val horizontal = direction == ControllerDirection.LEFT || direction == ControllerDirection.RIGHT
    val candidates = bounds.filter { (id, rect) ->
        if (id == current) false
        else {
            val dx = rect.center.x - origin.center.x
            val dy = rect.center.y - origin.center.y
            when (direction) {
                ControllerDirection.LEFT ->
                    dx < -1f && abs(dy) <= maxOf(origin.height, rect.height) * .6f
                ControllerDirection.RIGHT ->
                    dx > 1f && abs(dy) <= maxOf(origin.height, rect.height) * .6f
                ControllerDirection.UP -> dy < -maxOf(1f, origin.height * .5f)
                ControllerDirection.DOWN -> dy > maxOf(1f, origin.height * .5f)
            }
        }
    }
    if (horizontal) return candidates.minByOrNull { abs(it.value.center.x - origin.center.x) }?.key
    val nearestRow =
        candidates.minOfOrNull { abs(it.value.center.y - origin.center.y) } ?: return null
    return candidates
        .filter { abs(it.value.center.y - origin.center.y) <= nearestRow + origin.height * .5f }
        .minByOrNull { abs(it.value.center.x - origin.center.x) }
        ?.key
}

/** A screen owns input even before its lazy children load, including when opened by touch. */
internal fun Modifier.controllerEntryFocus(): Modifier = composed {
    val requester = remember { FocusRequester() }
    var ownsFocus by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val mode = LocalInputModeManager.current.inputMode
    LaunchedEffect(windowFocused, mode, ownsFocus) {
        if (windowFocused) {
            withFrameNanos {}
            if (!ownsFocus) requester.requestFocus()
        }
    }
    focusRequester(requester).onFocusChanged { ownsFocus = it.hasFocus }.focusable()
}

/** Switch to controller/keyboard focus before processing the first hardware key. */
internal fun Modifier.controllerKeyInput(
    handler: (androidx.compose.ui.input.key.KeyEvent) -> Boolean
): Modifier = composed {
    val view = androidx.compose.ui.platform.LocalView.current
    val inputMode = LocalInputModeManager.current
    val currentHandler by rememberUpdatedState(handler)
    val previewHandler =
        remember(inputMode, view) {
            { event: androidx.compose.ui.input.key.KeyEvent ->
                if (launcherKeyboardVisible(view)) false
                else {
                    if (event.type == KeyEventType.KeyDown) {
                        keepLauncherSystemBarsHidden(view)
                        inputMode.requestInputMode(InputMode.Keyboard)
                    }
                    currentHandler(event)
                }
            }
        }
    onPreviewKeyEvent(previewHandler)
}

// Los atajos de edición nunca deben adelantarse al teclado: B/X pueden borrar o cambiar su distribución.
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun Modifier.controllerKeyBeforeSoftKeyboard(
    handler: (androidx.compose.ui.input.key.KeyEvent) -> Boolean
): Modifier = composed {
    val view = androidx.compose.ui.platform.LocalView.current
    onPreInterceptKeyBeforeSoftKeyboard { event ->
        if (event.nativeKeyEvent.isLauncherControllerInput() || launcherKeyboardVisible(view)) false
        else handler(event)
    }
}

/** Stable, non-visual selectors for controller regression checks. */
internal fun Modifier.controllerState(tag: String, active: Boolean): Modifier =
    testTag(tag).semantics { selected = active }
