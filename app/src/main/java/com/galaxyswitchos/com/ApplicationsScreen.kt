package com.galaxyswitchos.com

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// BLOQUE: DATOS, CACHÉ Y CARGA DE APLICACIONES
private data class LauncherApp(
    val packageName: String,
    val name: String,
    val romDetails: LauncherItemDetails? = null,
    val shortcut: ShortcutInfo? = null,
) {
    val itemId: String
        get() = romDetails?.id ?: shortcut?.let { "shortcut:$packageName:${it.id}" } ?: "app:$packageName"
}

internal data class PublishedLauncherShortcut(
    val info: ShortcutInfo,
    val icon: ImageBitmap?,
    val addedToLauncher: Boolean,
)

/** Tracks shortcut requests that the user explicitly accepted in Galaxy Switch OS. */
internal object LauncherCreatedShortcutRegistry {
    private const val PREFERENCES = "launcher_created_shortcuts"
    private const val IDS = "accepted_shortcut_ids"

    private fun key(packageName: String, shortcutId: String) = "shortcut:$packageName:$shortcutId"

    fun contains(context: Context, packageName: String, shortcutId: String): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getStringSet(IDS, emptySet())
            .orEmpty()
            .contains(key(packageName, shortcutId))

    fun remember(context: Context, packageName: String, shortcutId: String) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val accepted = preferences.getStringSet(IDS, emptySet()).orEmpty().toMutableSet()
        accepted += key(packageName, shortcutId)
        preferences.edit().putStringSet(IDS, accepted).apply()
    }

    fun forget(context: Context, packageName: String, shortcutId: String) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val accepted = preferences.getStringSet(IDS, emptySet()).orEmpty().toMutableSet()
        accepted -= key(packageName, shortcutId)
        preferences.edit().apply {
            if (accepted.isEmpty()) remove(IDS) else putStringSet(IDS, accepted)
        }
    }
}

private var cachedLauncherApps: List<LauncherApp>? = null

private var cachedApplicationIcons: Map<String, ImageBitmap> = emptyMap()

private var cachedApplicationArtworkUris: Map<String, android.net.Uri?> = emptyMap()

internal fun updateApplicationArtwork(id: String, uri: android.net.Uri, bitmap: ImageBitmap) {
    if (!id.startsWith("app:") && !id.startsWith("shortcut:")) return
    if (cachedApplicationIcons.containsKey(id)) {
        cachedApplicationIcons = cachedApplicationIcons + (id to bitmap)
        cachedApplicationArtworkUris = cachedApplicationArtworkUris + (id to uri)
    }
}

internal fun cachedApplicationArtwork(id: String, uri: android.net.Uri?): ImageBitmap? {
    if (uri == null || (!id.startsWith("app:") && !id.startsWith("shortcut:"))) return null
    return cachedApplicationIcons[id].takeIf { cachedApplicationArtworkUris[id] == uri }
}

private val applicationsCacheMutex = Mutex()

private var applicationsCacheReady = false

internal fun invalidateLauncherApplicationsCache() {
    // Keep the current list and its icons visible until the refreshed catalog is ready.
    applicationsCacheReady = false
}

suspend fun preloadLauncherApplications(context: Context) {
    applicationsCacheMutex.withLock {
        if (!applicationsCacheReady) {
            val appContext = context.applicationContext

            val result =
                withContext(Dispatchers.IO) {
                    val apps = loadLauncherApps(appContext)

                    val density = appContext.resources.displayMetrics.density

                    val iconSizePx = (96f * density).roundToInt().coerceIn(128, 224)

                    val icons = HashMap<String, ImageBitmap>(apps.size)

                    apps.forEach { app ->
                        val icon = app.shortcut?.let {
                            renderShortcutIcon(appContext, it, iconSizePx, roundCorners = false)
                        } ?: renderExpandedLauncherIcon(
                            appContext,
                            app.packageName,
                            iconSizePx,
                            roundCorners = false,
                        )
                        icon?.let { icons[app.itemId] = it }
                    }

                    apps to icons
                }

            cachedLauncherApps = result.first
            cachedApplicationIcons = result.second
            cachedApplicationArtworkUris = result.first.associate { app ->
                app.itemId to LauncherItemMetadata.artworkUri(appContext, app.itemId)
            }

            applicationsCacheReady = true
        }
    }
}

// BLOQUE: PREPARACIÓN DE ICONOS
internal fun renderExpandedLauncherIcon(
    context: Context,
    packageName: String,
    sizePx: Int,
    roundCorners: Boolean = true,
): ImageBitmap? = runCatching {
    renderLauncherStyleIcon(
        context.packageManager.getApplicationIcon(packageName),
        sizePx,
        roundCorners,
    )
}.getOrNull()

private fun renderLauncherStyleIcon(
    drawable: Drawable,
    sizePx: Int,
    roundCorners: Boolean,
): ImageBitmap {
    val bitmap = createBitmap(sizePx, sizePx)

    val canvas = AndroidCanvas(bitmap)

    if (drawable is AdaptiveIconDrawable) {
        drawable.background?.let { background ->
            background.setBounds(0, 0, sizePx, sizePx)
            background.draw(canvas)
        }

        drawable.foreground?.let { foreground ->
            val expandedSize = (sizePx * 1.18f).roundToInt()

            val offset = (sizePx - expandedSize) / 2

            foreground.setBounds(
                offset,
                offset,
                offset + expandedSize,
                offset + expandedSize,
            )

            foreground.draw(canvas)
        }
    } else {
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
    }

    val iconBitmap = addDarkBackdropIfTransparent(bitmap)
    if (!roundCorners) return iconBitmap.asImageBitmap()

    val roundedBitmap = createBitmap(sizePx, sizePx)

    val roundedCanvas = AndroidCanvas(roundedBitmap)

    val roundedPaint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader =
                BitmapShader(
                    iconBitmap,
                    Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP,
                )
        }

    val bounds =
        RectF(
            0f,
            0f,
            sizePx.toFloat(),
            sizePx.toFloat(),
        )

    val cornerRadius = sizePx * 0.11f

    roundedCanvas.drawRoundRect(
        bounds,
        cornerRadius,
        cornerRadius,
        roundedPaint,
    )

    roundedPaint.shader = null
    iconBitmap.recycle()

    return roundedBitmap.asImageBitmap()
}

private fun addDarkBackdropIfTransparent(bitmap: android.graphics.Bitmap): android.graphics.Bitmap {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val transparentPixels = pixels.count { AndroidColor.alpha(it) < 250 }
    if (transparentPixels * 100 <= pixels.size * 3) return bitmap

    val backedBitmap = createBitmap(bitmap.width, bitmap.height)
    val canvas = AndroidCanvas(backedBitmap)
    canvas.drawColor(AndroidColor.BLACK)
    canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    bitmap.recycle()
    return backedBitmap
}

internal fun renderShortcutIcon(
    context: Context,
    shortcut: ShortcutInfo,
    sizePx: Int,
    roundCorners: Boolean = true,
): ImageBitmap? =
    runCatching {
        val drawable = context.getSystemService(LauncherApps::class.java)
            .getShortcutIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)
            ?: return@runCatching null
        renderLauncherStyleIcon(drawable, sizePx, roundCorners)
    }.getOrNull()

/** Returns shortcuts published to the active launcher after the user pinned them. */
internal fun queryPinnedLauncherShortcuts(
    context: Context,
    packageName: String? = null,
    shortcutId: String? = null,
): List<ShortcutInfo> =
    queryPlatformPinnedLauncherShortcuts(context, packageName, shortcutId)
        .filter {
            LauncherCreatedShortcutRegistry.contains(context, it.`package`, it.id)
        }

private fun queryPlatformPinnedLauncherShortcuts(
    context: Context,
    packageName: String? = null,
    shortcutId: String? = null,
): List<ShortcutInfo> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return emptyList()
    return runCatching {
        val query = LauncherApps.ShortcutQuery()
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        packageName?.let(query::setPackage)
        shortcutId?.let { query.setShortcutIds(listOf(it)) }
        context.getSystemService(LauncherApps::class.java)
            .getShortcuts(query, android.os.Process.myUserHandle())
            .orEmpty()
            .filter { it.isEnabled && it.isPinned }
    }.getOrDefault(emptyList())
}

/** Lists manifest and dynamic shortcuts published by an app for this launcher. */
internal fun queryPublishedLauncherShortcuts(
    context: Context,
    packageName: String,
): List<ShortcutInfo> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return emptyList()
    return runCatching {
        val launcherApps = context.getSystemService(LauncherApps::class.java)
        if (!launcherApps.hasShortcutHostPermission()) return@runCatching emptyList()
        val query = LauncherApps.ShortcutQuery()
            .setPackage(packageName)
            .setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
            )
        launcherApps.getShortcuts(query, android.os.Process.myUserHandle())
            .orEmpty()
            .asSequence()
            .filter { it.isEnabled && it.`package` == packageName }
            .distinctBy { it.id }
            .sortedWith(
                compareBy<ShortcutInfo> { if (it.isDeclaredInManifest) 0 else 1 }
                    .thenBy { it.rank },
            )
            .toList()
    }.getOrDefault(emptyList())
}

/** Pins a published shortcut without replacing shortcuts already pinned by Galaxy Switch. */
internal fun addPublishedShortcutToLauncher(
    context: Context,
    shortcut: ShortcutInfo,
): Boolean = runCatching {
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    check(launcherApps.hasShortcutHostPermission())
    val pinnedQuery = LauncherApps.ShortcutQuery()
        .setPackage(shortcut.`package`)
        .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
    val existingIds = launcherApps.getShortcuts(pinnedQuery, shortcut.userHandle)
        .orEmpty()
        .filter { it.isPinned }
        .map { it.id }
    launcherApps.pinShortcuts(
        shortcut.`package`,
        (existingIds + shortcut.id).distinct(),
        shortcut.userHandle,
    )
    LauncherCreatedShortcutRegistry.remember(context, shortcut.`package`, shortcut.id)
    true
}.getOrDefault(false)

internal fun loadPublishedLauncherShortcutEntries(
    context: Context,
    packageName: String,
): List<PublishedLauncherShortcut> {
    val appContext = context.applicationContext
    val density = appContext.resources.displayMetrics.density
    val pinnedIds = queryPlatformPinnedLauncherShortcuts(appContext, packageName)
        .asSequence()
        .filter { it.`package` == packageName }
        .map { it.id }
        .toSet()
    return queryPublishedLauncherShortcuts(appContext, packageName).map { shortcut ->
        PublishedLauncherShortcut(
            info = shortcut,
            icon = renderShortcutIcon(
                appContext,
                shortcut,
                (72f * density).roundToInt().coerceAtLeast(1),
                roundCorners = false,
            ),
            addedToLauncher = shortcut.id in pinnedIds,
        )
    }
}

internal fun findPinnedLauncherShortcut(
    context: Context,
    packageName: String,
    shortcutId: String,
): ShortcutInfo? = queryPinnedLauncherShortcuts(context, packageName, shortcutId).firstOrNull()

/** Removes only the shortcut pinned by Galaxy Switch, keeping its provider app installed. */
internal fun removePinnedLauncherShortcut(
    context: Context,
    packageName: String,
    shortcutId: String,
): Boolean = runCatching {
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val pinnedShortcuts = queryPlatformPinnedLauncherShortcuts(context, packageName)
    val shortcut = pinnedShortcuts.firstOrNull { it.`package` == packageName && it.id == shortcutId }
    if (shortcut != null) {
        val otherPinnedIds = pinnedShortcuts
            .filter { it.`package` == packageName && it.id != shortcutId }
            .map { it.id }
        launcherApps.pinShortcuts(packageName, otherPinnedIds, shortcut.userHandle)
    }
    // Clear stale local state even if Android has already removed the pinned shortcut.
    LauncherCreatedShortcutRegistry.forget(context, packageName, shortcutId)
    true
}.getOrDefault(false)

internal fun launchLauncherShortcut(context: Context, shortcut: ShortcutInfo): Boolean =
    runCatching {
        context.getSystemService(LauncherApps::class.java)
            .startShortcut(shortcut.`package`, shortcut.id, null, null, shortcut.userHandle)
        true
    }.getOrDefault(false)

internal fun launchPinnedLauncherShortcut(
    context: Context,
    packageName: String,
    shortcutId: String,
): Boolean = findPinnedLauncherShortcut(context, packageName, shortcutId)
    ?.let { launchLauncherShortcut(context, it) } ?: false

@Suppress("DEPRECATION")
private fun loadLauncherApps(context: Context, includeHidden: Boolean = false): List<LauncherApp> {
    val manager = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    val results =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(0L),
            )
        } else {
            manager.queryIntentActivities(intent, 0)
        }

    val launcherApps = results
        .asSequence()
        .filter { it.activityInfo.packageName != context.packageName }
        .filter { result ->
            val appInfo = result.activityInfo.applicationInfo
            val id = "app:${appInfo.packageName}"
            if (LauncherItemMetadata.isHidden(context, id)) includeHidden
            else
                !LauncherItemMetadata.isGame(
                    context,
                    id,
                    appInfo.category == android.content.pm.ApplicationInfo.CATEGORY_GAME,
                )
        }
        .distinctBy { it.activityInfo.packageName }
        .map {
            LauncherApp(
                packageName = it.activityInfo.packageName,
                name = it.loadLabel(manager).toString(),
            )
        }
        .toList()

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return launcherApps.sortedBy { it.name.lowercase() }
    val shortcutItems = queryPinnedLauncherShortcuts(context)
        .asSequence()
        .filter { it.`package` != context.packageName }
        .filter { shortcut ->
            val id = "shortcut:${shortcut.`package`}:${shortcut.id}"
            if (LauncherItemMetadata.isHidden(context, id)) includeHidden
            else !LauncherItemMetadata.isGame(context, id, false)
        }
        .map { shortcut ->
            LauncherApp(
                packageName = shortcut.`package`,
                name = shortcut.shortLabel?.toString()?.takeIf(String::isNotBlank)
                    ?: shortcut.longLabel?.toString()?.takeIf(String::isNotBlank)
                    ?: shortcut.id,
                shortcut = shortcut,
            )
        }
        .toList()

    return (launcherApps + shortcutItems).distinctBy { it.itemId }.sortedBy { it.name.lowercase() }
}

// BLOQUE: CUADRÍCULA: MEDIDAS, POSICIONES Y NAVEGACIÓN
@Composable
fun ApplicationsScreen(onBack: () -> Unit = {}, active: Boolean = true) {
    val u = designUnit()
    val feed by PanelNotifications.feed.collectAsState()
    val notifyingPackages = remember(feed) {
        feed.orEmpty().filterNot { isPanelMessage(it.notification) }.mapTo(mutableSetOf()) { it.packageName }
    }
    val context = LocalContext.current
    val outlineColor = LocalLauncherOutlineColor.current
    var catalogRefresh by remember { mutableIntStateOf(0) }
    var showHidden by remember { mutableStateOf(false) }
    var apps by remember(context) { mutableStateOf(cachedLauncherApps.orEmpty()) }
    val requestLaunch = LocalGameLaunch.current
    fun refreshCatalog() {
        invalidateLauncherCatalogCaches()
        catalogRefresh++
    }
    androidx.compose.runtime.DisposableEffect(context) {
        val launcherService = context.getSystemService(LauncherApps::class.java)
        val callback = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: android.os.UserHandle) = refreshCatalog()
            override fun onPackageAdded(packageName: String, user: android.os.UserHandle) = refreshCatalog()
            override fun onPackageChanged(packageName: String, user: android.os.UserHandle) = refreshCatalog()
            override fun onPackagesAvailable(packageNames: Array<out String>, user: android.os.UserHandle, replacing: Boolean) = refreshCatalog()
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: android.os.UserHandle, replacing: Boolean) = refreshCatalog()
            override fun onPackagesSuspended(packageNames: Array<out String>, user: android.os.UserHandle) = refreshCatalog()
            override fun onPackagesUnsuspended(packageNames: Array<out String>, user: android.os.UserHandle) = refreshCatalog()
            override fun onShortcutsChanged(
                packageName: String,
                shortcuts: MutableList<ShortcutInfo>,
                user: android.os.UserHandle,
            ) = refreshCatalog()
        }
        launcherService.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose { launcherService.unregisterCallback(callback) }
    }
    fun toggleHidden() {
        LauncherAudio.play(context, LauncherSound.CONFIRM)
        showHidden = !showHidden
    }

    LaunchedEffect(context, catalogRefresh, showHidden) {
        if (!showHidden) {
            preloadLauncherApplications(context)
            apps = cachedLauncherApps.orEmpty()
        } else {
            apps = withContext(Dispatchers.IO) {
                val installed = loadLauncherApps(context, includeHidden = true)
                    .filter { LauncherItemMetadata.isHidden(context, it.itemId) }
                val additionalIcons =
                    installed
                        .filter { it.itemId !in cachedApplicationIcons }
                        .mapNotNull { app ->
                            val icon = app.shortcut?.let {
                                renderShortcutIcon(context, it, 192, roundCorners = false)
                            } ?: renderExpandedLauncherIcon(
                                context,
                                app.packageName,
                                192,
                                roundCorners = false,
                            )
                            icon?.let { app.itemId to it }
                        }
                        .toMap()
                cachedApplicationIcons = cachedApplicationIcons + additionalIcons
                (installed + loadHiddenRomDetails(context).map {
                    LauncherApp(it.id, it.title, it)
                }).sortedBy { it.name.lowercase() }
            }
        }
    }

    // Dos filas y cinco columnas por bloque visible.
    val rowsCount = 2
    val columnsPerView = 5

    // Ordena las aplicaciones para que cada bloque tenga
    // cinco aplicaciones arriba y cinco debajo.
    val gridApps =
        remember(apps, showHidden, catalogRefresh) {
            apps.filter { LauncherItemMetadata.isHidden(context, it.itemId) == showHidden }
                .chunked(rowsCount * columnsPerView).flatMap { page ->
                buildList {
                    for (column in 0 until columnsPerView) {
                        page.getOrNull(column)?.let { add(it) }
                        page.getOrNull(column + columnsPerView)?.let { add(it) }
                    }
                }
            }
        }

    // Mantiene páginas completas de cinco columnas y añade la última posición posible
    // como página final. Así el último avance y el retroceso correspondiente son espejo.
    val gridPageStartColumns = remember(gridApps.size) {
        val lastColumn = (gridApps.size - 1) / rowsCount
        val lastPageStart = (lastColumn - columnsPerView + 1).coerceAtLeast(0)
        buildList {
            add(0)
            var column = columnsPerView
            while (column < lastPageStart) {
                add(column)
                column += columnsPerView
            }
            if (lastPageStart > last()) add(lastPageStart)
        }
    }

    var selectedIndex by
        remember { mutableIntStateOf(0) }
    var selectedDetails by remember { mutableStateOf<LauncherItemDetails?>(null) }
    var selectedDetailsInitialCategory by remember { mutableIntStateOf(0) }
    var artworkReload by remember { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val appBounce = rememberTileBounce<String>(active)
    fun openDetails(app: LauncherApp, initialCategory: Int = 0) {
        selectedDetailsInitialCategory =
            if (app.romDetails == null && initialCategory == 4) 4 else 0
        LauncherAudio.play(context, LauncherSound.WINDOW, fallback = LauncherSound.CONFIRM)
        selectedDetails =
            app.romDetails
                ?: LauncherItemDetails(
                    id = app.itemId,
                    title = LauncherItemMetadata.title(context, app.itemId, app.name),
                    packageName = app.packageName,
                    icon = cachedApplicationIcons[app.itemId]
                        ?: LauncherItemMetadata.loadArtworkBitmap(context, app.itemId),
                )
    }

    fun openApp(app: LauncherApp) {
        if (!active) return
        appBounce.confirm(
            app.packageName,
            onStart = {
                LauncherAudio.play(
                    context,
                    if (app.romDetails == null) LauncherSound.APP else LauncherSound.GAME,
                )
            },
        ) {
            val rom = app.romDetails
            if (rom == null) {
                val shortcut = app.shortcut
                if (shortcut != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    launchLauncherShortcut(context, shortcut)
                } else launchInstalledApp(context, app.packageName)
            }
            else {
                val launch: (((String) -> Unit)?) -> Boolean = { target ->
                    if (rom.vitaTitleId != null && !rom.emulatorPackage.isNullOrBlank())
                        launchVitaGameExternally(context, rom.emulatorPackage, rom.vitaTitleId)
                    else
                        rom.uri?.let {
                            launchRomInExternalEmulator(context, it, rom.emulatorPackage, target)
                        } ?: false
                }
                if (requestLaunch != null)
                    requestLaunch(
                        GameLaunchRequest(rom.id, rom.title, rom.icon, rom.emulatorPackage, launch)
                    )
                else launch(null)
            }
        }
    }
    var navigationJob by remember { mutableStateOf<Job?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { navigationJob?.cancel() }
    }

    val gridState = rememberLazyGridState()
    var requestedGridColumn by remember(gridApps.size) { mutableIntStateOf(0) }

    val focusRequesters =
        remember(gridApps) {
            gridApps.associate {
                it.itemId to FocusRequester()
            }
        }
    fun moveGridPage(step: Int) {
        if (!active || gridApps.isEmpty() || gridPageStartColumns.size < 2) return
        val currentPage =
            gridPageStartColumns.indexOfLast { it <= requestedGridColumn }.coerceAtLeast(0)
        val targetPage = (currentPage + step).coerceIn(0, gridPageStartColumns.lastIndex)
        if (targetPage == currentPage) return
        val targetColumn = gridPageStartColumns[targetPage]
        navigationJob?.cancel()
        requestedGridColumn = targetColumn
        LauncherAudio.play(context, LauncherSound.NAVIGATION)
        navigationJob = scope.launch {
            val firstVisibleColumn = gridState.firstVisibleItemIndex / rowsCount
            val layout = gridState.layoutInfo
            val itemWidth = layout.visibleItemsInfo.firstOrNull()?.size?.width?.toFloat()
            val columnPitch = itemWidth?.plus(layout.mainAxisItemSpacing)
            if (columnPitch != null && columnPitch > 0f) {
                val distance =
                    (targetColumn - firstVisibleColumn) * columnPitch -
                        gridState.firstVisibleItemScrollOffset
                if (abs(distance) > .5f) {
                    gridState.animateScrollBy(
                        distance,
                        tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    )
                }
            } else {
                gridState.animateScrollToItem(targetColumn * rowsCount)
            }
            // La columna solicitada es la página lógica. No la reemplaces por el primer
            // elemento visible durante el último frame: el grid puede reportar todavía
            // la página anterior y dejar encendida la flecha derecha o romper el retorno.
            val visibleIndex = gridState.firstVisibleItemIndex
            gridApps.getOrNull(visibleIndex)?.let {
                focusRequesters[it.itemId]?.requestFocus()
            }
        }
    }

    // Conserva la aplicación seleccionada; si desaparece, elige su vecina más cercana.
    var previousGridIds by remember { mutableStateOf(gridApps.map { it.itemId }) }
    LaunchedEffect(gridApps) {
        val selectedId = previousGridIds.getOrNull(selectedIndex)
        val retainedIndex = gridApps.indexOfFirst { it.itemId == selectedId }
        selectedIndex = if (retainedIndex >= 0) retainedIndex else selectedIndex.coerceIn(0, maxOf(0, gridApps.lastIndex))
        previousGridIds = gridApps.map { it.itemId }
        if (gridApps.isEmpty()) return@LaunchedEffect
        gridState.scrollToItem(selectedIndex)
        requestedGridColumn = gridState.firstVisibleItemIndex / rowsCount
        androidx.compose.runtime.withFrameNanos {}
        focusRequesters[gridApps[selectedIndex].itemId]?.requestFocus()
    }

    val controllerKeys = Modifier.controllerKeyInput { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else if (event.key == Key.ButtonThumbRight) {
            toggleHidden()
            true
        } else if (gridApps.isEmpty()) {
            true
        } else {
            val currentIndex =
                selectedIndex.coerceIn(
                    0,
                    gridApps.lastIndex,
                )

            val currentRow = currentIndex % rowsCount

            val targetIndex =
                when (event.key) {
                    Key.DirectionLeft -> {
                        if (currentIndex >= rowsCount) {
                            currentIndex - rowsCount
                        } else {
                            currentIndex
                        }
                    }

                    Key.DirectionRight -> {
                        if (currentIndex + rowsCount < gridApps.size) {
                            currentIndex + rowsCount
                        } else {
                            currentIndex
                        }
                    }

                    Key.DirectionUp -> {
                        if (currentRow == 1) {
                            currentIndex - 1
                        } else {
                            currentIndex
                        }
                    }

                    Key.DirectionDown -> {
                        if (currentRow == 0 && currentIndex + 1 < gridApps.size) {
                            currentIndex + 1
                        } else {
                            currentIndex
                        }
                    }

                    Key.Enter,
                    Key.DirectionCenter,
                    Key.ButtonA -> {
                        val app = gridApps[currentIndex]
                        openApp(app)

                        return@controllerKeyInput true
                    }
                    Key.ButtonX -> {
                        val app = gridApps[currentIndex]
                        openDetails(app)
                        return@controllerKeyInput true
                    }

                    else -> {
                        return@controllerKeyInput false
                    }
                }

            if (targetIndex != currentIndex) {
                selectedIndex = targetIndex

                navigationJob?.cancel()
                navigationJob = scope.launch {
                    if (gridApps.size > rowsCount * columnsPerView) {
                        gridState.revealGridItem(targetIndex, rowsCount, uniformMotion = true)
                    }
                    requestedGridColumn = gridState.firstVisibleItemIndex / rowsCount
                    androidx.compose.runtime.withFrameNanos {}

                    focusRequesters[gridApps[targetIndex].itemId]?.requestFocus()
                }
            }

            true
        }
    }
    Box(modifier = Modifier.fillMaxSize().then(controllerKeys).controllerEntryFocus()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(bottom = (132 * u).dp),
            verticalArrangement = Arrangement.spacedBy((20 * u).dp),
        ) {
            LauncherSectionHeader("Aplicaciones", R.drawable.dock_applications)

            BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                val gridFraction = .72f
                val horizontalInset = 8.dp
                val horizontalGap = 4.dp
                val cellWidth = with(androidx.compose.ui.platform.LocalDensity.current) {
                    val viewport = kotlin.math.round(constraints.maxWidth * gridFraction).toInt()
                    val available = viewport - horizontalInset.roundToPx() * 2 -
                        horizontalGap.roundToPx() * (columnsPerView - 1)
                    (available / columnsPerView).coerceAtLeast(1).toDp()
                }
                val visiblePageIndex =
                    gridPageStartColumns.indexOfLast { it <= requestedGridColumn }.coerceAtLeast(0)
                LazyHorizontalGrid(
                    rows = GridCells.Fixed(rowsCount),
                    state = gridState,
                    userScrollEnabled = false,
                    modifier =
                        Modifier.align(Alignment.Center)
                            .controllerState("applications-grid", showHidden)
                            .fillMaxWidth(gridFraction)
                            .fillMaxHeight(.9f)
                            .pointerInput(active, gridApps.size) {
                                var dragDistance = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { dragDistance = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        dragDistance += dragAmount
                                        change.consume()
                                    },
                                    onDragEnd = {
                                        val threshold = with(this) { 72.dp.toPx() }
                                        if (active && abs(dragDistance) >= threshold) {
                                            moveGridPage(if (dragDistance < 0f) 1 else -1)
                                        }
                                    },
                                    onDragCancel = { dragDistance = 0f },
                                )
                            },
                    contentPadding =
                        PaddingValues(
                            horizontal = horizontalInset,
                            vertical = 8.dp,
                        ),
                    horizontalArrangement =
                        Arrangement.spacedBy(horizontalGap, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(
                        items = gridApps,
                        key = { _, app -> app.itemId },
                        contentType = { _, _ -> "app-icon" },
                    ) { index, app ->
                        val icon = app.romDetails?.icon
                            ?: cachedApplicationIcons[app.itemId]
                            ?: LauncherItemMetadata.loadArtworkBitmap(context, app.itemId)

                        val selected = selectedIndex == index
                        val iconTileSize =
                            minOf(
                                78.dp,
                                (cellWidth - (24 * u).dp).coerceAtLeast(1.dp),
                            )
                        val cornerRadius = iconTileSize * (25f / 384f)
                        val shape = RoundedCornerShape(cornerRadius)
                        val cardSurface = MaterialTheme.colorScheme.surface.toArgb()
                        val focusRequester = focusRequesters.getValue(app.itemId)

                        Column(
                            modifier =
                                Modifier.width(cellWidth)
                                    .controllerState("applications-entry-$index", selected)
                                    .fillMaxSize()
                                    .focusRequester(focusRequester)
                                    .onFocusChanged {
                                        if (it.isFocused) {
                                            selectedIndex = index
                                        }
                                    }
                                    .launcherCombinedClickable(
                                        sound = LauncherSound.NAVIGATION,
                                        onLongClickLabel = "Ver accesos directos",
                                        onClick = {
                                            selectedIndex = index
                                            focusRequester.requestFocus()
                                        },
                                        onLongClick = {
                                            if (app.romDetails == null) {
                                                selectedIndex = index
                                                openDetails(app, initialCategory = 4)
                                            }
                                        },
                                    ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier =
                                    Modifier.size(iconTileSize)
                                        .tileBounce(appBounce, app.itemId)
                                        .drawBehind {
                                            val shadowScale = size.minDimension / 384f
                                            drawLauncherCardShadow(
                                                drawContext.canvas.nativeCanvas,
                                                RectF(0f, 0f, size.width, size.height),
                                                25f * shadowScale,
                                                shadowScale,
                                                cardSurface,
                                            )
                                        }
                                        .drawWithContent {
                                            drawContent()
                                            if (selected) {
                                                drawNavigationRing(outlineColor, cornerRadius.toPx())
                                            }
                                        },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (app.romDetails != null && icon == null) Box(
                                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant, shape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("ROM", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                LauncherItemArtwork(
                                    itemId = app.itemId,
                                    fallback = icon,
                                    fallbackArtworkUri =
                                        cachedApplicationArtworkUris[app.itemId],
                                    reloadToken = artworkReload,
                                    contentDescription = app.name,
                                    modifier = Modifier.fillMaxSize().clip(shape),
                                    contentScale = ContentScale.FillBounds,
                                )
                                if (app.romDetails == null && app.packageName in notifyingPackages)
                                    LauncherNoticeDot(Modifier.align(Alignment.TopEnd))
                            }

                            Text(
                                text =
                                    LauncherItemMetadata.title(
                                        context,
                                        app.itemId,
                                        app.name,
                                    ),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (visiblePageIndex > 0) {
                    Box(
                        Modifier.align(Alignment.CenterStart).fillMaxWidth((1f - gridFraction) / 2),
                        contentAlignment = Alignment.Center,
                    ) {
                        AppGridPageButton(forward = false) { moveGridPage(-1) }
                    }
                }
                if (visiblePageIndex < gridPageStartColumns.lastIndex) {
                    Box(
                        Modifier.align(Alignment.CenterEnd).fillMaxWidth((1f - gridFraction) / 2),
                        contentAlignment = Alignment.Center,
                    ) {
                        AppGridPageButton(forward = true) { moveGridPage(1) }
                    }
                }
            }
            selectedDetails?.let { details ->
                LauncherItemDetailsWindow(
                    item = details,
                    initialCategory = selectedDetailsInitialCategory,
                    playWindowSound = false,
                    onDismiss = { selectedDetails = null },
                    onMetadataChanged = { artworkReload++ },
                    onCatalogChanged = {
                        invalidateLauncherCatalogCaches()
                        catalogRefresh++
                    },
                )
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            PageControllerHints(
                hints =
                    buildList {
                        add(
                            "R3" to if (showHidden) "Mostrar no ocultos" else "Mostrar ocultos",
                        )
                        add("X" to "Información")
                        add("B" to "Atrás")
                        add("A" to "Abrir")
                    },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                onHintClick = { button ->
                    val app = gridApps.getOrNull(selectedIndex)
                    when (button) {
                        "R3" -> toggleHidden()
                        "B" -> onBack()
                        "A" -> app?.let(::openApp)
                        "X" -> app?.let(::openDetails)
                    }
                },
            )
        }
    }
}

@Composable
internal fun PublishedShortcutsWindow(
    appName: String,
    shortcuts: List<PublishedLauncherShortcut>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    onLaunch: (PublishedLauncherShortcut) -> Unit,
    onAdd: (PublishedLauncherShortcut) -> Unit,
    onDismiss: () -> Unit,
) {
    val u = designUnit()
    val outlineColor = LocalLauncherOutlineColor.current
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val safeSelectedIndex = selectedIndex.coerceIn(0, shortcuts.lastIndex.coerceAtLeast(0))

    LaunchedEffect(safeSelectedIndex, shortcuts.size) {
        if (shortcuts.isNotEmpty()) listState.revealListItem(safeSelectedIndex)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ImmersiveDialogChrome(playWindowSound = false)
        Surface(
            modifier = Modifier.width((1680 * u).dp)
                .controllerEntryFocus()
                .controllerKeyInput { event ->
                    if (event.type != KeyEventType.KeyDown) false
                    else when (event.key) {
                        Key.DirectionUp -> {
                            onSelectedIndexChange((safeSelectedIndex - 1).coerceAtLeast(0))
                            true
                        }
                        Key.DirectionDown -> {
                            onSelectedIndexChange((safeSelectedIndex + 1).coerceAtMost(shortcuts.lastIndex))
                            true
                        }
                        Key.ButtonA, Key.Enter, Key.DirectionCenter -> {
                            shortcuts.getOrNull(safeSelectedIndex)?.let(onLaunch)
                            true
                        }
                        Key.ButtonY -> {
                            shortcuts.getOrNull(safeSelectedIndex)?.let(onAdd)
                            true
                        }
                        Key.ButtonB, Key.Back, Key.Escape -> {
                            onDismiss()
                            true
                        }
                        else -> false
                    }
                },
            shape = RoundedCornerShape((24 * u).dp),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding((32 * u).dp),
                verticalArrangement = Arrangement.spacedBy((18 * u).dp),
            ) {
                Text(
                    "Accesos directos de $appName",
                    fontSize = (44 * u).designSp(),
                    lineHeight = (54 * u).designSp(),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val visibleShortcutRows = shortcuts.size.coerceAtLeast(1).coerceAtMost(4)
                val listHeight =
                    (176 * visibleShortcutRows + 8).coerceAtLeast(620)
                androidx.compose.foundation.lazy.LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().height((listHeight * u).dp),
                    contentPadding = PaddingValues(
                        horizontal = (20 * u).dp,
                        vertical = (10 * u).dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy((12 * u).dp),
                ) {
                    lazyItemsIndexed(shortcuts, key = { _, entry -> "${entry.info.`package`}:${entry.info.id}" }) { index, entry ->
                        val selected = index == safeSelectedIndex
                        val rowShape = RoundedCornerShape((16 * u).dp)
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = (12 * u).dp, vertical = (8 * u).dp)
                                .drawWithContent {
                                    drawContent()
                                    if (selected) drawNavigationRing(outlineColor, (18 * u).dp.toPx())
                                }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface, rowShape)
                                    .launcherCombinedClickable(
                                        sound = LauncherSound.NAVIGATION,
                                        onClickLabel = "Abrir ${entry.info.shortLabel ?: entry.info.id}",
                                        onLongClickLabel = "Añadir a Aplicaciones",
                                        onClick = {
                                            onSelectedIndexChange(index)
                                            onLaunch(entry)
                                        },
                                        onLongClick = {
                                            onSelectedIndexChange(index)
                                            onAdd(entry)
                                        },
                                    )
                                    .padding(horizontal = (24 * u).dp, vertical = (18 * u).dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy((24 * u).dp),
                            ) {
                                val iconModifier = Modifier.size((112 * u).dp)
                                    .clip(RoundedCornerShape((12 * u).dp))
                                if (entry.icon != null) {
                                    Image(
                                        bitmap = entry.icon,
                                        contentDescription = null,
                                        modifier = iconModifier,
                                        contentScale = ContentScale.Fit,
                                    )
                                } else {
                                    Box(
                                        modifier = iconModifier.background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("↗", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy((3 * u).dp),
                                ) {
                                    Text(
                                        entry.info.shortLabel?.toString()
                                            ?.takeIf(String::isNotBlank)
                                            ?: entry.info.longLabel?.toString()
                                            ?.takeIf(String::isNotBlank)
                                            ?: entry.info.id,
                                        fontSize = (34 * u).designSp(),
                                        lineHeight = (42 * u).designSp(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        "Mantén pulsado para añadirlo",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = (26 * u).designSp(),
                                        lineHeight = (32 * u).designSp(),
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f),
                                    )
                                }
                                Surface(
                                    modifier = Modifier.width((180 * u).dp)
                                        .focusProperties { canFocus = false }
                                        .semantics {
                                            contentDescription = if (entry.addedToLauncher)
                                                "Acceso ya añadido" else "Añadir acceso a Aplicaciones"
                                        }
                                        .launcherClickable(
                                            enabled = !entry.addedToLauncher,
                                            role = Role.Button,
                                            onClick = {
                                                onSelectedIndexChange(index)
                                                onAdd(entry)
                                            },
                                        ),
                                    shape = RoundedCornerShape((12 * u).dp),
                                    color = if (entry.addedToLauncher)
                                        MaterialTheme.colorScheme.surfaceVariant
                                    else MaterialTheme.colorScheme.primary,
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding((12 * u).dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            if (entry.addedToLauncher) "Añadido" else "Añadir",
                                            maxLines = 1,
                                            fontSize = (27 * u).designSp(),
                                            lineHeight = (33 * u).designSp(),
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (entry.addedToLauncher)
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            else MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                                }
                            }
                        }
                    }

                ControllerHints(
                    hints = listOf("A" to "Abrir", "Y" to "Añadir", "B" to "Cerrar"),
                    modifier = Modifier.align(Alignment.End),
                ) { button ->
                    val selected = shortcuts.getOrNull(safeSelectedIndex)
                    when (button) {
                        "A" -> selected?.let(onLaunch)
                        "Y" -> selected?.let(onAdd)
                        "B" -> onDismiss()
                    }
                }
            }
        }
    }
}

// BLOQUE: BOTONES TÁCTILES DE CAMBIO DE PÁGINA
@Composable
private fun AppGridPageButton(forward: Boolean, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurface
    val description =
        if (forward) "Más aplicaciones a la derecha" else "Más aplicaciones a la izquierda"
    androidx.compose.material3.Surface(
        modifier =
            Modifier.size(44.dp)
                .focusProperties { canFocus = false }
                .semantics { contentDescription = description }
                .launcherClickable(role = Role.Button, onClick = onClick),
        shape = androidx.compose.foundation.shape.CircleShape,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(12.dp)) {
                val base = if (forward) 0f else size.width
                val tip = if (forward) size.width else 0f
                drawPath(
                    Path().apply {
                        moveTo(base, 0f)
                        lineTo(tip, size.height / 2)
                        lineTo(base, size.height)
                        close()
                    },
                    tint,
                )
            }
        }
    }
}
