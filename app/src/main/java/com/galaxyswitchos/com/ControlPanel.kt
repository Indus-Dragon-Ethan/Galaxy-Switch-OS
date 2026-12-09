package com.galaxyswitchos.com

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withScale
import androidx.core.net.toUri
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// BLOQUE: ATAJOS Y ENTRADA DEL MANDO
internal val LocalOpenControlPanel = staticCompositionLocalOf<() -> Unit> { {} }

// BLOQUE: GESTOS HOME/MODE: SOLO SE EJECUTA UNA ACCIÓN POR GESTO.
internal class HomeModeGesture(
    private val handler: android.os.Handler,
    private val onShort: () -> Unit,
    private val onLong: () -> Unit = {},
    private val onDouble: () -> Unit = {},
) {
    private var pressed = false
    private var downAt = 0L
    private var lastUp = 0L
    private var pendingSingle = false
    private var secondTap = false
    private var longHandled = false
    private var ignorePress = false
    private var burstUntil = Long.MIN_VALUE
    private val shortTask = Runnable { pendingSingle = false; onShort() }
    private val longTask = Runnable {
        if (pressed && !longHandled) { longHandled = true; onLong() }
    }
    fun handle(event: android.view.KeyEvent): Boolean {
        if (!isHomeModeButton(event)) return false
        if (event.isCanceled) { reset(); return true }
        when (event.action) {
            android.view.KeyEvent.ACTION_DOWN -> if (!pressed && event.repeatCount == 0) {
                if (event.eventTime <= burstUntil) {
                    pressed = true; ignorePress = true
                    return true
                }
                secondTap = pendingSingle && event.eventTime - lastUp in 0..DOUBLE_TAP_MS
                if (pendingSingle) {
                    handler.removeCallbacks(shortTask)
                    pendingSingle = false
                    if (!secondTap) onShort()
                }
                pressed = true
                downAt = event.eventTime
                longHandled = false
                handler.postDelayed(longTask, LONG_PRESS_MS)
            }
            android.view.KeyEvent.ACTION_UP -> if (pressed) {
                pressed = false
                if (ignorePress) {
                    ignorePress = false
                    burstUntil = event.eventTime + DOUBLE_TAP_MS
                    return true
                }
                handler.removeCallbacks(longTask)
                when {
                    longHandled -> Unit
                    event.eventTime - downAt >= LONG_PRESS_MS -> { longHandled = true; onLong() }
                    secondTap -> { burstUntil = event.eventTime + DOUBLE_TAP_MS; onDouble() }
                    else -> {
                        lastUp = event.eventTime
                        pendingSingle = true
                        handler.postDelayed(shortTask, DOUBLE_TAP_MS)
                    }
                }
                secondTap = false
            }
        }
        return true
    }
    fun reset() {
        handler.removeCallbacks(shortTask); handler.removeCallbacks(longTask)
        pressed = false; pendingSingle = false; secondTap = false; longHandled = false
        ignorePress = false; burstUntil = Long.MIN_VALUE
    }
    companion object {
        const val LONG_PRESS_MS = 500L
        const val DOUBLE_TAP_MS = 270L
    }
}

internal fun isHomeModeButton(event: android.view.KeyEvent): Boolean =
    event.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_MODE ||
        (event.keyCode == android.view.KeyEvent.KEYCODE_HOME &&
            (event.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD) ||
             event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK) ||
             event.device?.supportsSource(android.view.InputDevice.SOURCE_GAMEPAD) == true ||
             event.device?.supportsSource(android.view.InputDevice.SOURCE_JOYSTICK) == true))

internal object HomeModeContract {
    const val OPEN_PANEL = "com.galaxyswitchos.com.OPEN_CONTROL_PANEL"
    const val CLOSE_PANEL = "com.galaxyswitchos.com.CLOSE_CONTROL_PANEL"
    const val DOUBLE_PRESS = "com.galaxyswitchos.com.HOME_MODE_DOUBLE_PRESS"
}

private fun notyOwnsHomeMode(context: Context): Boolean =
    Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any {
            val component = android.content.ComponentName.unflattenFromString(it)
            component?.packageName == "com.example.notyswitch" && component.className.endsWith(".GamepadAccessibilityService")
        }

/** A quick overlapping press; a single volume key stays on Android's normal input path. */
private class PanelVolumeChord(private val open: () -> Unit) {
    private var firstKey = 0
    private var firstTime = 0L
    private var device = -1
    private var consumedKey = 0

    fun reset() {
        firstKey = 0
        consumedKey = 0
        device = -1
    }

    fun handle(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (key != KeyEvent.KEYCODE_VOLUME_UP && key != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.deviceId != device) {
            reset()
            device = event.deviceId
        }
        if (event.action == KeyEvent.ACTION_UP || event.isCanceled) {
            val consumed = key == consumedKey
            if (consumed) consumedKey = 0
            if (key == firstKey) firstKey = 0
            return consumed
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (consumedKey != 0) return key == consumedKey || event.repeatCount > 0
        if (event.repeatCount > 0) return false
        if (firstKey != 0 && firstKey != key && event.eventTime - firstTime in 0L..220L) {
            consumedKey = key
            open()
            return true
        }
        firstKey = key
        firstTime = event.eventTime
        return false
    }
}

internal class ControlPanelShortcut(private val open: () -> Unit) {
    private val volumeChord = PanelVolumeChord(open)
    private val gestureHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var homeGesture: HomeModeGesture? = null
    private var receiverContext: Context? = null
    private var homeReceiver: android.content.BroadcastReceiver? = null
    private var startArmed = false
    private var attachedWindow: android.view.Window? = null
    private var originalCallback: android.view.Window.Callback? = null
    private var callback: android.view.Window.Callback? = null

    fun attach(window: android.view.Window, onClose: () -> Unit = {}, onStart: () -> Unit = {}) {
        startArmed = false
        val gesture = HomeModeGesture(gestureHandler, onShort = open,
            onDouble = { window.context.sendBroadcast(Intent(HomeModeContract.DOUBLE_PRESS).addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)) })
        homeGesture = gesture
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    HomeModeContract.OPEN_PANEL -> if (!GlobalControlPanelService.isConnected()) open()
                    HomeModeContract.CLOSE_PANEL -> onClose()
                }
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(window.context, receiver,
            android.content.IntentFilter(HomeModeContract.OPEN_PANEL).apply { addAction(HomeModeContract.CLOSE_PANEL) },
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        receiverContext = window.context
        homeReceiver = receiver
        val original = window.callback
        val wrapper =
            object : android.view.Window.Callback by original {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (!GlobalControlPanelService.isConnected() && volumeChord.handle(event)) return true
                    if (launcherKeyboardVisible(window.decorView)) {
                        startArmed = false
                        gesture.reset()
                        return original.dispatchKeyEvent(event)
                    }
                    if (isHomeModeButton(event)) {
                        if (notyOwnsHomeMode(window.context) || GlobalControlPanelService.isConnected()) {
                            gesture.reset()
                            return true
                        }
                        return gesture.handle(event)
                    }
                    if (event.keyCode != KeyEvent.KEYCODE_BUTTON_START)
                        return original.dispatchKeyEvent(event)
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0)
                        startArmed = !event.isCanceled
                    if (event.action == KeyEvent.ACTION_UP) {
                        if (startArmed && !event.isCanceled) onStart()
                        startArmed = false
                    }
                    return true
                }
            }
        attachedWindow = window
        originalCallback = original
        callback = wrapper
        window.callback = wrapper
    }

    fun detach() {
        volumeChord.reset()
        homeGesture?.reset()
        homeGesture = null
        homeReceiver?.let { receiver -> receiverContext?.let { context -> runCatching { context.unregisterReceiver(receiver) } } }
        homeReceiver = null; receiverContext = null
        startArmed = false
        attachedWindow?.let { if (it.callback === callback) it.callback = originalCallback }
        attachedWindow = null
        originalCallback = null
        callback = null
    }
}

internal class ControlPanelInput {
    var handler: ((KeyEvent) -> Boolean)? = null

    fun dispatch(event: KeyEvent): Boolean = handler?.invoke(event) ?: false
}

@Suppress("DEPRECATION")
internal fun globalControlPanelWindowFlags(): Int =
    android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN or
        android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM

// BLOQUE: VENTANA DEL PANEL DE CONTROL
@Composable
internal fun ControlPanelWindow(
    dark: Boolean,
    onDarkChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    overlay: Boolean = false,
    controllerInput: ControlPanelInput? = null,
    onEditingChange: (Boolean) -> Unit = {},
    onOverlayBrightness: (Float) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val opacity =
        remember(context) {
            temporaryLauncherOpacity(
                context
                    .getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
                    .getBoolean(TEMPORARY_TRANSPARENCY_KEY, false)
            )
        }
    val activity = LocalActivity.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var brightness by remember {
        mutableFloatStateOf(
            (Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    128,
                ) / 255f)
        )
    }
    var adjustedBrightness by remember { mutableStateOf<Float?>(null) }
    var volume by remember { mutableFloatStateOf(0f) }
    var selected by remember { mutableIntStateOf(PANEL_HOME) }
    var accessRequested by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            visible = false
            scope.launch {
                delay(260)
                onDismiss()
            }
        }
    }
    LaunchedEffect(Unit) {
        LauncherAudio.playPanelOpening(context)
        visible = true
    }
    LaunchedEffect(audio) {
        while (true) {
            volume =
                audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                    audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            delay(300)
        }
    }
    fun setBrightness(value: Float) {
        brightness = value.coerceIn(.01f, 1f)
        adjustedBrightness = brightness
        if (overlay) onOverlayBrightness(brightness)
        val canWrite = Settings.System.canWrite(context)
        activity?.window?.let { window ->
            window.attributes = window.attributes.apply { screenBrightness = if (canWrite) -1f else brightness }
        }
        runCatching {
            if (Settings.System.canWrite(context)) {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                )
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    (brightness * 255).roundToInt().coerceAtLeast(1),
                )
            } else if (!accessRequested) {
                accessRequested = true
                if (overlay) onDismiss()
                context.startActivity(
                    Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            "package:${context.packageName}".toUri(),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
    fun setVolume(value: Float) {
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        runCatching {
            audio.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                (value.coerceIn(0f, 1f) * maximum).roundToInt(),
                0,
            )
        }
        volume =
            audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maximum.coerceAtLeast(1)
    }
    val allNotices by PanelNotifications.feed.collectAsState()
    var messagesOnly by remember { mutableStateOf(false) }
    val feed = remember(allNotices, messagesOnly) {
        allNotices?.filter { isPanelMessage(it.notification) == messagesOnly }
    }
    val notices = feed.orEmpty()
    val notificationRows = if (feed == null) 1 else notices.size
    var adjustingSlider by remember { mutableStateOf(false) }
    var lastShortcut by remember { mutableIntStateOf(PANEL_HOME) }
    var lastSlider by remember { mutableIntStateOf(PANEL_BRIGHTNESS) }
    LaunchedEffect(notificationRows) {
        if (selected > notificationRows) selected = if (notificationRows == 0) { if (messagesOnly) -1 else lastSlider } else notificationRows
    }

    fun openSettings(action: String) {
        runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { close() }
    }
    var replying by remember { mutableStateOf<android.service.notification.StatusBarNotification?>(null) }
    LaunchedEffect(replying?.key) { onEditingChange(replying != null) }
    fun activate(index: Int) {
        adjustingSlider = false
        selected = index
        when {
            index == 0 -> {
                val panel = Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(panel) }
                    .onSuccess { if (overlay) close() }
                    .onFailure { android.widget.Toast.makeText(context, "El panel Wi-Fi no está disponible.", android.widget.Toast.LENGTH_SHORT).show() }
            }
            index == -1 -> {
                messagesOnly = !messagesOnly
                selected = if (messagesOnly && (allNotices == null || allNotices.orEmpty().any { isPanelMessage(it.notification) })) 1 else -1
            }
            index == -2 -> {
                val home = Intent(Intent.ACTION_MAIN).setClass(context, MainActivity::class.java)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                GlobalControlPanelService.rememberGame(context, overlay)
                close()
                context.startActivity(home)
            }
            index == 1 && feed == null -> openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            index in 1..notices.size -> {
                val item = notices[index-1]
                if (replyAction(item.notification) != null) replying = item
                else if (isPanelProgress(item.notification)) {
                    panelCancelAction(item.notification)?.actionIntent?.let { runCatching { it.send() } }
                } else item.notification.contentIntent?.let { intent ->
                    val options = android.app.ActivityOptions.makeBasic()
                    if (android.os.Build.VERSION.SDK_INT >= 34) {
                        options.pendingIntentBackgroundActivityStartMode = if (android.os.Build.VERSION.SDK_INT >= 36)
                            android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                        else android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }
                    runCatching { intent.send(context, 0, null, null, null, null, options.toBundle()) }
                        .onSuccess { if (intent.isActivity) close() }
                        .onFailure { android.widget.Toast.makeText(context, "La aplicación ya no permite abrir este aviso.", android.widget.Toast.LENGTH_SHORT).show() }
                }
            }
        }
        LauncherAudio.playPanelEffect(context, LauncherSound.CONFIRM)
    }
    fun confirmSelection() {
        if (selected == PANEL_BRIGHTNESS || selected == PANEL_VOLUME) {
            adjustingSlider = !adjustingSlider
            LauncherAudio.playPanelEffect(context, LauncherSound.CONFIRM)
        }
        else activate(selected)
    }
    fun back() {
        LauncherAudio.playPanelEffect(context, LauncherSound.BACK)
        if (adjustingSlider) adjustingSlider = false
        else if (messagesOnly) { messagesOnly = false; selected = -1 }
        else close()
    }

    val selectedNotice = notices.getOrNull(selected - 1)
    fun dismissSelected() {
        val target = selectedNotice ?: return
        if (isPanelMessage(target.notification) == messagesOnly) PanelNotifications.dismiss(target)
    }
    fun handlePanelKey(event: KeyEvent): Boolean {
        if (replying != null) return false
        if (event.action != KeyEvent.ACTION_DOWN) return true
        if (adjustingSlider && event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)) return true
        val previous = selected
        val oldBrightness = brightness
        val oldVolume = volume
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> selected = when (selected) {
                PANEL_BRIGHTNESS -> if (lastShortcut == -2) -2 else 0
                PANEL_VOLUME -> -1
                1 -> if (messagesOnly) -1 else lastSlider
                else -> if (selected > 1) selected - 1 else selected
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (selected in -2..0) lastShortcut = selected
                selected = if (messagesOnly && selected in -2..0) { if (notificationRows > 0) 1 else selected } else when (selected) {
                    0, -2 -> PANEL_BRIGHTNESS
                    -1 -> PANEL_VOLUME
                    PANEL_VOLUME, PANEL_BRIGHTNESS -> if (notificationRows > 0) 1 else selected
                    else -> (selected + 1).coerceAtMost(notificationRows)
                }
                if (selected == PANEL_VOLUME || selected == PANEL_BRIGHTNESS) lastSlider = selected
            }
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val step = if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) .05f else -.05f
                when (selected) {
                    in -2..0 -> {
                        val shortcuts = listOf(-2, 0, -1)
                        selected = shortcuts[(shortcuts.indexOf(selected) + if (step > 0) 1 else -1).coerceIn(0, 2)]
                    }
                    PANEL_BRIGHTNESS, PANEL_VOLUME -> if (adjustingSlider) {
                        if (selected == PANEL_BRIGHTNESS) setBrightness(brightness + step)
                        else {
                            val levels = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            setVolume(volume + (if (step > 0) 1f else -1f) / levels)
                        }
                    } else {
                        selected = if (step > 0) PANEL_VOLUME else PANEL_BRIGHTNESS
                        lastSlider = selected
                    }
                }
            }
            KeyEvent.KEYCODE_BUTTON_X -> if (event.repeatCount == 0) dismissSelected() else Unit
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_DPAD_CENTER -> if (event.repeatCount == 0) confirmSelection() else Unit
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE -> back()
            KeyEvent.KEYCODE_BUTTON_START -> Unit
            else -> return false
        }
        if (selected != previous && event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT || brightness != oldBrightness || volume != oldVolume)
            LauncherAudio.playPanelEffect(context, LauncherSound.NAVIGATION)
        return true
    }
    SideEffect {
        controllerInput?.handler = { event -> handlePanelKey(event) }
    }
    DisposableEffect(controllerInput) {
        onDispose { controllerInput?.handler = null }
    }
    val u = designUnit()
    val panelContent: @Composable () -> Unit = {
        Box(
            Modifier.fillMaxSize()
                .controllerKeyInput { event -> handlePanelKey(event.nativeKeyEvent) }
                .then(if (overlay) Modifier.alpha(opacity) else Modifier).controllerEntryFocus()
        ) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = .45f))
                    .launcherClickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null, onClick = { if (replying != null) replying = null else close() })
            )
            AnimatedVisibility(
                visible,
                enter = slideInHorizontally(tween(120)) { -(1360 * u * density).roundToInt() },
                exit = slideOutHorizontally(tween(260)) { -(1360 * u * density).roundToInt() },
            ) {
                LauncherControlPanelDrawing(
                    brightness,
                    volume,
                    selected,
                    feed, messagesOnly, allNotices.orEmpty().any { isPanelMessage(it.notification) },
                    onSelect = { if (it != selected) LauncherAudio.playPanelEffect(context, LauncherSound.NAVIGATION); adjustingSlider = false; selected = it; if (it == PANEL_BRIGHTNESS || it == PANEL_VOLUME) lastSlider = it },
                    onBrightness = ::setBrightness,
                    onVolume = ::setVolume,
                    onActivate = ::activate,
                )
            }
            DesignDeviceMark(Modifier.align(Alignment.BottomStart).offset(x = (827*u).dp), fixedWhite = true)
            DesignStatusBar(Modifier.align(Alignment.TopEnd), lightForeground = true)
            ControllerHints(
                buildList {
                    val notice = notices.getOrNull(selected-1)
                    if (notice != null && isPanelProgress(notice.notification)) {
                        if (panelCancelAction(notice.notification) != null) add("A" to "Cancelar")
                    } else if (notice != null && replyAction(notice.notification) != null) add("A" to "Responder")
                    else if (notice?.notification?.contentIntent != null) add("A" to "Abrir")
                    else if (selected in -2..0 || (selected == 1 && feed == null)) add("A" to "Confirmar")
                    if (selected == PANEL_VOLUME || selected == PANEL_BRIGHTNESS) add("A" to if (adjustingSlider) "Listo" else "Ajustar")
                    if (notice != null) add("X" to "Descartar")
                    add("B" to if (adjustingSlider || messagesOnly) "Atrás" else "Cerrar")
                },
                Modifier.align(Alignment.BottomEnd).padding(16.dp).offset(y = (8 * u).dp),
                onHintClick = {
                    when (it) {
                        "B" -> back()
                        "X" -> dismissSelected()
                        else -> confirmSelection()
                    }
                },
            )
            if (!overlay && !GlobalControlPanelService.isConnected())
                TextButton(
                    modifier =
                        Modifier.align(Alignment.BottomEnd)
                            .padding(end = (48 * u).dp, bottom = (150 * u).dp),
                    onClick = touchAction(LauncherSound.CONFIRM, {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }),
                ) {
                    Text("Activar fuera del launcher", fontSize = (19 * u).designSp())
                }
            replying?.let { replyItem ->
                val dismissEditor = { replying = null }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.28f))
                    .launcherClickable(indication=null, interactionSource=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, onClick=dismissEditor))
                val editor = Modifier.align(Alignment.Center).offset(x = (26*u).dp, y = (-17*u).dp).padding(horizontal = (50*u).dp)
                PanelReplyEditor(replyItem, editor, onClose = dismissEditor)
            }
        }
    }
    if (overlay) panelContent()
    else
        Dialog(
            onDismissRequest = { if (replying != null) replying = null else close() },
            properties =
                DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            ImmersiveDialogChrome(playWindowSound = false, opacity = opacity)
            val view = androidx.compose.ui.platform.LocalView.current
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            DisposableEffect(window) {
                window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                window?.setDimAmount(0f)
                onDispose {}
            }
            val level = adjustedBrightness ?: -1f
            SideEffect {
                if (window != null && window.attributes.screenBrightness != level)
                    window.attributes = window.attributes.apply { screenBrightness = level }
            }
            panelContent()
        }
}

/** Accessibility window keeps the foreground game in place and requires no overlay permission. */
// BLOQUE: SERVICIO SOBRE OTRAS APLICACIONES
class GlobalControlPanelService : android.accessibilityservice.AccessibilityService() {
    private var panel: androidx.compose.ui.platform.ComposeView? = null
    private var owner: PanelOwner? = null
    private val panelInput = ControlPanelInput()
    private var editingReply = false
    private val direction = ControllerDirectionResolver()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val homeGesture = HomeModeGesture(handler, onShort = { if (panel == null) show() },
        onDouble = { sendBroadcast(Intent(HomeModeContract.DOUBLE_PRESS).addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)) })
    private var homeReceiverRegistered = false
    private val homeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                HomeModeContract.OPEN_PANEL -> if (panel == null) show()
                HomeModeContract.CLOSE_PANEL -> hide()
            }
        }
    }
    private val volumeChord = PanelVolumeChord { if (panel == null) show() }

    private val panelShortcutCallback =
        object : android.accessibilityservice.AccessibilityButtonController.AccessibilityButtonCallback() {
            override fun onClicked(controller: android.accessibilityservice.AccessibilityButtonController) {
                android.util.Log.d("GalaxyPanelShortcut", "system shortcut invoked")
                show()
            }
        }

    private fun disconnectHomeGesture() {
        accessibilityButtonController.unregisterAccessibilityButtonCallback(panelShortcutCallback)
        volumeChord.reset()
        homeGesture.reset()
        if (homeReceiverRegistered) { runCatching { unregisterReceiver(homeReceiver) }; homeReceiverRegistered = false }
    }
    private val repeat =
        object : Runnable {
            override fun run() {
                direction.direction?.let {
                    sendDirection(it)
                    handler.postDelayed(this, 110)
                }
            }
        }

    override fun onServiceConnected() {
        accessibilityButtonController.registerAccessibilityButtonCallback(panelShortcutCallback, handler)
        instance = this
        if (!homeReceiverRegistered) {
            androidx.core.content.ContextCompat.registerReceiver(this, homeReceiver,
                android.content.IntentFilter(HomeModeContract.OPEN_PANEL).apply { addAction(HomeModeContract.CLOSE_PANEL) },
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
            homeReceiverRegistered = true
        }
        android.util.Log.d("GalaxyPanelShortcut", "service connected")
        serviceInfo = serviceInfo.apply {
            flags =
                flags or
                    android.accessibilityservice.AccessibilityServiceInfo
                        .FLAG_REQUEST_FILTER_KEY_EVENTS
        }
    }

    private var taskRequest = 0

    // Las acciones se limitan a una tarjeta identificada por el selector de tareas.
    private fun selectRecent(item: RecentLibraryItem): Boolean {
        val pkg = item.packageName ?: item.emulatorPackage ?: return false
        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull() ?: return false
        if (!performGlobalAction(GLOBAL_ACTION_RECENTS)) return false
        val request = ++taskRequest
        val names = setOf(appLabel, item.title).filter { it.isNotBlank() }
        fun attempt(remaining: Int) {
            handler.postDelayed({
                if (request != taskRequest || PanelGameSession.item?.id != item.id) return@postDelayed
                val root = rootInActiveWindow
                val matches = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
                fun visit(node: android.view.accessibility.AccessibilityNodeInfo) {
                    val id = node.viewIdResourceName?.substringAfterLast('/')
                    if (id in setOf("taskView", "task_view", "task", "task_card") &&
                        (node.contentDescription?.toString() in names ||
                            names.any { name -> node.findAccessibilityNodeInfosByText(name).any {
                                it.text?.toString() == name || it.contentDescription?.toString() == name
                            } })) matches.add(node)
                    else for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
                }
                if (root != null && root.packageName != packageName && root.packageName != pkg) visit(root)
                val card = matches.singleOrNull()
                val action = android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK
                if (card != null && card.actionList.any { it.id == action } && card.performAction(action)) return@postDelayed
                if (remaining > 0) attempt(remaining - 1)
                else android.widget.Toast.makeText(this, "Selecciona la tarjeta de $appLabel para continuar.", android.widget.Toast.LENGTH_LONG).show()
            }, 180)
        }
        attempt(5)
        return true
    }

    private var foregroundPackage: String? = null
    private var panelSource: String? = null
    private val overviewHosts by lazy {
        packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.toSet() + "com.android.systemui"
    }
    private var overviewPackage: String? = null
    private var previousCards = emptySet<String>()
    private var previousTotal = -1
    private var dismissedPackage: String? = null
    private var watchedLabel: String? = null
    private var watchedPackage: String? = null
    private val inspectOverview = Runnable { inspectRecentCards() }

    private fun inspectRecentCards(source: android.view.accessibility.AccessibilityNodeInfo? = null, reportedCount: Int = -1) {
        val pkg = overviewPackage ?: return
        val root = source ?: rootInActiveWindow ?: return
        if (root.packageName != pkg) return
        val game = PanelGameSession.item ?: return
        val manager = packageManager
        val gamePackage = game.packageName ?: game.emulatorPackage ?: return
        if (gamePackage != watchedPackage) {
            previousCards = emptySet()
            previousTotal = -1
            watchedLabel = null
            watchedPackage = gamePackage
        }
        val label = watchedLabel ?: runCatching {
            manager.getApplicationLabel(manager.getApplicationInfo(gamePackage, 0)).toString()
        }.getOrNull()?.also { watchedLabel = it } ?: return
        val cards = mutableSetOf<String>()
        var total = -1
        var empty = false
        var listedCards = 0
        var completeList = false
        var taskContainer = false
        fun visit(node: android.view.accessibility.AccessibilityNodeInfo) {
            when (node.viewIdResourceName?.substringAfterLast('/')) {
                "emptyMessageContainer", "empty_state", "no_tasks" -> if (node.isVisibleToUser) empty = true
                "taskView", "task_view", "task_card" -> {
                    listedCards++
                    node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(cards::add)
                    return
                }
            }
            if (node.viewIdResourceName?.endsWith("/taskListContainer") == true ||
                node.className?.toString()?.endsWith("RecyclerView") == true) {
                if (node.viewIdResourceName?.endsWith("/taskListContainer") == true) taskContainer = true
                node.collectionInfo?.let { total = maxOf(total, it.rowCount, it.columnCount) }
                if (node.viewIdResourceName?.endsWith("/taskListContainer") == true)
                    completeList = !node.isScrollable
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
        if (reportedCount >= 0) total = reportedCount
        val removedLastCard = (taskContainer || total == 1) && cards.isEmpty() && previousTotal == 1 && label in previousCards
        val allAccountedFor = listedCards > 0 && listedCards == cards.size &&
            (total == listedCards || (completeList && total < 0))
        if (empty || removedLastCard || (allAccountedFor && label !in cards && game.title !in cards) || (total == 0 && previousTotal > 0 && label in previousCards) || (label in previousCards && label !in cards && total >= 0 && total < previousTotal)) {
            dismissedPackage = gamePackage
            PanelGameSession.item = null
            getSharedPreferences("panel_launch", Context.MODE_PRIVATE).edit().clear().apply()
        }
        // RecyclerView can remove the child before publishing its new item count.
        if (empty || cards.isNotEmpty() && (label in cards && (label !in previousCards || total >= previousTotal) || label !in previousCards || total > previousTotal)) {
            previousCards = cards
            previousTotal = total
        }
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        if (event == null || panel != null) return
        val pkg = event.packageName?.toString() ?: return
        if (event.eventType == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (pkg != overviewPackage && pkg != packageName && pkg != "com.android.systemui" &&
                (event.className?.toString()?.contains("Recents", ignoreCase = true) == true ||
                 rootInActiveWindow?.findAccessibilityNodeInfosByViewId("$pkg:id/taskListContainer")?.isNotEmpty() == true)) {
                overviewPackage = pkg
                watchedLabel = null
                previousCards = emptySet()
                previousTotal = -1
            } else if (pkg != overviewPackage && foregroundPackage != pkg && pkg != packageName && pkg != "com.android.systemui") {
                val last = getSharedPreferences("panel_launch", Context.MODE_PRIVATE).getString("package", null)
                if (pkg == last) dismissedPackage = null
                if (pkg != dismissedPackage && (pkg == last || LauncherItemMetadata.isSystemGame(this, pkg) ||
                    RecentLibraryItems.read(this).any { (it.packageName ?: it.emulatorPackage) == pkg })) {
                    rememberPackage(this, pkg)
                }
            }
            foregroundPackage = pkg

        }
        if (pkg != packageName && pkg in overviewHosts) overviewPackage = pkg
        if (pkg == overviewPackage && PanelGameSession.item != null) {
            val scroll = event.eventType == android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED
            if (scroll && event.className?.toString()?.endsWith("RecyclerView") == true) {
                event.source?.let { inspectRecentCards(it, event.itemCount) }
            }
            if (!handler.hasCallbacks(inspectOverview)) {
                inspectRecentCards()
                handler.postDelayed(inspectOverview, 16)
            }
        }
    }

    override fun onInterrupt() {
        volumeChord.reset()
        homeGesture.reset()
        android.util.Log.d("GalaxyPanelShortcut", "service interrupted")
        hide()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (volumeChord.handle(event)) return true
        if (
            event.keyCode in
                listOf(
                    KeyEvent.KEYCODE_HOME,
                    KeyEvent.KEYCODE_BUTTON_MODE,
                    KeyEvent.KEYCODE_BUTTON_START,
                )
        )
            android.util.Log.d(
                "GalaxyPanelShortcut",
                "key=${event.keyCode} action=${event.action} repeat=${event.repeatCount}",
            )
        if (isHomeModeButton(event)) {
            if (notyOwnsHomeMode(this)) { homeGesture.reset(); return false }
            return homeGesture.handle(event)
        }
        if (panel == null || editingReply) return false
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_START) return true
        if (
            event.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD) ||
                event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == KeyEvent.KEYCODE_BACK
        ) {
            return panelInput.dispatch(event)
        }
        return false
    }

    private fun captureMotion(enabled: Boolean) {
        if (!enabled) {
            handler.removeCallbacks(repeat)
            direction.reset()
        }
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            // Android removes the connection before onUnbind/onDestroy; serviceInfo is then null.
            val info = serviceInfo ?: return
            runCatching {
                info.setMotionEventSources(
                    if (enabled) android.view.InputDevice.SOURCE_JOYSTICK else 0
                )
                serviceInfo = info
            }
                .onFailure {
                    android.util.Log.w(
                        "GalaxyPanelShortcut",
                        "motion routing unavailable during disconnect",
                        it,
                    )
                }
        }
    }

    override fun onMotionEvent(event: android.view.MotionEvent) {
        if (panel == null || !event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) return
        val hx = event.getAxisValue(android.view.MotionEvent.AXIS_HAT_X)
        val hy = event.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y)
        val hat = kotlin.math.max(kotlin.math.abs(hx), kotlin.math.abs(hy)) > .5f
        val previous = direction.direction
        val next =
            direction.resolve(
                if (hat) hx else event.getAxisValue(android.view.MotionEvent.AXIS_X),
                if (hat) hy else event.getAxisValue(android.view.MotionEvent.AXIS_Y),
            )
        if (next != previous) {
            handler.removeCallbacks(repeat)
            if (next != null) {
                sendDirection(next)
                handler.postDelayed(repeat, 320)
            }
        }
    }

    private fun sendDirection(value: ControllerDirection) {
        val code =
            when (value) {
                ControllerDirection.UP -> KeyEvent.KEYCODE_DPAD_UP
                ControllerDirection.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
                ControllerDirection.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                ControllerDirection.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            }
        panelInput.dispatch(KeyEvent(KeyEvent.ACTION_DOWN, code))
        panelInput.dispatch(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    @Suppress("DEPRECATION")
    private fun show() {
        if (panel != null) return
        panelSource = rootInActiveWindow?.packageName?.toString() ?: foregroundPackage
        val lifecycle = PanelOwner()
        val view = androidx.compose.ui.platform.ComposeView(this)
        view.setViewTreeLifecycleOwner(lifecycle)
        view.setViewTreeSavedStateRegistryOwner(lifecycle)
        view.setViewTreeViewModelStoreOwner(lifecycle)
        view.setContent {
            val prefs = remember { getSharedPreferences("launcher_preferences", MODE_PRIVATE) }
            var mode by remember { mutableStateOf(prefs.getString("theme_mode", "system")) }
            val dark =
                when (mode) {
                    "dark" -> true
                    "light" -> false
                    else -> androidx.compose.foundation.isSystemInDarkTheme()
                }
            com.galaxyswitchos.com.ui.theme.GalaxySwitchOSTheme(darkTheme = dark) {
                val accent = prefs.getInt("outline_color_argb", 0)
                CompositionLocalProvider(
                    LocalLauncherOutlineColor provides
                        resolveLauncherAccent(accent, dark)
                ) {
                    if (panelSource == packageName) LauncherBackdropBlur(MainActivity.visibleLauncher.get())
                    ControlPanelWindow(
                        dark,
                        { enabled ->
                            mode = if (enabled) "dark" else "light"
                            prefs.edit { putString("theme_mode", mode) }
                        },
                        { hide() },
                        overlay = true,
                        controllerInput = panelInput,
                        onOverlayBrightness = { level ->
                            (view.layoutParams as? android.view.WindowManager.LayoutParams)?.let { params ->
                                if (panel === view) {
                                    params.screenBrightness = level
                                    getSystemService(android.view.WindowManager::class.java).updateViewLayout(view, params)
                                }
                            }
                        },
                        onEditingChange = { editing ->
                            val params = view.layoutParams as? android.view.WindowManager.LayoutParams
                            if (params != null && panel === view && editing != editingReply) {
                                editingReply = editing
                                params.flags = if (editing) globalControlPanelWindowFlags() and
                                    android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM.inv() else globalControlPanelWindowFlags()
                                params.softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                                getSystemService(android.view.WindowManager::class.java).updateViewLayout(view, params)
                                captureMotion(!editing)
                            }
                        },
                    )
                }
            }
        }
        val params =
            android.view.WindowManager.LayoutParams(
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    globalControlPanelWindowFlags(),
                    android.graphics.PixelFormat.TRANSLUCENT,
                )
                .apply {
                    gravity = android.view.Gravity.TOP or android.view.Gravity.START
                    title = "GalaxySwitchOS Control Panel"
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        layoutInDisplayCutoutMode =
                            android.view.WindowManager.LayoutParams
                                .LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        setFitInsetsTypes(0)
                    } else
                        layoutInDisplayCutoutMode =
                            android.view.WindowManager.LayoutParams
                                .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
        try {
            panel = view
            owner = lifecycle
            keepLauncherSystemBarsHidden(view)
            view.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
                if (focused) keepLauncherSystemBarsHidden(view)
            }
            getSystemService(android.view.WindowManager::class.java).addView(view, params)
            lifecycle.registry.currentState = androidx.lifecycle.Lifecycle.State.RESUMED
            android.util.Log.d("GalaxyPanelShortcut", "panel visible")
            captureMotion(true)
            view.post { keepLauncherSystemBarsHidden(view) }
        } catch (e: Exception) {
            android.util.Log.e("GalaxyPanelShortcut", "panel open failed", e)
            hide()
            android.widget.Toast.makeText(
                    this,
                    "No se pudo abrir el panel de control",
                    android.widget.Toast.LENGTH_SHORT,
                )
                .show()
        }
    }

    private fun hide() {
        if (panel != null) android.util.Log.d("GalaxyPanelShortcut", "panel hidden")
        captureMotion(false)
        panel?.let { view ->
            runCatching {
                getSystemService(android.view.WindowManager::class.java).removeView(view)
            }
            view.disposeComposition()
        }
        panel = null
        editingReply = false
        owner?.let {
            it.registry.currentState = androidx.lifecycle.Lifecycle.State.DESTROYED
            it.viewModelStore.clear()
        }
        owner = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnectHomeGesture()
        hide()
        if (instance === this) {
            instance = null
            PanelGameSession.item = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnectHomeGesture()
        hide()
        if (instance === this) {
            instance = null
            PanelGameSession.item = null
        }
        super.onDestroy()
    }

    companion object {
        private var instance: GlobalControlPanelService? = null

        internal fun selectGame(item: RecentLibraryItem) = instance?.selectRecent(item) == true

        fun recents() = instance?.performGlobalAction(GLOBAL_ACTION_RECENTS) == true

        fun rememberGame(context: Context, overlay: Boolean) {
            if (instance == null) {
                PanelGameSession.item = null
                return
            }
            val recorded = context.getSharedPreferences("panel_launch", Context.MODE_PRIVATE)
            val externalLaunch = context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
                .getBoolean("return_home_after_external", false)
            if (!overlay && !externalLaunch) return
            val source = if (overlay) instance?.panelSource else null
            if (source == context.packageName && !externalLaunch) return
            val pkg = source?.takeUnless { it == context.packageName || it == "android" || it == "com.android.systemui" }
                ?: recorded.getString("package", null) ?: return
            rememberPackage(context, pkg)
        }

        private fun rememberPackage(context: Context, pkg: String) {
            val recorded = context.getSharedPreferences("panel_launch", Context.MODE_PRIVATE)
            val recent = RecentLibraryItems.read(context)
            val launchedHere = recorded.getString("package", null) == pkg
            val id = recorded.getString("id", null).takeIf { launchedHere }
            val saved = recent.firstOrNull { it.id == id } ?: recent.firstOrNull { (it.packageName ?: it.emulatorPackage) == pkg }
            val item = if (saved != null) {
                if (saved.romUri != null) saved.copy(emulatorPackage = pkg) else saved
            } else {
                val info = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: return
                val title = recorded.getString("title", null).takeIf { launchedHere } ?: info.loadLabel(context.packageManager).toString()
                RecentLibraryItem(id ?: "app:$pkg", title, packageName = pkg)
            }

            if (item.romUri != null || isRecentGame(context, item)) {
                PanelGameSession.item = item
            } else if (PanelGameSession.item?.id == item.id) {
                PanelGameSession.item = null
            }
        }

        fun lockScreen(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        fun powerDialog(): Boolean =
            instance?.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) == true

        fun isConnected() = instance != null

        fun open(): Boolean {
            val service = instance ?: return false
            service.show()
            return true
        }
    }
}

// BLOQUE: CICLO DE VIDA DEL PANEL EXTERNO
internal class PanelOwner :
    androidx.lifecycle.LifecycleOwner,
    androidx.savedstate.SavedStateRegistryOwner,
    androidx.lifecycle.ViewModelStoreOwner {
    val registry = androidx.lifecycle.LifecycleRegistry(this)
    private val savedState = androidx.savedstate.SavedStateRegistryController.create(this)
    override val lifecycle: androidx.lifecycle.Lifecycle
        get() = registry

    override val savedStateRegistry: androidx.savedstate.SavedStateRegistry
        get() = savedState.savedStateRegistry

    override val viewModelStore = androidx.lifecycle.ViewModelStore()

    init {
        savedState.performAttach()
        savedState.performRestore(null)
        registry.currentState = androidx.lifecycle.Lifecycle.State.CREATED
    }
}

internal const val PANEL_PROFILE_NAME = "panel_profile_name"
private const val PANEL_HOME = -2
private const val PANEL_BRIGHTNESS = -3
private const val PANEL_VOLUME = -4

// BLOQUE: DISTRIBUCIÓN VISUAL Y CONTROLES
@Composable
private fun LauncherControlPanelDrawing(
    brightness: Float, volume: Float, selected: Int,
    feed: List<android.service.notification.StatusBarNotification>?, messagesOnly: Boolean, hasMessages: Boolean,
    onSelect: (Int) -> Unit, onBrightness: (Float) -> Unit,
    onVolume: (Float) -> Unit, onActivate: (Int) -> Unit,
) {
    val u = designUnit()
    val scheme = MaterialTheme.colorScheme
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val bottom = 1 + (feed?.size ?: 1)
    LaunchedEffect(selected, bottom, messagesOnly) {
        if (!feed.isNullOrEmpty() && selected in 1 until bottom) {
            if (selected == 1) list.scrollToItem(0, 0) else list.revealListItem(selected-1)
        }
    }
    fun Modifier.selection(index: Int, accent: Color) =
        controllerState("control-panel-selection-$index", selected == index)
            .designCategorySelection(false, accent, focused = selected == index, fitRowWidth = true)
    val accent = LocalLauncherOutlineColor.current
    val context = LocalContext.current
    val portrait by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, context) {
        val uri = context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE).getString("profile_image_uri", null)
        value = uri?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            LauncherItemMetadata.loadArtworkUri(context, it.toUri())
        } }
    }
    val profileName = remember(context) {
        context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE).getString(PANEL_PROFILE_NAME, "Jugador")
    }
    val online by produceState(false, context) {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        while (true) {
            value = manager.getNetworkCapabilities(manager.activeNetwork)
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            delay(2000)
        }
    }
    val circle = androidx.compose.foundation.shape.CircleShape
    Surface(Modifier.padding((28*u).dp).width((792*u).dp).fillMaxHeight(),
        shape = RoundedCornerShape((24*u).dp), color = if (panelDark()) scheme.background else scheme.surface) {
        Column {
            Row(Modifier.fillMaxWidth().height((128*u).dp).launcherPanelShadow().background(Color(0xFF4B576C)).padding(horizontal = (28*u).dp),
                horizontalArrangement = Arrangement.spacedBy((16*u).dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size((86*u).dp).launcherAvatarShadow().background(scheme.surface,circle), contentAlignment = Alignment.Center) {
                    val photo = portrait
                    if (photo != null) Image(photo, "Perfil", Modifier.size((72*u).dp).clip(circle),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else ProfileGlyph(scheme.onSurface, Modifier.size((52*u).dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(profileName.orEmpty(), fontSize = (30*u).designSp(), lineHeight = (34*u).designSp(), fontWeight = FontWeight.Bold, color = Color.White,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(if (online) "● En línea" else "○ Sin conexión", color = if (online) Color(0xFF71DAA3) else Color.White,
                        fontSize = (23*u).designSp(), lineHeight = (26*u).designSp(), maxLines = 1)
                }
                PanelShortcut("Inicio", -2, selected == -2, accent, { onActivate(-2) }) {
                    Image(androidx.compose.ui.res.painterResource(R.drawable.ic_panel_home), null, Modifier.size((46*u).dp))
                }
                PanelWifiButton(selected == 0, accent) { onActivate(0) }
                PanelShortcut("Mensajes de amigos", -1, selected == -1, accent, { onActivate(-1) }, hasNotice = hasMessages) {
                    Icon(androidx.compose.ui.res.painterResource(R.drawable.panel_messages), null, Modifier.size((42*u).dp), tint = scheme.onSurface)
                }
                Box(Modifier.size((72*u).dp).background(panelShortcutColor(),circle),
                    contentAlignment = Alignment.Center) {
                    Icon(androidx.compose.ui.res.painterResource(R.drawable.panel_search), "Buscar", Modifier.size((42*u).dp), tint = scheme.onSurfaceVariant)
                }
            }
            Column(Modifier.fillMaxSize().padding(horizontal = (44*u).dp, vertical = (40*u).dp),
                verticalArrangement = Arrangement.spacedBy((20*u).dp)) {
                if (!messagesOnly) Row(horizontalArrangement = Arrangement.spacedBy((26*u).dp)) {
                    fun Modifier.slider(index: Int) = weight(1f).height((80*u).dp)
                        .controllerState("control-panel-selection-$index", selected == index)
                    SettingsSoundSlider(brightness, { onSelect(PANEL_BRIGHTNESS); onBrightness(it) },
                        Modifier.slider(PANEL_BRIGHTNESS), "Brillo", brightness = true, panelFocused = selected == PANEL_BRIGHTNESS)
                    SettingsSoundSlider(volume, { onSelect(PANEL_VOLUME); onVolume(it) },
                        Modifier.slider(PANEL_VOLUME), "Volumen", panelFocused = selected == PANEL_VOLUME)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((14*u).dp)) {
                    Box(Modifier.size((6*u).dp,(38*u).dp).background(
                        Brush.verticalGradient(listOf(Color(0xFFC30B15), Color(0xFF1762C1))), circle))
                    Text(if (messagesOnly) "Mensajes de amigos" else "Notificaciones", fontSize=(30*u).designSp(), lineHeight=(38*u).designSp(), fontWeight = FontWeight.Bold)
                    val count = feed?.size ?: 0
                    if (count > 0) Text(when { count > 10 -> "+10 nuevos"; count == 1 -> "1 nuevo"; else -> "$count nuevos" },
                        Modifier.background(Color(0xFFC80C20), circle).padding(horizontal = (9*u).dp),
                        color = Color.White, fontWeight = FontWeight.Bold, fontSize = (18*u).designSp(), lineHeight = (25*u).designSp())
                }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (feed == null) Text("Permitir acceso a notificaciones", Modifier.fillMaxWidth()
                    .selection(1,accent).launcherClickable { onActivate(1) }.padding((16*u).dp))
                else if (feed.isEmpty()) Text(if (messagesOnly) "Sin mensajes" else "Sin notificaciones", Modifier.align(Alignment.Center), fontSize = (24*u).designSp(), color = scheme.onSurfaceVariant)
                else androidx.compose.foundation.lazy.LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy((14*u).dp)) {
                    items(feed.size, key = { feed[it].key }) { pos ->
                        val item = feed[pos]
                        NotificationPanelCard(item, selected == pos+1, accent, onSelect = { onSelect(pos+1) },
                            onOpen = { onActivate(pos+1) }, modifier = Modifier
                                .controllerState("control-panel-selection-${pos+1}", selected == pos+1))

                    }
                }
            }
            }
        }
    }
}

/**
 * Short release locks; holding for 650 ms opens power controls without a second action on release.
 */
// BLOQUE: BLOQUEO Y MENÚ DE ENCENDIDO
internal class SleepButtonPress(private val onShort: () -> Unit, private val onLong: () -> Unit) {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    var active = false
        private set

    private var longTriggered = false
    private val hold = Runnable {
        if (active) {
            longTriggered = true
            onLong()
        }
    }

    fun handleKey(event: KeyEvent): Boolean {
        if (
            event.keyCode !in
                setOf(
                    KeyEvent.KEYCODE_BUTTON_A,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_DPAD_CENTER,
                )
        )
            return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> begin()
            KeyEvent.ACTION_UP -> if (event.isCanceled) cancel() else end()
        }
        return true
    }

    fun begin() {
        if (active) return
        active = true
        longTriggered = false
        handler.postDelayed(hold, 650)
    }

    fun end() {
        if (!active) return
        val short = !longTriggered
        cancel()
        if (short) onShort()
    }

    fun cancel() {
        handler.removeCallbacks(hold)
        active = false
        longTriggered = false
    }
}

internal fun lockLauncherDevice(context: Context) {
    LauncherAudio.play(context, LauncherSound.LOCK)
    if (GlobalControlPanelService.lockScreen()) return
    android.widget.Toast.makeText(
            context,
            "Activa Panel de control GalaxySwitchOS en Accesibilidad para bloquear la pantalla",
            android.widget.Toast.LENGTH_LONG,
        )
        .show()
    context.startActivity(
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
internal fun SleepPowerMenu(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableIntStateOf(0) }
    val labels = listOf("Bloquear", "Reiniciar", "Apagar", "Emergencia")
    fun execute(index: Int) {
        onDismiss()
        when (index) {
            0 -> lockLauncherDevice(context)
            1,
            2 ->
                if (!GlobalControlPanelService.powerDialog()) {
                    android.widget.Toast.makeText(
                            context,
                            "Activa Panel de control GalaxySwitchOS en Accesibilidad para abrir el menú de energía del dispositivo",
                            android.widget.Toast.LENGTH_LONG,
                        )
                        .show()
                    context.startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            3 ->
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
        }
    }
    LauncherPrompt(
        onDismissRequest = onDismiss,
        modifier =
            Modifier.controllerKeyInput {
                    if (it.type != KeyEventType.KeyDown) false
                    else
                        when (it.key) {
                            Key.DirectionUp -> {
                                selected = (selected - 1).coerceAtLeast(0)
                                true
                            }
                            Key.DirectionDown -> {
                                selected = (selected + 1).coerceAtMost(3)
                                true
                            }
                            Key.ButtonA,
                            Key.Enter,
                            Key.DirectionCenter -> {
                                execute(selected)
                                true
                            }
                            Key.ButtonB,
                            Key.Back,
                            Key.Escape -> {
                                onDismiss()
                                true
                            }
                            else -> false
                        }
                }
                .controllerEntryFocus(),
        title = {
            ImmersiveDialogChrome()
            Text("Menú de energía")
        },
        text = {
            Column {
                labels.forEachIndexed { index, label ->
                    TextButton(
                        onClick = touchAction(LauncherSound.CONFIRM, { execute(index) }),
                        modifier =
                            Modifier.fillMaxWidth()
                                .launcherFocusBorder(index == selected, LocalLauncherOutlineColor.current, launcherActionRadius()),
                        shape = launcherActionShape(),
                    ) {
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {
            ControllerHints(
                listOf("A" to "Ejecutar", "B" to "Cerrar"),
                onHintClick = { if (it == "A") execute(selected) else onDismiss() },
            )
        },
    )
}
