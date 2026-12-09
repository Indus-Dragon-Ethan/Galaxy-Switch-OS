package com.galaxyswitchos.com

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt

@Composable
internal fun rememberBackgroundScrape(id: Int, progress: () -> LoadingNotice?, hide: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    val latest by rememberUpdatedState(progress)
    var permissionRevision by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionRevision++ }
    LaunchedEffect(manager, id, permissionRevision) {
        val channel = "scrape_progress"
        try {
            snapshotFlow { latest() }.collect { notice ->
                if (notice == null) {
                    manager.cancel(id)
                } else if (manager.areNotificationsEnabled()) {
                    manager.createNotificationChannel(NotificationChannel(channel, "Extracción de juegos", NotificationManager.IMPORTANCE_LOW))
                    val percent = notice.progress?.let { (it.coerceIn(0f, 1f) * 100).roundToInt() }
                    val notification = Notification.Builder(context, channel)
                        .setSmallIcon(android.R.drawable.stat_sys_download)
                        .setContentTitle(notice.title)
                        .setContentText(notice.message)
                        .setSubText(percent?.let { "$it %" })
                        .setProgress(100, percent ?: 0, percent == null)
                        .setOnlyAlertOnce(true)
                        .setOngoing(true)
                        .build()
                    manager.notify(id, notification)
                }
            }
        } finally {
            manager.cancel(id)
        }
    }
    return {
        hide()
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
