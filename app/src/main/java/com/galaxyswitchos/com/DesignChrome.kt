package com.galaxyswitchos.com

import androidx.compose.ui.draw.drawWithContent
import android.content.Intent
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

// region ELEMENTOS VISUALES COMPARTIDOS
/** Coordinates from the user's 2400 × 1080 designs. */
// BLOQUE: ESCALA DEL DISEÑO Y VENTANAS INMERSIVAS
@Composable
internal fun designUnit(): Float {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val windowSize = LocalWindowInfo.current.containerSize
    val pixels =
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            context
                .getSystemService(android.view.WindowManager::class.java)
                .currentWindowMetrics
                .bounds
                .height()
        } else LocalResources.current.displayMetrics.heightPixels
    return if (pixels > 0) pixels / density / 1080f else windowSize.height / density / 1080f
}

@Composable
internal fun Float.designSp() =
    with(androidx.compose.ui.platform.LocalDensity.current) { this@designSp.dp.toSp() }

@Suppress(
    "DEPRECATION"
) // Compatibility flag prevents a visible frame before insets control takes focus.
private val backdropUsers = java.util.WeakHashMap<android.view.View, Int>()

@Composable
internal fun LauncherBackdropBlur(activity: android.app.Activity?) {
    val view = activity?.findViewById<android.view.View>(android.R.id.content)
    DisposableEffect(view) {
        if (view != null && android.os.Build.VERSION.SDK_INT >= 31) {
            val radius = 12f * view.resources.displayMetrics.density
            backdropUsers[view] = (backdropUsers[view] ?: 0) + 1
            view.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(radius, radius, android.graphics.Shader.TileMode.CLAMP))
        }
        onDispose {
            if (view != null && android.os.Build.VERSION.SDK_INT >= 31) {
                val remaining = (backdropUsers[view] ?: 1) - 1
                if (remaining == 0) {
                    backdropUsers.remove(view)
                    view.setRenderEffect(null)
                } else backdropUsers[view] = remaining
            }
        }
    }
}

@Composable
internal fun ImmersiveDialogChrome(
    playWindowSound: Boolean = true,
    opacity: Float = LocalTemporaryLauncherOpacity.current,
) {
    LauncherBackdropBlur(androidx.activity.compose.LocalActivity.current as? MainActivity)
    val soundContext = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(playWindowSound) {
        if (playWindowSound) LauncherAudio.play(soundContext, LauncherSound.WINDOW)
    }
    val view = androidx.compose.ui.platform.LocalView.current
    val dialogWindow = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
    DisposableEffect(dialogWindow) {
        val navigation = dialogWindow?.let { attachControllerNavigation(it) }
        val decor = dialogWindow?.decorView
        fun hideBars() {
            if (dialogWindow != null && decor != null)
                androidx.core.view.WindowInsetsControllerCompat(dialogWindow, decor).apply {
                    systemBarsBehavior =
                        androidx.core.view.WindowInsetsControllerCompat
                            .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                }
        }
        val focusListener =
            android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                if (focused) hideBars()
            }
        decor?.viewTreeObserver?.addOnWindowFocusChangeListener(focusListener)
        var keyboardVisible = false
        val layoutListener =
            android.view.ViewTreeObserver.OnGlobalLayoutListener {
                val keyboardNow =
                    decor?.let {
                        androidx.core.view.ViewCompat.getRootWindowInsets(it)
                            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
                    } == true
                if (keyboardNow != keyboardVisible) {
                    keyboardVisible = keyboardNow
                    hideBars()
                }
            }
        decor?.viewTreeObserver?.addOnGlobalLayoutListener(layoutListener)
        onDispose {
            navigation?.detach()
            decor
                ?.viewTreeObserver
                ?.takeIf { it.isAlive }
                ?.apply {
                    removeOnWindowFocusChangeListener(focusListener)
                    removeOnGlobalLayoutListener(layoutListener)
                }
        }
    }
    SideEffect {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        if (window != null) {
            if (window.attributes.alpha != opacity) {
                window.attributes = window.attributes.apply { alpha = opacity }
            }
            // Keep the status bar hidden before a dialog receives controller/IME focus.
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
            if (window.attributes.windowAnimations != R.style.LauncherWindowMotion)
                window.setWindowAnimations(R.style.LauncherWindowMotion)
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
            androidx.core.view.WindowInsetsControllerCompat(window, view).apply {
                hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    androidx.core.view.WindowInsetsControllerCompat
                        .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }
}

// BLOQUE: ESTADOS: HORA, AUDIO, WI-FI Y BATERÍA
internal fun readBatteryPercentage(context: android.content.Context): Int {
    val state = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = state?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = state?.getIntExtra(BatteryManager.EXTRA_SCALE, 0) ?: 0
    if (level >= 0 && scale > 0) return (level * 100 / scale).coerceIn(0, 100)
    return context
        .getSystemService(BatteryManager::class.java)
        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        .coerceIn(0, 100)
}

internal fun readBatteryCharging(context: android.content.Context): Boolean {
    val state =
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
    return state.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ||
        state.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
}

private fun hasHeadphoneOutput(context: android.content.Context): Boolean {
    val audio = context.getSystemService(android.media.AudioManager::class.java) ?: return false
    return audio.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { device ->
        when (device.type) {
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            android.media.AudioDeviceInfo.TYPE_BLE_HEADSET -> true
            else -> false
        }
    }
}

@Composable
internal fun DesignStatusBar(
    modifier: Modifier = Modifier,
    lightForeground: Boolean = false,
    inset: Boolean = true,
) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var battery by remember(context) { mutableIntStateOf(readBatteryPercentage(context)) }
    var charging by remember(context) { mutableStateOf(readBatteryCharging(context)) }
    var wifiLevel by remember(context) { mutableIntStateOf(readWifiStatusLevel(context)) }
    var headphones by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        while (true) {
            now = System.currentTimeMillis()
            battery = readBatteryPercentage(context)
            charging = readBatteryCharging(context)
            headphones = hasHeadphoneOutput(context)
            wifiLevel = readWifiStatusLevel(context)
            delay(1.seconds)
        }
    }

    // Posición del conjunto; las medidas individuales están en sus bloques de abajo.
    val statusX = 0f
    val statusY = 2f
    val u = designUnit()
    val foreground = if (lightForeground) Color.White else MaterialTheme.colorScheme.onBackground
    val time =
        remember(now / 60000) {
            SimpleDateFormat("h:mm a", Locale.forLanguageTag("es-EC")).format(Date(now))
        }
    Row(
        modifier
            .absoluteOffset(x = (statusX * u).dp, y = (statusY * u).dp)
            .padding(end = (if (inset) 86 * u else 0f).dp, top = (if (inset) 80 * u else 0f).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((24 * u).dp),
    ) {
        if (headphones) StatusHeadphones(foreground)
        StatusClock(time, foreground)
        StatusWifi(wifiLevel)
        StatusBattery(battery, charging)
        StatusPercentage(battery, foreground)
    }
}

// BLOQUE: AUDÍFONOS — MEDIDAS Y DIBUJO
@Composable
private fun StatusHeadphones(foreground: Color) {
    val u = designUnit()
    val backdropInk = LocalLauncherBackdropInk.current
    var headphoneBounds by remember { mutableStateOf(Rect.Zero) }
    val ink = backdropInk?.invoke(headphoneBounds) ?: foreground
    Canvas(
        Modifier.size((50 * u).dp)
            .onGloballyPositioned { headphoneBounds = it.boundsInRoot() }
            .semantics { contentDescription = "Audífonos conectados" }
    ) {
        val stroke = size.width * .09f
        drawArc(
            ink,
            180f,
            180f,
            false,
            Offset(size.width * .15f, size.height * .14f),
            androidx.compose.ui.geometry.Size(size.width * .70f, size.height * .70f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
        )
        val earSize = androidx.compose.ui.geometry.Size(size.width * .18f, size.height * .32f)
        val rounding = androidx.compose.ui.geometry.CornerRadius(stroke / 2)
        drawRoundRect(ink, Offset(size.width * .10f, size.height * .49f), earSize, rounding)
        drawRoundRect(ink, Offset(size.width * .72f, size.height * .49f), earSize, rounding)
    }
}

// BLOQUE: HORA — POSICIÓN, TAMAÑO Y TEXTO
@Composable
private fun StatusClock(time: String, foreground: Color) {
    val timeSize = 42f
    val timeX = 2f
    val timeY = 0f
    val u = designUnit()
    val backdropInk = LocalLauncherBackdropInk.current
    var timeBounds by remember { mutableStateOf(Rect.Zero) }
    val timeColor = backdropInk?.invoke(timeBounds) ?: foreground
    Text(
        time,
        fontSize = (timeSize * u).designSp(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        color = timeColor,
        modifier =
            Modifier.absoluteOffset(x = (timeX * u).dp, y = (timeY * u).dp).onGloballyPositioned {
                timeBounds = it.boundsInRoot()
            },
    )
}

// Indicadores dibujados exclusivamente por los recursos XML de res/drawable.
@Composable
private fun StatusWifi(level: Int) {
    val u = designUnit()
    val resource = when (level) {
        0 -> R.drawable.ic_status_wifi_0
        1 -> R.drawable.ic_status_wifi_1
        2 -> R.drawable.ic_status_wifi_2
        3 -> R.drawable.ic_status_wifi_3
        else -> R.drawable.ic_status_wifi
    }
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(resource),
        contentDescription = if (level > 0) "Wi-Fi: señal $level de 4" else "Sin Wi-Fi",
        modifier = Modifier.absoluteOffset(x = (-6 * u).dp).size((48.26f * u).dp),
    )
}

@Composable
private fun StatusBattery(battery: Int, charging: Boolean) {
    val u = designUnit()
    val frame = androidx.compose.ui.res.painterResource(R.drawable.ic_status_battery_frame)
    val fill = androidx.compose.ui.res.painterResource(R.drawable.ic_status_battery_fill)
    val bolt = androidx.compose.ui.res.painterResource(R.drawable.ic_status_battery_charging)
    Canvas(Modifier.size((67 * u).dp, (36.76f * u).dp).semantics {
        contentDescription = "Batería: $battery%" + if (charging) ", cargando" else ""
    }) {
        with(frame) { draw(size) }
        clipRect(
            right = size.width * (217f + 1648f * battery.coerceIn(0, 100) / 100f) / 2182f
        ) { with(fill) { draw(size) } }
        if (charging) with(bolt) { draw(size) }
    }
}

// BLOQUE: PORCENTAJE — POSICIÓN, TAMAÑO Y TEXTO
@Composable
private fun StatusPercentage(battery: Int, foreground: Color) {
    val percentSize = 43f
    val percentX = 0f
    val percentY = 0f
    val u = designUnit()
    val backdropInk = LocalLauncherBackdropInk.current
    var batteryBounds by remember { mutableStateOf(Rect.Zero) }
    val batteryColor = backdropInk?.invoke(batteryBounds) ?: foreground
    Text(
        "$battery%",
        fontSize = (percentSize * u).designSp(),
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        color = batteryColor,
        modifier =
            Modifier.absoluteOffset(x = (percentX * u).dp, y = (percentY * u).dp)
                .onGloballyPositioned { batteryBounds = it.boundsInRoot() },
    )
}

// BLOQUE: DETECCIÓN DE MANDO E ICONO DE CONSOLA
internal fun isControllerInput(sources: Int, virtual: Boolean): Boolean =
    !virtual &&
        ((sources and android.view.InputDevice.SOURCE_GAMEPAD) ==
            android.view.InputDevice.SOURCE_GAMEPAD ||
            (sources and android.view.InputDevice.SOURCE_JOYSTICK) ==
                android.view.InputDevice.SOURCE_JOYSTICK)

@Composable
internal fun rememberControllerConnected(): Boolean {
    val context = LocalContext.current
    val input =
        remember(context) {
            context.getSystemService(android.hardware.input.InputManager::class.java)
        }
    fun connected() =
        input.inputDeviceIds.any { id ->
            input.getInputDevice(id)?.let { isControllerInput(it.sources, it.isVirtual) } == true
        }
    var value by remember(input) { mutableStateOf(connected()) }
    DisposableEffect(input) {
        val listener =
            object : android.hardware.input.InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) {
                    value = connected()
                }

                override fun onInputDeviceRemoved(deviceId: Int) {
                    value = connected()
                }

                override fun onInputDeviceChanged(deviceId: Int) {
                    value = connected()
                }
            }
        input.registerInputDeviceListener(
            listener,
            android.os.Handler(android.os.Looper.getMainLooper()),
        )
        value = connected()
        onDispose { input.unregisterInputDeviceListener(listener) }
    }
    return value
}

@Composable
internal fun DesignDeviceMark(modifier: Modifier = Modifier, fixedWhite: Boolean = false) {
    val u = designUnit()
    val color = if (fixedWhite) Color.White else MaterialTheme.colorScheme.onBackground
    val connected = rememberControllerConnected()
    val attachment by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (connected) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(if (connected) 320 else 240),
        label = "Acoplar mando",
    )
    DeviceGlyph(
        modifier.padding(start = (41 * u).dp, bottom = (34 * u).dp)
            .size((160 * u).dp, (68 * u).dp),
        color, if (connected) "Mando conectado" else "Sin mando conectado",
    ) { attachment }
}

@Composable
internal fun DeviceGlyph(modifier: Modifier, color: Color, description: String, attachment: () -> Float) {
    val sides = androidx.compose.ui.res.painterResource(R.drawable.device_controller_sides)
    val tint = ColorFilter.tint(color)
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(R.drawable.device_without_controller),
        contentDescription = description,
        colorFilter = tint,
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = modifier.drawWithContent {
            drawContent()
            val progress = attachment()
            if (progress > 0f) {
                val scale = minOf(size.width / 160f, size.height / 68f)
                val height = 68f * scale
                val width = 160f * scale * 3473f / 3217f
                translate((size.width - width) / 2f, (size.height - height) / 2f - height * .55f * (1f - progress)) {
                    with(sides) { draw(Size(width, height), alpha = progress, colorFilter = tint) }
                }
            }
        },
    )
}

// BLOQUE: INDICADOR: POSICIÓN, MEDIDAS, RELLENO Y CONTORNO
internal fun Modifier.designCategorySelection(
    marked: Boolean,
    color: Color,
    focused: Boolean = marked,
    fitRowWidth: Boolean = false,
    constrainToRow: Boolean = true,
    outsideOutline: Boolean = false,
): Modifier = drawBehind {
    val indicatorX = 0.3.dp
    val indicatorY = -1.dp
    // 0.dp toma la medida de la fila; un valor positivo fija la medida exterior.
    val indicatorWidth = 170.dp
    val indicatorHeight = 0.dp
    val outlineThickness = LauncherFocusStroke
    val innerGap = LauncherFocusGap
    val innerRadius = 2.dp

    if (marked || focused) {
        val availableWidth = size.width
        val availableHeight = size.height
        val width =
            if (!fitRowWidth && indicatorWidth > 0.dp) {
                if (constrainToRow) indicatorWidth.toPx().coerceAtMost(availableWidth)
                else indicatorWidth.toPx()
            } else availableWidth
        val height =
            if (indicatorHeight > 0.dp) {
                if (constrainToRow) indicatorHeight.toPx().coerceAtMost(availableHeight)
                else indicatorHeight.toPx()
            } else availableHeight
        val stroke = outlineThickness.toPx().coerceIn(0f, minOf(width, height))
        val inset = stroke + innerGap.toPx().coerceAtLeast(0f)
        // The outline follows the same corner center as the inset fill.
        val outlineRadius = innerRadius.toPx() + inset - stroke / 2f
        val left = (availableWidth - width) / 2f + indicatorX.toPx()
        val top = (availableHeight - height) / 2f + indicatorY.toPx()
        translate(
            left = if (constrainToRow) left.coerceIn(0f, availableWidth - width) else left,
            top = if (constrainToRow) top.coerceIn(0f, availableHeight - height) else top,
        ) {
            if (marked && width > 2 * inset && height > 2 * inset) {
                drawRoundRect(
                    Brush.horizontalGradient(
                        launcherAccentColors(color),
                        startX = inset,
                        endX = width - inset,
                    ),
                    Offset(inset, inset),
                    Size(width - 2 * inset, height - 2 * inset),
                    CornerRadius(innerRadius.toPx()),
                )
                drawRoundRect(
                    selectedAccentInk(color),
                    Offset(inset + 6.dp.toPx(), height * .25f),
                    Size(3.dp.toPx(), height * .5f),
                    CornerRadius(3.dp.toPx()),
                )
            }
            if (focused && stroke > 0f) {
                val outlineInset = if (outsideOutline) -stroke / 2f - LauncherFocusGap.toPx() else stroke / 2f
                drawLauncherOutline(
                    color,
                    Offset(outlineInset, outlineInset),
                    Size(width - 2 * outlineInset, height - 2 * outlineInset),
                    CornerRadius(outlineRadius + if (outsideOutline) -outlineInset else 0f),
                    stroke,
                )
            }
        }
    }
}

// BLOQUE: DESPLAZAMIENTO Y HERRAMIENTAS
@Composable
internal fun DesignScrollRail(
    fraction: Float,
    visibleFraction: Float,
    modifier: Modifier = Modifier,
) {
    if (!visibleFraction.isFinite() || visibleFraction <= 0f || visibleFraction >= 1f) return
    val accent = LocalLauncherOutlineColor.current
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = .09f)
    Canvas(modifier) {
        drawRoundRect(track, cornerRadius = CornerRadius(size.width / 2))
        val h = (size.height * visibleFraction.coerceIn(.12f, 1f)).coerceAtMost(size.height)
        val top = (size.height - h) * fraction.coerceIn(0f, 1f)
        drawRoundRect(
            Brush.verticalGradient(launcherAccentColors(accent), startY = top, endY = top + h),
            Offset(0f, top),
            Size(size.width, h),
            CornerRadius(size.width / 2),
        )
    }
}

@Composable
internal fun LibraryToolButton(
    kind: Int,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val u = designUnit()
    val ink = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    Canvas(
        modifier
            .size((104 * u).dp)
            .background(surface, CircleShape)
            .semantics { contentDescription = description }
            .focusProperties { canFocus = false }
            .launcherClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
    ) {
        val w = size.width
        val stroke = Stroke(w * .032f)
        when (kind) {
            0 -> {
                val path =
                    Path().apply {
                        moveTo(w * .27f, w * .34f)
                        lineTo(w * .73f, w * .34f)
                        lineTo(w * .55f, w * .55f)
                        lineTo(w * .55f, w * .76f)
                        lineTo(w * .44f, w * .69f)
                        lineTo(w * .44f, w * .55f)
                        close()
                    }
                drawPath(path, ink, style = stroke)
            }
            1 -> {
                drawLine(ink, Offset(w * .37f, w * .28f), Offset(w * .37f, w * .74f), stroke.width)
                drawLine(ink, Offset(w * .25f, w * .61f), Offset(w * .37f, w * .74f), stroke.width)
                drawLine(ink, Offset(w * .49f, w * .61f), Offset(w * .37f, w * .74f), stroke.width)
                drawLine(ink, Offset(w * .64f, w * .28f), Offset(w * .64f, w * .74f), stroke.width)
                drawLine(ink, Offset(w * .52f, w * .41f), Offset(w * .64f, w * .28f), stroke.width)
                drawLine(ink, Offset(w * .76f, w * .41f), Offset(w * .64f, w * .28f), stroke.width)
            }
        }
    }
}

// BLOQUE: COLORES, CONTRASTE Y TRANSPARENCIA
internal val LocalLauncherOutlineColor = staticCompositionLocalOf { Color.Unspecified }

// Temporary visual adjustment mode; remove with its Appearance setting when the design is final.
internal val LocalTemporaryLauncherOpacity = staticCompositionLocalOf { 1f }
internal const val TEMPORARY_TRANSPARENCY_KEY = "temporary_launcher_transparency"

internal fun temporaryLauncherOpacity(enabled: Boolean) = if (enabled) 0.65f else 1f

internal val DefaultLauncherAccent = Color(0xFF1668D9)

// Colores de A, B y Y originales; el azul, cian y morado conservan su propia familia.
// The palette key retains the normal blue ink wherever a single text color is used.
internal val PanelSpectrumAccent = Color(0xFE1668D9)
internal val panelSpectrum = listOf(
    Color(0xFF8484FF), Color(0xFFF5A4BD), Color(0xFF327DFD), Color(0xFF85E7F6), Color(0xFF8484FF)
)

internal fun resolveLauncherAccent(argb: Int, dark: Boolean): Color = when (argb) {
    0, 0xFF1683FF.toInt() -> DefaultLauncherAccent
    0xFFFFFFFF.toInt(), 0xFF000000.toInt() -> if (dark) Color.White else Color.Black
    else -> Color(argb)
}

private val outlineAngle = androidx.compose.runtime.mutableFloatStateOf(0f)

@Composable
internal fun LauncherOutlineClock() {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) androidx.compose.runtime.withFrameNanos { time ->
            outlineAngle.floatValue = (time % 6_000_000_000L) / 6_000_000_000f * 360f
        }
    }
}

// Each draw positions the same cyclic palette in the local coordinates of its outline.
private class OutlineSweep(color: Color, second: Color? = null) {
    private val shader: android.graphics.SweepGradient
    private val transform = android.graphics.Matrix()
    val brush: androidx.compose.ui.graphics.ShaderBrush

    init {
        val palette = when {
            second != null -> listOf(color, second, color)
            color == PanelSpectrumAccent -> panelSpectrum
            isMonochromeAccent(color) -> {
                val highlight = lerp(color, blackOrWhiteInk(color), .60f)
                listOf(color, highlight, color)
            }
            else -> {
                val shadow = lerp(color, Color.Black, .39f)
                val glint = lerp(color, Color.White, .64f)
                listOf(shadow, color, glint, color, shadow)
            }
        }
        // Ease into and out of each tone, including the join at one full turn.
        val steps = 8
        val samples = IntArray((palette.size - 1) * steps + 1) { index ->
            val segment = (index / steps).coerceAtMost(palette.lastIndex - 1)
            val t = (index - segment * steps).toFloat() / steps
            lerp(palette[segment], palette[segment + 1], t * t * (3f - 2f * t)).toArgb()
        }
        shader = android.graphics.SweepGradient(0f, 0f, samples, null)
        brush = androidx.compose.ui.graphics.ShaderBrush(shader)
    }

    fun position(origin: Offset, bounds: Size, angle: Float) {
        transform.setRotate(angle)
        transform.postScale(bounds.width.coerceAtLeast(1f), bounds.height.coerceAtLeast(1f))
        transform.postTranslate(origin.x + bounds.width / 2, origin.y + bounds.height / 2)
        shader.setLocalMatrix(transform)
    }
}

private val outlineSweeps = android.util.LruCache<Color, OutlineSweep>(24)

private val bicolorSweeps = android.util.LruCache<Pair<Color, Color>, OutlineSweep>(4)

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBicolorDockRing(first: Color, second: Color) {
    val key = first to second
    val sweep = bicolorSweeps.get(key) ?: OutlineSweep(first, second).also { bicolorSweeps.put(key, it) }
    val stroke = LauncherFocusStroke.toPx()
    val radius = size.minDimension / 2f + LauncherFocusGap.toPx() + stroke / 2f
    sweep.position(center - Offset(radius, radius), Size(radius * 2, radius * 2), outlineAngle.floatValue)
    drawCircle(sweep.brush, radius, style = Stroke(stroke))
}

internal fun movingOutlineBrush(color: Color, origin: Offset, bounds: Size): Brush {
    val sweep = outlineSweeps.get(color) ?: OutlineSweep(color).also { outlineSweeps.put(color, it) }
    sweep.position(origin, bounds, outlineAngle.floatValue)
    return sweep.brush
}

internal val LauncherFocusStroke = 2.dp
internal val LauncherFocusGap = 2.dp

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNavigationRing(
    color: Color, cornerRadius: Float, origin: Offset = Offset.Zero, bounds: Size = size,
    gap: androidx.compose.ui.unit.Dp = LauncherFocusGap,
) {
    val stroke = LauncherFocusStroke.toPx()
    val outset = gap.toPx() + stroke / 2f
    drawLauncherOutline(color, origin - Offset(outset, outset),
        Size(bounds.width + 2*outset, bounds.height + 2*outset),
        CornerRadius(cornerRadius.coerceAtMost(bounds.minDimension / 2f) + outset), stroke)
}

internal fun Modifier.launcherFocusBorder(focused: Boolean, color: Color,
    radius: androidx.compose.ui.unit.Dp): Modifier = if (!focused) this else drawWithContent {
    drawContent()
    drawNavigationRing(color, radius.toPx())
}

internal fun Modifier.launcherCircleOutline(color: Color): Modifier = drawWithContent {
    drawContent()
    drawNavigationRing(color, size.minDimension / 2f)
}

internal fun launcherAccentColors(color: Color): List<Color> {
    if (isMonochromeAccent(color) && color != Color.Unspecified) return listOf(color, color)
    val tones =
        when (color) {
            PanelSpectrumAccent -> listOf(panelSpectrum[0], lerp(panelSpectrum[0], panelSpectrum[2], .5f), panelSpectrum[2])
            Color(0xFFE53935),
            Color(0xFFE60012) -> listOf(Color(0xFFC21434), Color(0xFFB22133), Color(0xFF9E3131))
            Color(0xFF2EAD54) -> listOf(Color(0xFF319F43), Color(0xFF319F5D), Color(0xFF319F6F))
            Color(0xFFFFC107) -> listOf(Color(0xFFE5B516), Color(0xFFE6AB10), Color(0xFFE99F03))
            Color(0xFF00ACC1) -> listOf(Color(0xFF008CA8), Color(0xFF12B8C1), Color(0xFF3CDACD))
            Color(0xFF8B5CF6) -> listOf(Color(0xFF6842CE), Color(0xFF9552D9), Color(0xFFBD73E8))
            DefaultLauncherAccent,
            Color.Unspecified -> listOf(Color(0xFF1668D9), Color(0xFF238CE6), Color(0xFF38A8ED))
            else -> listOf(lerp(color, Color.White, .12f), color, lerp(color, Color.Black, .15f))
        }
    return listOf(tones.first(), lerp(tones.first(), tones[1], .5f), tones[1], lerp(tones[1], tones.last(), .5f), tones.last())
}

internal val LocalLauncherBackdropInk = staticCompositionLocalOf<((Rect) -> Color)?> { null }

internal fun selectedAccentInk(color: Color): Color =
    if (isMonochromeAccent(color) && color.luminance() > .8f) Color.Black else Color.White

internal fun blackOrWhiteInk(background: Color): Color =
    if (background.luminance() > 0.179f) Color.Black else Color.White

internal fun isMonochromeAccent(color: Color): Boolean =
    maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue) < 0.02f

internal fun readableAccent(accent: Color, surface: Color): Color {
    val light = maxOf(accent.luminance(), surface.luminance())
    val dark = minOf(accent.luminance(), surface.luminance())
    return if ((light + 0.05f) / (dark + 0.05f) >= 4.5f) accent else blackOrWhiteInk(surface)
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLauncherOutline(
    color: Color,
    topLeft: Offset,
    size: Size,
    radius: CornerRadius,
    width: Float,
) {
    drawRoundRect(
        movingOutlineBrush(color, topLeft, size),
        topLeft,
        size,
        radius,
        style = Stroke(width),
    )
}

/** Fade only changing content; backgrounds and persistent chrome stay outside this scope. */
// BLOQUE: TRANSICIONES ENTRE APARTADOS
@Composable
internal fun <T> LauncherTransition(
    target: T,
    modifier: Modifier = Modifier,
    softPage: Boolean = false,
    resetKey: Any? = Unit,
    content: @Composable (T) -> Unit,
) {
    androidx.compose.runtime.key(resetKey) {
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            (if (softPage) {
                    fadeIn(tween(220, delayMillis = 160, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(160, easing = FastOutSlowInEasing))
                } else {
                    fadeIn(tween(170, delayMillis = 55, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(95, easing = LinearOutSlowInEasing))
                })
                .using(null)
        },
        label = "launcher-content-fade",
    ) { shown ->
        content(shown)
    }
    }
}

internal fun Modifier.launcherSectionMotion(key: Any?): Modifier = composed {
    val opacity = remember(key) { Animatable(0f) }
    LaunchedEffect(opacity) { opacity.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) }
    graphicsLayer {
        alpha = opacity.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

/** Keep the approved light shadow; dark surfaces also get a faint, diffused edge. */
// BLOQUE: SOMBRAS Y DIBUJO DE TARJETAS
internal fun drawLauncherCardShadow(
    canvas: android.graphics.Canvas,
    bounds: android.graphics.RectF,
    radius: Float,
    scale: Float,
    surface: Int,
    verticalSeparation: Boolean = false,
    artwork: android.graphics.Shader? = null,
    outsideOnly: Boolean = false,
) {
    val dark = Color(surface).luminance() < .18f
    val paint =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = if (outsideOnly) android.graphics.Color.BLACK else surface
            val opacity = if (dark) 150 else if (verticalSeparation) 68 else 38
            setShadowLayer(
                (if (dark || verticalSeparation) 8f else 6f) * scale,
                if (verticalSeparation) 3f * scale else 0f,
                if (verticalSeparation) 0f else 3f * scale,
                android.graphics.Color.argb(opacity, 0, 0, 0),
            )
        }
    // La sombra queda fuera; la imagen se pinta una sola vez, sin mezclar sus bordes.
    val separateArtwork = artwork != null && !outsideOnly
    val save = if (outsideOnly || separateArtwork) canvas.save() else -1
    if (outsideOnly || separateArtwork) {
        val edge =
            android.graphics.Path().apply {
                addRoundRect(bounds, radius, radius, android.graphics.Path.Direction.CW)
            }
        canvas.clipOutPath(edge)
    }
    paint.shader = if (separateArtwork) null else artwork
    paint.isFilterBitmap = artwork != null
    canvas.drawRoundRect(bounds, radius, radius, paint)
    if (dark) {
        paint.setShadowLayer(
            5f * scale,
            0f,
            0f,
            android.graphics.Color.argb(if (verticalSeparation) 42 else 32, 150, 160, 175),
        )
        canvas.drawRoundRect(bounds, radius, radius, paint)
    }
    if (outsideOnly || separateArtwork) canvas.restoreToCount(save)
    if (separateArtwork) {
        paint.clearShadowLayer()
        paint.shader = artwork
        paint.color = surface
        canvas.drawRoundRect(bounds, radius, radius, paint)
    }
}

internal fun drawGameCardVector(
    canvas: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    width: Float,
    height: Float,
    drawable: android.graphics.drawable.Drawable,
) {
    val factor = minOf(width / drawable.intrinsicWidth, height / drawable.intrinsicHeight)
    val w = drawable.intrinsicWidth * factor
    val h = drawable.intrinsicHeight * factor
    canvas.withTranslation(cx - w / 2f, cy - h / 2f) {
        withScale(factor, factor) {
            drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
            drawable.draw(this)
        }
    }
}

@Composable
internal fun Modifier.launcherAvatarShadow(): Modifier {
    val surface = MaterialTheme.colorScheme.surface.toArgb()
    return drawBehind {
        drawLauncherCardShadow(drawContext.canvas.nativeCanvas,
            android.graphics.RectF(0f, 0f, size.width, size.height),
            size.width / 2f, size.width / 134f, surface)
    }
}

@Composable
internal fun Modifier.launcherPanelShadow(verticalSeparation: Boolean = true): Modifier {
    val surface = MaterialTheme.colorScheme.surface.toArgb()
    val scale = designUnit() * androidx.compose.ui.platform.LocalDensity.current.density
    return drawBehind {
        drawLauncherCardShadow(
            drawContext.canvas.nativeCanvas,
            android.graphics.RectF(0f, 0f, size.width, size.height),
            0f,
            scale,
            surface,
            verticalSeparation = verticalSeparation,
        )
    }
}

internal const val SECTION_HEADER_HEIGHT = 131f

// BLOQUE: FRANJA SUPERIOR DE LOS APARTADOS
@Composable
internal fun LauncherSectionHeader(title: String, icon: Int) {
    val u = designUnit()
    // Ajustes compartidos de la franja de Configuración y Aplicaciones.
    val iconSize = 69
    val iconX = 1
    val iconY = 2
    val titleX = 10
    val titleY = 2
    val titleSize = 47
    val statusX = 30
    val statusY = 4
    val iconPosition = Modifier.absoluteOffset(x = (iconX * u).dp, y = (iconY * u).dp)
    val titlePosition = Modifier.absoluteOffset(x = (titleX * u).dp, y = (titleY * u).dp)
    val statusPosition = Modifier.absoluteOffset(x = (statusX * u).dp, y = (statusY * u).dp)
    Row(
        Modifier.fillMaxWidth()
            .height((SECTION_HEADER_HEIGHT * u).dp)
            .zIndex(1f)
            .launcherPanelShadow(verticalSeparation = false)
            .padding(start = (42 * u).dp, end = (86 * u).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((18 * u).dp),
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(icon),
            null,
            iconPosition.size((iconSize * u).dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        )
        Text(
            title,
            Modifier.weight(1f).then(titlePosition),
            fontSize = (titleSize * u).designSp(),
            lineHeight = (60 * u).designSp(),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        DesignStatusBar(modifier = statusPosition, inset = false)
    }
}

/** Focusable menus retain fullscreen from the moment their window is attached. */
// BLOQUE: VENTANAS EMERGENTES Y BARRAS DEL SISTEMA
@Suppress("DEPRECATION")
internal fun launcherPopupProperties() =
    androidx.compose.ui.window.PopupProperties(
        flags =
            android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN
    )

/** Apply fullscreen to the window that actually owns input, including focusable popups. */
@Suppress("DEPRECATION")
internal fun keepLauncherSystemBarsHidden(view: android.view.View) {
    val root = view.rootView
    root.systemUiVisibility =
        root.systemUiVisibility or
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    androidx.core.view.ViewCompat.getWindowInsetsController(root)?.apply {
        systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
internal fun ImmersivePopupChrome() {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view) {
        val root = view.rootView
        val listener =
            android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                if (focused) keepLauncherSystemBarsHidden(root)
            }
        root.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        keepLauncherSystemBarsHidden(root)
        root.post { if (root.isAttachedToWindow) keepLauncherSystemBarsHidden(root) }
        onDispose {
            root.viewTreeObserver.takeIf { it.isAlive }?.removeOnWindowFocusChangeListener(listener)
        }
    }
}

// endregion

// region INDICADORES INTERACTIVOS DEL MANDO
internal class PageControllerHintState {
    var hints by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var onHintClick: (String) -> Unit = {}
}

internal val LocalPageControllerHints = staticCompositionLocalOf<PageControllerHintState?> { null }

/** Page footers are hosted outside the page transition; dialogs keep their own footer. */
@Composable
internal fun PageControllerHints(
    hints: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    onHintClick: (String) -> Unit = {},
) {
    val host = LocalPageControllerHints.current
    if (host == null) ControllerHints(hints, modifier, onHintClick = onHintClick)
    else
        SideEffect {
            host.hints = hints
            host.onHintClick = onHintClick
        }
}

@Composable
internal fun ControllerHints(
    hints: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    afterGlyph: (@Composable (String) -> Unit)? = null,
    onHintClick: (String) -> Unit = {},
) {
    if (hints.isEmpty()) return
    val context = LocalContext.current
    val u = designUnit()
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape((40 * u).dp),
        color = containerColor,
    ) {
        Row(
            Modifier.padding(horizontal = (20 * u).dp, vertical = (10 * u).dp).heightIn(min = (48 * u).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            hints.forEachIndexed { index, (button, action) ->
                if (index > 0)
                    Box(
                        Modifier.padding(horizontal = (12 * u).dp)
                            .width((1.5f * u).dp)
                            .height((48 * u).dp)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .2f))
                    )
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier.focusProperties { canFocus = false }
                        .launcherClickable(
                            interactionSource = interaction,
                            indication = null,
                            enabled = enabled && button != "≡",
                        ) {
                            val before = LauncherAudio.actionVersion
                            onHintClick(button)
                            if (before == LauncherAudio.actionVersion) {
                                val sound =
                                    when (button) {
                                        "B" -> LauncherSound.BACK
                                        "L",
                                        "R",
                                        "L1",
                                        "R1",
                                        "LB",
                                        "RB",
                                        "L2",
                                        "R2" -> LauncherSound.SHOULDER
                                        else -> LauncherSound.CONFIRM
                                    }
                                LauncherAudio.play(context, sound, fallback = LauncherSound.CONFIRM)
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((12 * u).dp),
                ) {
                    ControllerButtonGlyph(button)
                    afterGlyph?.invoke(button)
                    Text(
                        action,
                        fontSize = (28 * u).designSp(),
                        lineHeight = (34 * u).designSp(),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        style =
                            MaterialTheme.typography.bodyLarge.copy(
                                platformStyle =
                                    androidx.compose.ui.text.PlatformTextStyle(
                                        includeFontPadding = false
                                    )
                            ),
                    )
                }
            }
        }
    }
}

// BLOQUE: RECURSOS VECTORIALES DE LOS INDICADORES DEL MANDO
private fun controllerIndicatorResource(button: String): Int? =
    when (button.uppercase()) {
        "A" -> R.drawable.controller_a
        "B" -> R.drawable.controller_b
        "X" -> R.drawable.controller_x
        "Y" -> R.drawable.controller_y
        "≡",
        "SELECT" -> R.drawable.controller_select
        "START" -> R.drawable.controller_start
        "L",
        "L1",
        "LB" -> R.drawable.controller_lb
        "R",
        "R1",
        "RB" -> R.drawable.controller_rb
        else -> null
    }

@Composable
internal fun ShoulderBadge(label: String, modifier: Modifier = Modifier) {
    val u = designUnit()
    ControllerButtonGlyph(
        label,
        modifier.size(((if (label.length > 1) 60f else 44f) * u).dp, (32 * u).dp),
    )
}

@Composable
internal fun ControllerButtonGlyph(button: String, modifier: Modifier = Modifier) {
    val u = designUnit()
    val resource = controllerIndicatorResource(button)
    if (button.uppercase() == "R3") {
        // Dibujo provisional del stick derecho, con las mismas proporciones del teclado.
        val ink = MaterialTheme.colorScheme.onSurface
        val captionInk = if (ink.luminance() > .5f) Color.Black else Color.White
        val context = LocalContext.current
        val caption =
            remember(context) {
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    typeface =
                        androidx.core.content.res.ResourcesCompat.getFont(
                            context,
                            R.font.dm_sans_bold,
                        )
                    textAlign = android.graphics.Paint.Align.CENTER
                }
            }
        Canvas(modifier.size((40 * u).dp).semantics { contentDescription = "R3" }) {
            val w = size.width
            val h = size.height
            val cx = w / 2
            drawPath(
                Path().apply {
                    moveTo(cx - w * .18f, 0f)
                    lineTo(cx + w * .18f, 0f)
                    lineTo(cx, h * .19f)
                    close()
                },
                ink,
            )
            drawRoundRect(
                ink,
                Offset(0f, h * .27f),
                Size(w, h * .27f),
                CornerRadius((2 * u).dp.toPx()),
            )
            drawRoundRect(
                ink,
                Offset(cx - w * .23f, h * .47f),
                Size(w * .46f, h * .53f),
                CornerRadius((1.2f * u).dp.toPx()),
            )
            caption.color = captionInk.toArgb()
            caption.textSize = h * .40f
            drawContext.canvas.nativeCanvas.drawText(
                "R",
                cx,
                h * .735f - (caption.ascent() + caption.descent()) / 2,
                caption,
            )
        }
    } else if (resource != null) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(resource),
            contentDescription =
                when (button.uppercase()) {
                    "≡",
                    "SELECT" -> "Select"
                    "START" -> "Start"
                    "L",
                    "L1",
                    "LB" -> "LB"
                    "R",
                    "R1",
                    "RB" -> "RB"
                    else -> button
                },
            modifier = modifier.size((40 * u).dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        )
    } else {
        Text(
            button,
            modifier = modifier,
            fontSize = (27 * u).designSp(),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
// endregion

@Suppress("DEPRECATION")
private fun readWifiStatusLevel(context: Context): Int = runCatching {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
    if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return 0
    val info = capabilities.transportInfo as? WifiInfo
    val rssi = info?.rssi?.takeIf { it in -126..-1 }
        ?: context.applicationContext.getSystemService(WifiManager::class.java)
            ?.connectionInfo?.rssi?.takeIf { it in -126..-1 }
        ?: return 1
    WifiManager.calculateSignalLevel(rssi, 4) + 1
}.getOrDefault(0)
