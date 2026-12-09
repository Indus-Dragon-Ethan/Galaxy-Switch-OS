package com.galaxyswitchos.com

import android.app.Notification
import android.service.notification.StatusBarNotification
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun isPanelMessage(notice: Notification): Boolean =
    notice.category == Notification.CATEGORY_MESSAGE ||
        notice.extras.containsKey(Notification.EXTRA_MESSAGES) || replyAction(notice) != null

internal fun isPanelProgress(notice: Notification) = notice.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) ||
    notice.extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0

internal fun panelCancelAction(notice: Notification) = notice.actions?.firstOrNull {
    it.actionIntent != null && (it.title?.toString()?.contains("cancel", ignoreCase = true) == true)
}

@Suppress("DEPRECATION")
private fun panelPicture(context: android.content.Context, notice: Notification,
    attachment: android.net.Uri?): androidx.compose.ui.graphics.ImageBitmap? {
    val extras = notice.extras
    val picture = extras.get(Notification.EXTRA_PICTURE) as? android.graphics.Bitmap
    if (attachment == null && picture != null) return picture.asImageBitmap()
    val icon = extras.get("android.pictureIcon") as? android.graphics.drawable.Icon
    if (attachment == null && icon != null) return icon.loadDrawable(context)?.toBitmap()?.asImageBitmap()
    if (attachment?.scheme != "content") return null
    return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, attachment)) { decoder, info, _ ->
        val scale = minOf(1f, 840f / maxOf(info.size.width, info.size.height))
        decoder.setTargetSize(maxOf(1,(info.size.width*scale).toInt()), maxOf(1,(info.size.height*scale).toInt()))
    }.asImageBitmap()
}

@Composable
private fun PanelAttachment(notice: Notification, attachment: android.net.Uri? = null) {
    val context = LocalContext.current
    val u = designUnit()
    val preview by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, notice, attachment) {
        value = withContext(Dispatchers.IO) { runCatching { panelPicture(context, notice, attachment) }.getOrNull() }
    }
    preview?.let { bitmap ->
        Spacer(Modifier.height((12*u).dp))
        Image(bitmap, "Imagen de la notificación", Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat()/bitmap.height).clip(RoundedCornerShape((14*u).dp)), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    }
}

@Composable
internal fun NotificationPanelCard(item: StatusBarNotification, focused: Boolean, accent: Color, onSelect: () -> Unit,
    onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val u = designUnit()
    val scheme = MaterialTheme.colorScheme
    val notice = item.notification
    val dynamic = remember(context) { context.getSharedPreferences("launcher_preferences", 0)
        .getBoolean("dynamic_notice_cards", true) }
    val app by produceState<Pair<String,androidx.compose.ui.graphics.ImageBitmap?>?>(null,item.packageName) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val info = runCatching { pm.getApplicationInfo(item.packageName, 0) }.getOrNull()
                ?: (notice.extras.get("android.appInfo") as? android.content.pm.ApplicationInfo)
                    ?.takeIf { it.packageName == item.packageName }
            val name = info?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
                ?.takeIf { it.isNotBlank() } ?: item.packageName
            val icon = info?.let { runCatching { it.loadIcon(pm).toBitmap(96,96).asImageBitmap() }.getOrNull() }
            name to icon
        }
    }
    val brand = remember(dynamic, app, accent, notice.color) {
        if (!dynamic) accent else app?.second?.let(::representativeArtworkColor)
            ?: if (notice.color != Notification.COLOR_DEFAULT) Color(notice.color) else accent
    }
    val shape = RoundedCornerShape((14*u).dp)
    val tones = launcherAccentColors(brand)
    val time = remember(item.postTime) { android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(item.postTime)) }
    val extras = notice.extras
    val style = remember(notice) { runCatching { androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notice) }.getOrNull() }
    val title = (style?.conversationTitle ?: extras.getCharSequence(Notification.EXTRA_TITLE))?.toString().orEmpty()
    val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        ?: extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString(" · "))?.toString().orEmpty()
    val senderIcon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, notice) {
        value = withContext(Dispatchers.IO) {
            runCatching { notice.getLargeIcon()?.loadDrawable(context)?.toBitmap(112,112)?.asImageBitmap() }.getOrNull()
        }
    }
    val conversation = style?.messages.orEmpty()
    val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty()
    val messageCount = notice.number
    val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX)
    val progress = extras.getInt(Notification.EXTRA_PROGRESS, -1)
    val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
    val cardColor = panelItemColor()
    val progressCard = isPanelProgress(notice)
    val actionLabel = when {
        progressCard -> panelCancelAction(notice)?.let { "Cancelar" }
        replyAction(notice) != null -> "Responder"
        notice.contentIntent != null -> "Abrir"
        else -> null
    }
    val iconHeight = (79*u).dp
    Column(modifier.fillMaxWidth().clip(shape)
        .background(if (focused) lerp(cardColor, brand, .10f) else cardColor)
        .launcherClickable(sound = LauncherSound.NAVIGATION, onClickLabel = "Seleccionar notificación", onClick = onSelect).padding((16*u).dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = iconHeight), verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy((16*u).dp)) {
            Box(Modifier.size(iconHeight).then(if (focused && actionLabel == null) Modifier.launcherCircleOutline(accent) else Modifier), contentAlignment = Alignment.Center) {
                val picture = senderIcon ?: app?.second
                if (picture != null) Image(picture,null,Modifier.fillMaxSize().clip(CircleShape),
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                else Text((app?.first ?: item.packageName).take(1).uppercase(),color = readableAccent(brand,cardColor))
                if (senderIcon != null) app?.second?.let {
                    Image(it,null,Modifier.align(Alignment.BottomEnd).size((31*u).dp).background(cardColor,CircleShape))
                }
            }
            Column(Modifier.weight(1f).heightIn(min = iconHeight), verticalArrangement = Arrangement.spacedBy(((if (progressCard) 1 else 4)*u).dp, Alignment.CenterVertically)) {
                val appName = app?.first ?: item.packageName
                if (messageCount > 1 || (title.isNotBlank() && title != appName)) Row(verticalAlignment=Alignment.CenterVertically) {
                    if (title.isNotBlank() && title != appName) Text(title,Modifier.weight(1f,fill=false),fontWeight=FontWeight.Medium,
                        fontSize=((if (progressCard) 26 else 28)*u).designSp(),lineHeight=((if (progressCard) 28 else 33)*u).designSp(),maxLines=1,overflow=TextOverflow.Ellipsis)
                    if (messageCount > 1) Text(messageCount.toString(),Modifier.padding(start=(6*u).dp)
                        .background(brand,CircleShape).padding(horizontal=(7*u).dp),color=selectedAccentInk(brand),
                        fontSize=(18*u).designSp(),lineHeight=(23*u).designSp())
                }
                if (conversation.isNotEmpty()) {
                    for (message in conversation) {
                        val person = message.person
                        val own = person == null || (person.key != null && person.key == style?.user?.key) ||
                            (person.name != null && person.name == style?.user?.name)
                        val text = message.text?.toString().orEmpty()
                        val sender = if (own) "Tú" else person?.name?.toString()
                        val prefix = sender?.takeIf { !it.equals(title.trim(), ignoreCase = true) && !text.startsWith("$it:", ignoreCase = true) }
                        val messageText = if (!sender.isNullOrBlank() && sender.equals(title.trim(), ignoreCase = true))
                            text.removePrefix("$sender:").trimStart() else text
                        if (text.isNotBlank()) Text(listOfNotNull(prefix, messageText).joinToString(": "), color = scheme.onSurfaceVariant,
                            fontSize = (25*u).designSp(), lineHeight = (30*u).designSp(), maxLines = 3, overflow = TextOverflow.Ellipsis)

                    }
                } else if (isPanelMessage(notice) && lines.isNotEmpty()) {
                    lines.forEach { Text(if (title.isBlank()) it.toString() else it.toString().removePrefix("$title:").trimStart(), color = scheme.onSurfaceVariant, fontSize = (25*u).designSp(),
                        lineHeight = (30*u).designSp(), maxLines = 3, overflow = TextOverflow.Ellipsis) }
                } else if (body.isNotBlank() && body != title) Text(body,color=scheme.onSurfaceVariant,
                    fontSize=((if (progressCard) 23 else 25)*u).designSp(),lineHeight=((if (progressCard) 24 else 30)*u).designSp(),maxLines=if(progressCard) 1 else 2,overflow=TextOverflow.Ellipsis)
                if (progressCard) Row(verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy((10*u).dp)) {
                    val fraction = (progress.toFloat()/progressMax.coerceAtLeast(1)).coerceIn(0f,1f)
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { ctx -> android.widget.ProgressBar(ctx,null,android.R.attr.progressBarStyleHorizontal) },
                        modifier = Modifier.weight(1f).height((10*u).dp),
                        update = { bar ->
                            val tint = android.content.res.ColorStateList.valueOf(brand.toArgb())
                            bar.isIndeterminate = indeterminate
                            bar.progressTintList = tint
                            bar.indeterminateTintList = tint
                            bar.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(scheme.onSurface.copy(alpha=.19f).toArgb())
                            bar.max = 1000
                            bar.progress = (fraction*1000).toInt()
                        })
                    if (!indeterminate) Text("${(fraction*100).toInt()}%", fontSize=(21*u).designSp(),
                        lineHeight=(22*u).designSp(),maxLines=1)
                }
            }
            Text(time, color = scheme.onSurfaceVariant, fontSize = (20*u).designSp(), lineHeight = (24*u).designSp())
        }
            conversation.filter { it.dataMimeType?.startsWith("image/") == true }.mapNotNull { it.dataUri }.distinct().forEach { PanelAttachment(notice,it) }
            if (extras.containsKey(Notification.EXTRA_PICTURE) || extras.containsKey("android.pictureIcon"))
                PanelAttachment(notice)
            if (actionLabel != null) Box(Modifier.align(Alignment.End).padding(top=(6*u).dp)) {
                NoticeAction(actionLabel, focused, accent, tones, brand, onOpen)
            }
    }
}

@Composable
private fun NoticeAction(label: String, focused: Boolean, accent: Color, tones: List<Color>, brand: Color,
    onClick: () -> Unit) {
    val u = designUnit()
    val radius = (8*u).dp
    val button = RoundedCornerShape(radius)
    Box(Modifier.padding(2.dp).launcherFocusBorder(focused, accent, radius).clip(button).background(Brush.horizontalGradient(tones)).launcherClickable(onClick = onClick)
        .padding(horizontal = (12*u).dp, vertical = (9*u).dp)) {
        Text(label, color = selectedAccentInk(brand), fontSize = (22*u).designSp(),
            lineHeight = (26*u).designSp(), fontWeight = FontWeight.Medium)
    }
}
