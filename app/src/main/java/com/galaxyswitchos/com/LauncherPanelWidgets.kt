package com.galaxyswitchos.com

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

@Composable
internal fun LauncherPrompt(onDismissRequest: () -> Unit, modifier: Modifier = Modifier,
    title: @Composable () -> Unit, text: @Composable () -> Unit, confirmButton: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        ImmersiveDialogChrome(playWindowSound = false)
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            LauncherPromptSurface(modifier, title, text, confirmButton)
        }
    }
}

@Composable
internal fun LauncherPromptSurface(modifier: Modifier, title: @Composable () -> Unit,
    body: @Composable () -> Unit, actions: @Composable () -> Unit) {
    val u = designUnit()
    Surface(modifier.widthIn(max = (1050*u).dp).fillMaxWidth(), shape = RoundedCornerShape((24*u).dp),
        color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding((35*u).dp), verticalArrangement = Arrangement.spacedBy((18*u).dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((14*u).dp)) {
                Spacer(Modifier.size((6*u).dp,(35*u).dp).background(LocalLauncherOutlineColor.current,CircleShape))
                ProvideTextStyle(MaterialTheme.typography.titleMedium, title)
            }
            Box(Modifier.weight(1f, fill=false)) { body() }
            Box(Modifier.align(Alignment.End)) { actions() }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun PanelWifiButton(selected: Boolean, accent: Color, onOpen: () -> Unit) {
    val context = LocalContext.current
    val u = designUnit()
    val name by produceState("Wi-Fi", context) {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        while (true) {
            value = runCatching { wifi?.connectionInfo?.ssid?.removeSurrounding("\"") }
                .getOrNull()?.takeUnless { it.isBlank() || it == WifiManager.UNKNOWN_SSID } ?: "Wi-Fi"
            delay(2500)
        }
    }
    var reportedName by remember { mutableStateOf<String?>(null) }
    DisposableEffect(context) {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        val callback = if (android.os.Build.VERSION.SDK_INT >= 31) object : android.net.ConnectivityManager.NetworkCallback(
            android.net.ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            private var current: android.net.Network? = null
            override fun onCapabilitiesChanged(network: android.net.Network, capabilities: android.net.NetworkCapabilities) {
                val info = capabilities.transportInfo as? android.net.wifi.WifiInfo ?: return
                current = network
                reportedName = info.ssid?.removeSurrounding("\"")?.takeUnless { it.isBlank() || it == WifiManager.UNKNOWN_SSID }
            }
            override fun onLost(network: android.net.Network) {
                if (current == network) reportedName = null
            }
        } else null
        val registered = callback != null && runCatching {
            val request = android.net.NetworkRequest.Builder().addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI).build()
            manager.registerNetworkCallback(request,callback,android.os.Handler(android.os.Looper.getMainLooper()))
        }.isSuccess
        onDispose { if (registered && callback != null) manager.unregisterNetworkCallback(callback) }
    }
    PanelShortcut(reportedName ?: name, 0, selected, accent, onOpen) {
        Image(painterResource(R.drawable.ic_status_wifi),null, Modifier.size((50*u).dp))
    }
}

@Composable
internal fun PanelShortcut(label: String, index: Int, selected: Boolean, accent: Color, onOpen: () -> Unit, hasNotice: Boolean = false, icon: @Composable () -> Unit) {
    val u = designUnit()
    Box(Modifier.size((72*u).dp).controllerState("control-panel-selection-$index", selected)
        .then(if (selected) Modifier.launcherCircleOutline(accent) else Modifier)
        .background(panelShortcutColor(), CircleShape).semantics { contentDescription = label }
        .launcherClickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null, onClick = onOpen), contentAlignment = Alignment.Center) {
        icon()
        if (hasNotice) LauncherNoticeDot(Modifier.align(Alignment.TopEnd), 72)
    }
}

@Composable
internal fun LauncherNoticeDot(modifier: Modifier, diameter: Int = 98) {
    val u = designUnit()
    val accent = LocalLauncherOutlineColor.current
    val wave = rememberInfiniteTransition(label = "Aviso pendiente").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(2000, easing = LinearEasing)),
        label = "Onda",
    )
    val brush = Brush.linearGradient(launcherAccentColors(accent))
    Box(modifier.offset(x = (diameter*.065f*u).dp, y = (-diameter*.05f*u).dp)
        .size((diameter*.17f*u).dp)
        .drawBehind {
            val t = (wave.value / .65f).coerceAtMost(1f)
            if (t < 1f) {
                val diameterPx = size.minDimension
                val fade = ((1f - t) / .5f).coerceIn(0f, 1f)
                drawCircle(
                    brush, radius = diameterPx * (.65f + .8f * t),
                    alpha = fade, style = androidx.compose.ui.graphics.drawscope.Stroke(diameterPx * .2f),
                )
            }
        }
        .background(brush, CircleShape)
        .semantics { contentDescription = "Notificaciones pendientes" })
}

@Composable internal fun panelDark() = MaterialTheme.colorScheme.background.luminance() < .5f
@Composable internal fun panelShortcutColor() = if (panelDark()) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface
@Composable internal fun panelItemColor() = if (panelDark()) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background

internal fun replyAction(notice: Notification): Notification.Action? =
    notice.actions?.firstOrNull { action -> action.actionIntent != null &&
        action.remoteInputs?.any { it.allowFreeFormInput } == true }

@Composable
internal fun PanelReplyEditor(item: StatusBarNotification, modifier: Modifier, onClose: () -> Unit) {
    val context = LocalContext.current
    var draft by remember(item.key) { mutableStateOf("") }
    var error by remember(item.key) { mutableStateOf(false) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    
    val sendFocus = remember { FocusRequester() }
    val send = {
        val action = replyAction(item.notification)
        val input = action?.remoteInputs?.firstOrNull { it.allowFreeFormInput }
        if (input != null && draft.isNotBlank()) {
            if (runCatching {
                val result = Intent()
                RemoteInput.addResultsToIntent(arrayOf(input), result, Bundle().apply { putCharSequence(input.resultKey, draft.trim()) })
                RemoteInput.setResultsSource(result, RemoteInput.SOURCE_FREE_FORM_INPUT)
                action.actionIntent.send(context, 0, result)
            }.isSuccess) {
                PanelNotifications.replied(item, draft.trim())
                onClose()
            } else error = true
        }
    }
    val u = designUnit()
    val scheme = MaterialTheme.colorScheme
    val notice = item.notification
    val sender = remember(notice) {
        androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notice)
            ?.messages?.lastOrNull { it.person != null }?.person
    }
    val visuals by produceState<Pair<androidx.compose.ui.graphics.ImageBitmap?, Color>?>(null, notice) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val icon = runCatching { context.packageManager.getApplicationIcon(item.packageName).toBitmap(96,96).asImageBitmap() }.getOrNull()
            val photo = runCatching { (sender?.icon?.loadDrawable(context) ?: notice.getLargeIcon()?.loadDrawable(context))?.toBitmap(100,100)?.asImageBitmap() }.getOrNull()
            (photo ?: icon) to (icon?.let(::representativeArtworkColor) ?: if (notice.color != 0) Color(notice.color) else Color(0xFF566D98))
        }
    }
    val tone = visuals?.second ?: Color(0xFF566D98)
    val name = sender?.name?.toString() ?: notice.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    Column(modifier.imePadding().width((768*u).dp).clip(RoundedCornerShape((24*u).dp)).background(scheme.background)
        .onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                Key.ButtonB, Key.Back, Key.Escape -> { onClose(); true }
                Key.ButtonY -> { if (it.nativeKeyEvent.repeatCount == 0) send(); true }
                Key.DirectionDown -> { sendFocus.requestFocus(); true }
                Key.DirectionUp -> { field.requestFocus(); true }
                else -> false
            }
        }) {
        Row(Modifier.fillMaxWidth().launcherPanelShadow().background(Brush.horizontalGradient(launcherAccentColors(tone))).padding((22*u).dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy((16*u).dp)) {
            Box(Modifier.size((80*u).dp).background(Color.White,CircleShape).padding((5*u).dp),contentAlignment=Alignment.Center) {
                visuals?.first?.let { Image(it,null,Modifier.fillMaxSize().clip(CircleShape),contentScale=androidx.compose.ui.layout.ContentScale.Crop) }
            }
            Text(name,Modifier.weight(1f),color=selectedAccentInk(tone),maxLines=1,overflow=TextOverflow.Ellipsis)
            ControllerHints(listOf("B" to "Cerrar")) { onClose() }
        }
        Column(Modifier.padding((28*u).dp).fillMaxWidth().background(scheme.surface,RoundedCornerShape((14*u).dp)).padding((14*u).dp)) {
            androidx.compose.foundation.text.BasicTextField(draft,{ draft=it; error=false },
                Modifier.fillMaxWidth().heightIn(min=(174*u).dp,max=(220*u).dp).focusRequester(field).onPreviewKeyEvent {
                    if (it.key == Key.ButtonA && it.type == KeyEventType.KeyDown) { keyboard?.show(); true } else false
                },textStyle=LocalTextStyle.current.copy(color=scheme.onSurface),cursorBrush=androidx.compose.ui.graphics.SolidColor(scheme.onSurface),
                decorationBox={ inner -> Box { if (draft.isEmpty()) Text("Mensaje",color=scheme.onSurfaceVariant); inner() } })
            if (error) Text("No se pudo enviar. El mensaje sigue aquí.")
            Row(Modifier.align(Alignment.End).focusRequester(sendFocus).clip(RoundedCornerShape((12*u).dp))
                .background(Brush.horizontalGradient(launcherAccentColors(tone))).launcherClickable(onClick=send).padding(horizontal=(20*u).dp,vertical=(10*u).dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy((12*u).dp)) {
                ControllerButtonGlyph("Y")
                Text("➤",fontSize=(35*u).designSp(),lineHeight=(44*u).designSp(),color=selectedAccentInk(tone),modifier=Modifier.semantics { contentDescription="Enviar mensaje" })
            }
        }
    }
    LaunchedEffect(item.key) { withFrameNanos {}; field.requestFocus() }
}
