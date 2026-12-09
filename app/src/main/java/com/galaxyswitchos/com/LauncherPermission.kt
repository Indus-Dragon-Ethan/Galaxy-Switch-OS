package com.galaxyswitchos.com

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.widget.Toast

internal enum class LauncherPermission(val title: String, val purpose: String) {
    NOTIFICATIONS("Acceso a notificaciones", "Muestra los avisos de tus aplicaciones en el panel de control."),
    WIFI_NAME("Ubicación para el nombre de la red", "Permite mostrar el nombre de tu Wi-Fi en el panel de control."),
    BRIGHTNESS("Modificar ajustes del sistema", "Permite ajustar el brillo del dispositivo desde el panel."),
    PANEL("Accesibilidad del panel de control", "Permite abrir el panel de control sobre otras aplicaciones."),
    TRANSITION("Accesibilidad del fundido de juegos", "Muestra la transición del launcher al abrir un juego."),
    USAGE("Acceso a datos de uso", "Permite consultar cuánto espacio ocupa cada juego instalado.");

    private fun component(context: Context) = ComponentName(context, when (this) {
        PANEL -> GlobalControlPanelService::class.java
        TRANSITION -> GameLaunchOverlayService::class.java
        NOTIFICATIONS -> PanelNotifications::class.java
        else -> error("Este acceso no tiene servicio")
    })

    fun enabled(context: Context): Boolean = when (this) {
        NOTIFICATIONS -> context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(component(context))
        WIFI_NAME -> context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        BRIGHTNESS -> Settings.System.canWrite(context)
        PANEL, TRANSITION -> context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { ComponentName.unflattenFromString(it.id) == component(context) }
        USAGE -> context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun open(context: Context) {
        val uri = Uri.fromParts("package", context.packageName, null)
        val screens = when (this) {
            NOTIFICATIONS -> listOf(Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS")
                .putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", component(context).flattenToString()),
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            WIFI_NAME -> listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
            BRIGHTNESS -> listOf(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, uri), Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS))
            PANEL, TRANSITION -> listOf(Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, component(context).flattenToString()), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            USAGE -> listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, uri), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        for (intent in screens) {
            try {
                context.startActivity(intent)
                return
            } catch (_: android.content.ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        Toast.makeText(context, "No se pudo abrir este ajuste de Android.", Toast.LENGTH_SHORT).show()
    }
}
