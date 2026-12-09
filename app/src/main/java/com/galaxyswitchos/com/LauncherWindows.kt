package com.galaxyswitchos.com

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.chooser.ChooserResult
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.core.net.toUri
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// region VENTANA DE DETALLES Y DATOS DEL ELEMENTO
internal data class LauncherItemDetails(
    val id: String,
    val title: String,
    val packageName: String? = null,
    val uri: Uri? = null,
    val emulatorPackage: String? = null,
    val vitaTitleId: String? = null,
    val icon: ImageBitmap? = null,
    val console: String? = null,
)

internal object LauncherItemMetadata {
    private const val PREFS = "launcher_item_metadata"
    var artworkVersion by mutableIntStateOf(0)
        private set

    private val artworkCache =
        object : android.util.LruCache<String, ImageBitmap>(32 * 1024) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                ((value.width.toLong() * value.height * 4L) / 1024L).coerceAtLeast(1).toInt()
        }

    fun clearRemovedArtwork() {
        artworkCache.evictAll()
        artworkVersion++
    }

    fun cachedArtwork(uri: Uri?): ImageBitmap? = uri?.let { artworkCache.get(it.toString()) }

    fun loadArtworkUri(context: Context, uri: Uri, forceReload: Boolean = false): ImageBitmap? {
        if (!forceReload)
            cachedArtwork(uri)?.let {
                return it
            }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val options = BitmapFactory.Options().apply { inSampleSize = 1 }
            while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 1024) options
                .inSampleSize *= 2
            val decoded =
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }
            decoded?.let { bitmap ->
                val longest = maxOf(bitmap.width, bitmap.height)
                if (longest > 512) {
                    val resized =
                        bitmap.scale(
                            (bitmap.width * 512f / longest).toInt().coerceAtLeast(1),
                            (bitmap.height * 512f / longest).toInt().coerceAtLeast(1),
                        )
                    if (resized !== bitmap) bitmap.recycle()
                    resized.asImageBitmap()
                } else bitmap.asImageBitmap()
            }
        }
            .getOrNull()
            ?.also { artworkCache.put(uri.toString(), it) }
    }

    fun title(context: Context, id: String, default: String): String =
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("title:$id", null)
            ?.trim()
            ?.takeIf(String::isNotBlank) ?: default.trim()

    fun saveTitle(context: Context, id: String, title: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString("title:$id", title)
        }
    }

    fun artworkUri(context: Context, id: String): Uri? =
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("art:$id", null)
            ?.let(Uri::parse)

    fun loadArtworkBitmap(context: Context, id: String): ImageBitmap? =
        artworkUri(context, id)?.let { uri -> loadArtworkUri(context, uri) }

    fun saveArtwork(
        context: Context,
        id: String,
        uri: Uri,
        bitmap: ImageBitmap? = cachedArtwork(uri),
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString("art:$id", uri.toString())
        }
        bitmap?.let {
            artworkCache.put(uri.toString(), it)
            updateLibraryArtwork(id, uri, it)
            updateApplicationArtwork(id, uri, it)
        } ?: invalidateLibraryEntries()
        artworkVersion++
    }

    fun isHidden(context: Context, id: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("hidden:$id", false)

    fun setHidden(context: Context, id: String, hidden: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean("hidden:$id", hidden)
        }
    }

    fun isSystemGame(context: Context, packageName: String): Boolean = runCatching {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        info.category == android.content.pm.ApplicationInfo.CATEGORY_GAME
    }
        .getOrDefault(false)

    fun isGame(context: Context, id: String, defaultValue: Boolean): Boolean {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "game:$id"
        return if (preferences.contains(key)) preferences.getBoolean(key, defaultValue)
        else defaultValue
    }

    fun setGame(context: Context, id: String, defaultValue: Boolean, isGame: Boolean) {
        val wasGame = this.isGame(context, id, defaultValue)
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        preferences.edit {
            if (isGame == defaultValue) remove("game:$id") else putBoolean("game:$id", isGame)
        }
        if (!isGame) RecentLibraryItems.remove(context, id)
        else if (!wasGame && (id.startsWith("app:") || id.startsWith("shortcut:")))
            RecentLibraryItems.markRomImportsPending(context, setOf(id))
    }
}

internal fun invalidateLauncherCatalogCaches() {
    invalidateLauncherApplicationsCache()
    invalidateLibraryEntries()
    LauncherCatalogRevision.value++
}

/** Lets Home and Library refresh together when a title changes classification or metadata. */
internal object LauncherCatalogRevision {
    var value by mutableIntStateOf(0)
}

private data class ArtworkLoadState(
    val loading: Boolean,
    val bitmap: ImageBitmap?,
    val uri: Uri? = null,
)

@Composable
internal fun rememberLauncherArtwork(
    itemId: String,
    fallback: ImageBitmap?,
    reloadToken: Int = 0,
    fallbackArtworkUri: Uri? = null,
): ImageBitmap? {
    val context = LocalContext.current
    val artworkVersion = LauncherItemMetadata.artworkVersion
    val uri =
        remember(itemId, reloadToken, artworkVersion) {
            LauncherItemMetadata.artworkUri(context, itemId)
        }
    val readyArtwork =
        LauncherItemMetadata.cachedArtwork(uri)
            ?: fallback.takeIf { uri != null && uri == fallbackArtworkUri }
            ?: cachedLibraryArtwork(itemId, uri)
            ?: cachedApplicationArtwork(itemId, uri)
    val artwork by
        produceState(
            initialValue =
                ArtworkLoadState(
                    loading = uri != null && readyArtwork == null,
                    bitmap = readyArtwork,
                    uri = uri,
                ),
            itemId,
            uri,
            reloadToken,
            artworkVersion,
        ) {
            if (uri == null) {
                value = ArtworkLoadState(loading = false, bitmap = null)
            } else {
                val bitmap =
                    readyArtwork
                        ?: withContext(Dispatchers.IO) {
                            LauncherItemMetadata.loadArtworkUri(context, uri)
                        }
                value = ArtworkLoadState(loading = false, bitmap = bitmap, uri = uri)
            }
        }
    val currentArtwork = readyArtwork ?: artwork.bitmap.takeIf { artwork.uri == uri }
    return if (uri == null) fallback else currentArtwork
}

@Composable
internal fun LauncherItemArtwork(
    itemId: String,
    fallback: ImageBitmap?,
    modifier: Modifier = Modifier,
    reloadToken: Int = 0,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackArtworkUri: Uri? = null,
) {
    val image = rememberLauncherArtwork(itemId, fallback, reloadToken, fallbackArtworkUri)
    val context = LocalContext.current
    val version = LauncherItemMetadata.artworkVersion
    val uri =
        remember(itemId, reloadToken, version) { LauncherItemMetadata.artworkUri(context, itemId) }
    if (image != null) {
        if (itemId.startsWith("app:") || itemId.startsWith("shortcut:")) {
            Box(modifier) {
                Box(Modifier.fillMaxSize().background(Color.Black))
                Image(
                    bitmap = image,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = contentScale,
                )
            }
        } else {
            Image(
                bitmap = image,
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale,
            )
        }
    } else if (uri != null) {
        val backdrop =
            if (itemId.startsWith("app:") || itemId.startsWith("shortcut:")) Color.Black
            else MaterialTheme.colorScheme.surfaceVariant
        Box(modifier.background(backdrop))
    }
}

// BLOQUE: DETALLES: CATEGORÍAS, DISTRIBUCIÓN Y ACCIONES
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun LauncherItemDetailsWindow(
    item: LauncherItemDetails,
    initialCategory: Int = 0,
    onDismiss: () -> Unit,
    onMetadataChanged: () -> Unit,
    onCatalogChanged: () -> Unit = {},
    reviewProgress: String = "",
    onReviewNext: (() -> Unit)? = null,
    reviewNextLabel: String = "Siguiente",
    playWindowSound: Boolean = true,
) {
    val context = LocalContext.current
    val u = designUnit()
    val detailsContentScroll = rememberScrollState()
    val outlineColor = LocalLauncherOutlineColor.current
    val isRom = item.id.startsWith("rom:") || item.uri != null
    val isShortcut = item.id.startsWith("shortcut:")
    val supportsPublishedShortcuts =
        item.packageName != null && item.packageName != context.packageName && !isRom
    val uninstallPackage = item.packageName?.takeUnless {
        it == context.packageName || isRom || isShortcut
    }
    val categories = buildList {
        addAll(
            listOf(
            "Ajustes",
            "Arte de juego",
            "Logros de AR",
            "Actividades",
            )
        )
        if (supportsPublishedShortcuts) add("Accesos directos")
    }
    val shortcutCategoryIndex = if (supportsPublishedShortcuts) categories.lastIndex else -1
    var showArtworkWindow by remember(item.id) { mutableStateOf(false) }
    fun openArtworkWindow() {
        LauncherAudio.play(context, LauncherSound.WINDOW, fallback = LauncherSound.CONFIRM)
        showArtworkWindow = true
    }
    var showPublishedShortcutsWindow by remember(item.id) { mutableStateOf(false) }
    var restoreShortcutPickerFocus by remember(item.id) { mutableStateOf(false) }
    var publishedShortcutEntries by remember(item.id) {
        mutableStateOf<List<PublishedLauncherShortcut>>(emptyList())
    }
    var publishedShortcutSelectedIndex by remember(item.id) { mutableIntStateOf(0) }
    var publishedShortcutsLoading by remember(item.id) { mutableStateOf(false) }
    var selectedCategory by remember(item.id, initialCategory) {
        mutableIntStateOf(initialCategory.coerceIn(0, categories.lastIndex))
    }
    var categoryContentFocused by remember(item.id) { mutableStateOf(false) }
    val categoryListState = rememberLazyListState()
    val categoryFocusers = remember(item.id) { List(categories.size) { FocusRequester() } }
    val nameFieldFocusRequester = remember(item.id) { FocusRequester() }
    val artworkActionFocusRequester = remember(item.id) { FocusRequester() }
    val shortcutPickerFocusRequester = remember(item.id) { FocusRequester() }
    val hideItemFocusRequester = remember(item.id) { FocusRequester() }
    val gameClassificationFocusRequester = remember(item.id) { FocusRequester() }
    val scope = rememberCoroutineScope()
    var categoryNavigationJob by remember { mutableStateOf<Job?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { categoryNavigationJob?.cancel() }
    }
    var artworkActionFocused by remember(item.id) { mutableStateOf(false) }
    var shortcutPickerFocused by remember(item.id) { mutableStateOf(false) }
    val removeFocus = remember(item.id) { FocusRequester() }
    var focusedConfigControl by remember(item.id) { mutableStateOf<String?>(null) }
    var hidden by
        remember(item.id) { mutableStateOf(LauncherItemMetadata.isHidden(context, item.id)) }
    val systemGameClassification =
        remember(item.id, item.packageName) {
            if (item.id.startsWith("shortcut:")) false
            else item.packageName?.let { LauncherItemMetadata.isSystemGame(context, it) } ?: false
        }
    var consideredGame by
        remember(item.id) {
            mutableStateOf(LauncherItemMetadata.isGame(context, item.id, systemGameClassification))
        }
    var displayName by
        remember(item.id) {
            mutableStateOf(LauncherItemMetadata.title(context, item.id, item.title))
        }
    var renaming by remember(item.id) { mutableStateOf(false) }
    var nameDraft by remember(item.id) { mutableStateOf(displayName) }
    val nameEditFocusRequester = remember(item.id) { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun openPublishedShortcuts() {
        if (!supportsPublishedShortcuts || publishedShortcutsLoading) return
        publishedShortcutsLoading = true
        scope.launch {
            val entries = withContext(Dispatchers.IO) {
                loadPublishedLauncherShortcutEntries(
                    context.applicationContext,
                    item.packageName.orEmpty(),
                )
            }
            publishedShortcutsLoading = false
            if (entries.isEmpty()) {
                android.widget.Toast.makeText(
                    context,
                    "Esta aplicación no ofrece accesos directos disponibles.",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            } else {
                publishedShortcutEntries = entries
                publishedShortcutSelectedIndex = 0
                LauncherAudio.play(context, LauncherSound.WINDOW, fallback = LauncherSound.CONFIRM)
                showPublishedShortcutsWindow = true
            }
        }
    }
    fun addPublishedShortcut(entry: PublishedLauncherShortcut) {
        if (entry.addedToLauncher) return
        if (addPublishedShortcutToLauncher(context, entry.info)) {
            publishedShortcutEntries = publishedShortcutEntries.map { current ->
                if (current.info.`package` == entry.info.`package` && current.info.id == entry.info.id) {
                    current.copy(addedToLauncher = true)
                } else current
            }
            LauncherAudio.play(context, LauncherSound.SAVE, fallback = LauncherSound.CONFIRM)
            android.widget.Toast.makeText(
                context,
                "Acceso directo añadido a Aplicaciones.",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            onCatalogChanged()
        } else {
            android.widget.Toast.makeText(
                context,
                "No se pudo añadir este acceso directo.",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }
    fun launchPublishedShortcut(entry: PublishedLauncherShortcut) {
        if (launchLauncherShortcut(context, entry.info)) {
            LauncherAudio.play(context, LauncherSound.APP)
            restoreShortcutPickerFocus = true
            showPublishedShortcutsWindow = false
        } else {
            android.widget.Toast.makeText(
                context,
                "No se pudo abrir este acceso directo.",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }
    fun beginRename() {
        if (selectedCategory != 0) return
        nameDraft = displayName
        renaming = true
    }
    fun finishRename(save: Boolean) {
        if (save) {
            displayName = nameDraft.trim().ifBlank { item.title }
            LauncherItemMetadata.saveTitle(context, item.id, displayName)
            LauncherAudio.play(context, LauncherSound.SAVE, fallback = LauncherSound.CONFIRM)
            onMetadataChanged()
        }
        keyboard?.hide()
        renaming = false
        scope.launch {
            androidx.compose.runtime.withFrameNanos {}
            if (selectedCategory == 0) nameFieldFocusRequester.requestFocus()
        }
    }
    LaunchedEffect(renaming) {
        if (renaming) {
            androidx.compose.runtime.withFrameNanos {}
            nameEditFocusRequester.requestFocus()
            keyboard?.show()
        }
    }
    var artworkReload by remember(item.id) { mutableIntStateOf(0) }
    val fileSize = rememberRealGameSize(item.packageName, item.uri)
    LaunchedEffect(item.id, showArtworkWindow, showPublishedShortcutsWindow, selectedCategory) {
        if (!showArtworkWindow && !showPublishedShortcutsWindow) {
            if (restoreShortcutPickerFocus && selectedCategory == shortcutCategoryIndex) {
                restoreShortcutPickerFocus = false
                shortcutPickerFocusRequester.requestFocus()
            } else {
                categoryFocusers[selectedCategory].requestFocus()
            }
        }
    }
    if (showArtworkWindow) {
        GameArtworkWindow(
            item,
            playWindowSound = false,
            onDismiss = { showArtworkWindow = false },
            onSaved = {
                displayName = LauncherItemMetadata.title(context, item.id, item.title)
                artworkReload++
                onMetadataChanged()
            },
        )
        return
    }
    if (showPublishedShortcutsWindow) {
        PublishedShortcutsWindow(
            appName = displayName,
            shortcuts = publishedShortcutEntries,
            selectedIndex = publishedShortcutSelectedIndex,
            onSelectedIndexChange = { publishedShortcutSelectedIndex = it },
            onLaunch = ::launchPublishedShortcut,
            onAdd = ::addPublishedShortcut,
            onDismiss = {
                restoreShortcutPickerFocus = true
                showPublishedShortcutsWindow = false
            },
        )
        return
    }

    fun backToCategories() {
        categoryNavigationJob?.cancel()
        categoryContentFocused = false
        artworkActionFocused = false
        shortcutPickerFocused = false
        focusedConfigControl = null
        categoryFocusers[selectedCategory].requestFocus()
    }

    fun focusSelectedCategoryControl(): Boolean =
        when (selectedCategory) {

            1 -> {
                artworkActionFocusRequester.requestFocus()
                categoryContentFocused = true
                artworkActionFocused = true
                true
            }
            shortcutCategoryIndex -> {
                focusedConfigControl = "shortcuts"
                categoryContentFocused = true
                shortcutPickerFocusRequester.requestFocus()
                true
            }
            0 -> {
                focusedConfigControl = "hidden"
                categoryContentFocused = true
                hideItemFocusRequester.requestFocus()
                true
            }
            else -> true
        }

    var confirmRemoval by remember(item.id) { mutableStateOf(false) }
    fun updateHidden(value: Boolean) {
        hidden = value
        LauncherItemMetadata.setHidden(context, item.id, value)
        onCatalogChanged()
    }

    val uninstall =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                onCatalogChanged()
                onDismiss()
            }
        }

    @Suppress("DEPRECATION")
    fun removeItem() {
        if (isShortcut || isRom || uninstallPackage != null) confirmRemoval = true
    }

    @Suppress("DEPRECATION")
    fun performRemoval() {
        if (isShortcut) {
            val packageName = item.packageName
            val shortcutId = packageName
                ?.let { item.id.removePrefix("shortcut:$it:") }
                ?.takeIf(String::isNotBlank)
            val removed = packageName != null && shortcutId != null &&
                removePinnedLauncherShortcut(context, packageName, shortcutId)
            if (removed) {
                LauncherItemMetadata.setGame(context, item.id, false, false)
                onCatalogChanged()
                onDismiss()
            } else {
                android.widget.Toast.makeText(
                    context,
                    "No se pudo eliminar el acceso directo.",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        } else if (isRom) {
            updateHidden(true)
            onDismiss()
        } else if (uninstallPackage != null) {
            try {
                uninstall.launch(
                    android.content
                        .Intent(
                            android.content.Intent.ACTION_UNINSTALL_PACKAGE,
                            Uri.fromParts("package", uninstallPackage, null),
                        )
                        .putExtra(android.content.Intent.EXTRA_RETURN_RESULT, true)
                )
            } catch (_: android.content.ActivityNotFoundException) {
                android.widget.Toast.makeText(
                        context,
                        "Android no pudo abrir la desinstalación.",
                        android.widget.Toast.LENGTH_SHORT,
                    )
                    .show()
            }
        }
    }

    fun updateGameClassification(value: Boolean) {
        consideredGame = value
        LauncherItemMetadata.setGame(context, item.id, systemGameClassification, value)
        if (value && item.id.startsWith("shortcut:") && !item.packageName.isNullOrBlank()) {
            val shortcutPrefix = "shortcut:${item.packageName}:"
            item.id.removePrefix(shortcutPrefix).takeIf(String::isNotBlank)?.let { shortcutId ->
                RecentLibraryItems.record(
                    context,
                    RecentLibraryItem(
                        id = item.id,
                        title = LauncherItemMetadata.title(context, item.id, item.title),
                        packageName = item.packageName,
                        shortcutId = shortcutId,
                    ),
                )
            }
        }
        onCatalogChanged()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ImmersiveDialogChrome(playWindowSound = playWindowSound)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                modifier =
                    Modifier.width((1820 * u).dp)
                        .requiredHeight((920 * u).dp)
                        .controllerKeyBeforeSoftKeyboard { event ->
                            if (
                                renaming &&
                                    event.key in
                                        listOf(Key.ButtonX, Key.ButtonB, Key.Back, Key.Escape)
                            ) {
                                if (event.type == KeyEventType.KeyDown)
                                    finishRename(event.key == Key.ButtonX)
                                true
                            } else false
                        }
                        .controllerKeyInput { event ->
                            if (renaming) {
                                if (event.type != KeyEventType.KeyDown) false
                                else
                                    when (event.key) {
                                        Key.ButtonX -> {
                                            finishRename(true)
                                            true
                                        }
                                        Key.ButtonB,
                                        Key.Back,
                                        Key.Escape -> {
                                            finishRename(false)
                                            true
                                        }
                                        Key.ButtonA,
                                        Key.Enter,
                                        Key.DirectionCenter -> {
                                            keyboard?.show()
                                            true
                                        }
                                        else -> false
                                    }
                            } else if (
                                event.type == KeyEventType.KeyDown &&
                                    event.key == Key.ButtonR1 &&
                                    onReviewNext != null
                            ) {
                                onReviewNext()
                                true
                            } else if (
                                event.type == KeyEventType.KeyDown &&
                                    event.key == Key.ButtonY &&
                                    selectedCategory == 0
                            ) {
                                beginRename()
                                true
                            } else if (
                                event.type == KeyEventType.KeyDown &&
                                    event.key in
                                        setOf(
                                            Key.ButtonA,
                                            Key.Enter,
                                            Key.DirectionCenter,
                                        )
                            ) {
                                categoryNavigationJob?.cancel()
                                if (!categoryContentFocused) focusSelectedCategoryControl()
                                else {
                                    when (selectedCategory) {
                                        1 -> openArtworkWindow()
                                        shortcutCategoryIndex -> openPublishedShortcuts()
                                        0 ->
                                            when (focusedConfigControl) {
                                                "remove" -> removeItem()
                                                "hidden" -> updateHidden(!hidden)
                                                "game" -> updateGameClassification(!consideredGame)
                                            }
                                    }
                                    true
                                }
                            } else if (
                                event.type == KeyEventType.KeyDown &&
                                    event.key in
                                        setOf(
                                            Key.ButtonB,
                                            Key.Back,
                                            Key.Escape,
                                        )
                            ) {
                                if (categoryContentFocused) backToCategories() else onDismiss()
                                true
                            } else if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionDown -> {
                                        if (categoryContentFocused && selectedCategory == 0 && (isShortcut || isRom || uninstallPackage != null) &&
                                            (focusedConfigControl == "game" || (focusedConfigControl == "hidden" && item.packageName == null))) {
                                            removeFocus.requestFocus()
                                            true
                                        } else if (
                                            categoryContentFocused &&
                                                selectedCategory == 0 &&
                                                focusedConfigControl == "hidden" &&
                                                item.packageName != null
                                        ) {
                                            focusedConfigControl = "game"
                                            gameClassificationFocusRequester.requestFocus()
                                            true
                                        } else if (!categoryContentFocused) {
                                            val next =
                                                (selectedCategory + 1).coerceAtMost(
                                                    categories.lastIndex
                                                )
                                            selectedCategory = next
                                            categoryNavigationJob?.cancel()
                                            categoryNavigationJob = scope.launch {
                                                categoryListState.revealListItem(next)
                                                categoryFocusers[next].requestFocus()
                                            }
                                            true
                                        } else true
                                    }
                                    Key.DirectionUp -> {
                                        if (categoryContentFocused && selectedCategory == 0 && focusedConfigControl == "remove") {
                                            (if (item.packageName == null) hideItemFocusRequester else gameClassificationFocusRequester).requestFocus()
                                            true
                                        } else if (
                                            categoryContentFocused &&
                                                selectedCategory == 0 &&
                                                focusedConfigControl == "game"
                                        ) {
                                            focusedConfigControl = "hidden"
                                            hideItemFocusRequester.requestFocus()
                                            true
                                        } else if (!categoryContentFocused) {
                                            val next = (selectedCategory - 1).coerceAtLeast(0)
                                            selectedCategory = next
                                            categoryNavigationJob?.cancel()
                                            categoryNavigationJob = scope.launch {
                                                categoryListState.revealListItem(next)
                                                categoryFocusers[next].requestFocus()
                                            }
                                            true
                                        } else true
                                    }
                                    Key.DirectionLeft -> {
                                        if (categoryContentFocused) {
                                            backToCategories()
                                            true
                                        } else true
                                    }
                                    Key.DirectionRight ->
                                        if (!categoryContentFocused) {
                                            categoryNavigationJob?.cancel()
                                            focusSelectedCategoryControl()
                                        } else true
                                    else -> false
                                }
                            } else false
                        }
                        .controllerEntryFocus(),
                shape = RoundedCornerShape((24 * u).dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxSize()) {
                            Surface(
                                modifier =
                                    Modifier.width((512 * u).dp)
                                        .fillMaxHeight()
                                        .zIndex(2f)
                                        .launcherPanelShadow(),
                                shape = RoundedCornerShape(0.dp),
                                color = MaterialTheme.colorScheme.surface,
                            ) {
                                Column(Modifier.fillMaxSize().padding((32 * u).dp)) {
                                    Text(
                                        "Detalles",
                                        fontSize = (44 * u).designSp(),
                                        lineHeight = (54 * u).designSp(),
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(Modifier.height((18 * u).dp))
                                    if (reviewProgress.isNotBlank())
                                        Text(
                                            reviewProgress,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(vertical = (10 * u).dp),
                                        )
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .height((2 * u).dp)
                                            .background(
                                                MaterialTheme.colorScheme.onSurface.copy(
                                                    alpha = .35f
                                                )
                                            )
                                    )
                                    Spacer(Modifier.height((18 * u).dp))
                                    LazyColumn(
                                        state = categoryListState,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy((20 * u).dp),
                                    ) {
                                        itemsIndexed(categories) { index, category ->
                                            val marked = selectedCategory == index
                                            val selected = marked && !categoryContentFocused
                                            Surface(
                                                modifier =
                                                    Modifier.fillMaxWidth()
                                                        .controllerState(
                                                            "details-category-$index",
                                                            selected,
                                                        )
                                                        .focusRequester(categoryFocusers[index])
                                                        .onFocusChanged {
                                                            if (it.isFocused) {
                                                                selectedCategory = index
                                                                categoryContentFocused = false
                                                            }
                                                        }
                                                        .designCategorySelection(
                                                            marked,
                                                            outlineColor,
                                                            focused = selected,
                                                        )
                                                        .launcherClickable(
                                                            interactionSource =
                                                                remember {
                                                                    MutableInteractionSource()
                                                                },
                                                            indication = null,
                                                        ) {
                                                            selectedCategory = index
                                                            categoryContentFocused = false
                                                            focusedConfigControl = null
                                                            artworkActionFocused = false
                                            shortcutPickerFocused = false
                                                            categoryFocusers[index].requestFocus()
                                                        }
                                                        .focusable(),
                                                color = Color.Transparent,
                                            ) {
                                                Text(
                                                    text = category,
                                                    modifier =
                                                        Modifier.padding(
                                                            horizontal = (42 * u).dp,
                                                            vertical = (24 * u).dp,
                                                        ),
                                                    fontSize = (32 * u).designSp(),
                                                    lineHeight = (42 * u).designSp(),
                                                    fontWeight =
                                                        if (marked) FontWeight.Medium
                                                        else FontWeight.Normal,
                                                    color =
                                                        if (marked) selectedAccentInk(outlineColor)
                                                        else MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                        }
                                    }

                                    if (onReviewNext != null)
                                        ControllerHints(
                                            listOf("R1" to reviewNextLabel),
                                            modifier = Modifier.padding(top = (10 * u).dp),
                                            onHintClick = { onReviewNext() },
                                        )
                                }
                            }
                            Surface(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = RoundedCornerShape(0.dp),
                                color = MaterialTheme.colorScheme.background,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ) {
                                Column(Modifier.fillMaxSize()) {
                                    if (selectedCategory == 0 && renaming) {
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .height((126 * u).dp)
                                                .padding(
                                                    start = (56 * u).dp,
                                                    end = (60 * u).dp,
                                                    top = (24 * u).dp,
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement =
                                                Arrangement.spacedBy((18 * u).dp),
                                        ) {
                                            Box(
                                                Modifier.size((60 * u).dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Box(
                                                    Modifier.graphicsLayer {
                                                        scaleX = 1.5f
                                                        scaleY = 1.5f
                                                    }
                                                ) {
                                                    ControllerButtonGlyph("Y")
                                                }
                                            }
                                            androidx.compose.foundation.text.BasicTextField(
                                                value = nameDraft,
                                                onValueChange = { nameDraft = it },
                                                singleLine = true,
                                                textStyle =
                                                    MaterialTheme.typography.bodyLarge.copy(
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        fontSize = (38 * u).designSp(),
                                                        lineHeight = (46 * u).designSp(),
                                                        fontWeight = FontWeight.Medium,
                                                    ),
                                                cursorBrush =
                                                    androidx.compose.ui.graphics.SolidColor(
                                                        outlineColor
                                                    ),
                                                keyboardOptions =
                                                    androidx.compose.foundation.text
                                                        .KeyboardOptions(
                                                            showKeyboardOnFocus = false,
                                                            imeAction =
                                                                androidx.compose.ui.text.input
                                                                    .ImeAction
                                                                    .Done,
                                                        ),
                                                keyboardActions =
                                                    androidx.compose.foundation.text
                                                        .KeyboardActions(
                                                            onDone = { finishRename(true) }
                                                        ),
                                                modifier =
                                                    Modifier.weight(1f)
                                                        .height((90 * u).dp)
                                                        .focusRequester(nameEditFocusRequester)
                                                        .testTag("details-name-editor"),
                                                decorationBox = { inner ->
                                                    Box(
                                                        Modifier.fillMaxSize(),
                                                        contentAlignment = Alignment.CenterStart,
                                                    ) {
                                                        inner()
                                                    }
                                                },
                                            )
                                        }
                                    } else if (selectedCategory == 0) {
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .height((126 * u).dp)
                                                .padding(
                                                    start = (56 * u).dp,
                                                    end = (60 * u).dp,
                                                    top = (24 * u).dp,
                                                )
                                                .focusRequester(nameFieldFocusRequester)
                                                .testTag("details-name")
                                                .launcherClickable(
                                                    interactionSource =
                                                        remember { MutableInteractionSource() },
                                                    indication = null,
                                                ) {
                                                    beginRename()
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement =
                                                Arrangement.spacedBy((18 * u).dp),
                                        ) {
                                            Box(
                                                Modifier.size((60 * u).dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Box(
                                                    Modifier.graphicsLayer {
                                                        scaleX = 1.5f
                                                        scaleY = 1.5f
                                                    }
                                                ) {
                                                    ControllerButtonGlyph("Y")
                                                }
                                            }
                                            Text(
                                                displayName,
                                                fontSize = (38 * u).designSp(),
                                                lineHeight = (46 * u).designSp(),
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow =
                                                    androidx.compose.ui.text.style.TextOverflow
                                                        .Ellipsis,
                                            )
                                        }
                                    }
                                    if (selectedCategory == 0) {
                                        Box(
                                            Modifier.fillMaxWidth()
                                                .padding(start = (56 * u).dp, end = (60 * u).dp)
                                                .height((3 * u).dp)
                                                .background(
                                                    MaterialTheme.colorScheme.onSurface.copy(
                                                        alpha = .3f
                                                    )
                                                )
                                        )
                                    }
                                    Box(Modifier.fillMaxWidth().weight(1f)) {
                                        Column(
                                            Modifier.fillMaxSize()
                                                .verticalScroll(detailsContentScroll)
                                                .padding(
                                                    start = (56 * u).dp,
                                                    end = (88 * u).dp,
                                                    top = (38 * u).dp,
                                                    bottom = (40 * u).dp,
                                                )
                                        ) {
                                            LauncherTransition(
                                                selectedCategory,
                                                Modifier.fillMaxWidth(),
                                            ) { category ->
                                                Column(Modifier.fillMaxWidth()) {
                                                    if (category != 0) {
                                                        Text(
                                                            categories[category],
                                                            fontSize = (34 * u).designSp(),
                                                            fontWeight = FontWeight.SemiBold,
                                                        )
                                                        Spacer(Modifier.height(16.dp))
                                                    }
                                                    when (category) {
                                                        1 -> {
                                                            Text(
                                                                "Personaliza la portada, el fondo, el logo y el icono. Añade hasta seis capturas, el vídeo de YouTube y la información del juego.",
                                                                fontSize = (28 * u).designSp(),
                                                                lineHeight = (42 * u).designSp(),
                                                                color =
                                                                    MaterialTheme.colorScheme
                                                                        .onSurface,
                                                            )
                                                            Spacer(Modifier.height((34 * u).dp))
                                                            Text(
                                                                "En Opciones de scrapeo puedes elegir qué editar, revisar las coincidencias de cada fuente y guardar todos los cambios al terminar.",
                                                                fontSize = (25 * u).designSp(),
                                                                lineHeight = (38 * u).designSp(),
                                                                color =
                                                                    MaterialTheme.colorScheme
                                                                        .onSurfaceVariant,
                                                            )
                                                            Spacer(Modifier.height((40 * u).dp))
                                                            Box(
                                                                Modifier.fillMaxWidth()
                                                                    .launcherFocusBorder(artworkActionFocused, outlineColor, (14*u).dp)
                                                                    .clip(
                                                                        RoundedCornerShape(
                                                                            (14 * u).dp
                                                                        )
                                                                    )
                                                                    .background(
                                                                        MaterialTheme.colorScheme
                                                                            .surface
                                                                    )
                                                                    .controllerState(
                                                                        "details-artwork",
                                                                        artworkActionFocused,
                                                                    )
                                                                    .revealOnFocus()
                                                                    .focusRequester(
                                                                        artworkActionFocusRequester
                                                                    )
                                                                    .onFocusChanged {
                                                                        artworkActionFocused =
                                                                            it.hasFocus
                                                                        if (it.hasFocus) {
                                                                            categoryContentFocused =
                                                                                true
                                                                        }
                                                                    }
                                                                    .launcherClickable {
                                                                        openArtworkWindow()
                                                                    }
                                                                    .padding((24 * u).dp),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Text(
                                                                    "Scrapear juego",
                                                                    fontSize = (28 * u).designSp(),
                                                                    fontWeight =
                                                                        FontWeight.SemiBold,
                                                                    color =
                                                                        MaterialTheme.colorScheme
                                                                            .onSurface,
                                                                )
                                                            }
                                                        }
                                                        2 ->
                                                            Text(
                                                                "Los logros de AR estarán disponibles más adelante."
                                                            )
                                                        3 ->
                                                            Text(
                                                                "Las actividades estarán disponibles más adelante.",
                                                                color =
                                                                    androidx.compose.material3
                                                                        .LocalContentColor
                                                                        .current,
                                                            )
                                                        shortcutCategoryIndex -> {
                                                            Spacer(Modifier.height((16 * u).dp))
                                                            Box(
                                                                Modifier.fillMaxWidth()
                                                                    .launcherFocusBorder(
                                                                        shortcutPickerFocused,
                                                                        outlineColor,
                                                                        (14 * u).dp,
                                                                    )
                                                                    .clip(
                                                                        RoundedCornerShape(
                                                                            (14 * u).dp
                                                                        )
                                                                    )
                                                                    .background(
                                                                        MaterialTheme.colorScheme.surface
                                                                    )
                                                                    .controllerState(
                                                                        "details-shortcuts",
                                                                        shortcutPickerFocused,
                                                                    )
                                                                    .revealOnFocus()
                                                                    .focusRequester(
                                                                        shortcutPickerFocusRequester
                                                                    )
                                                                    .onFocusChanged {
                                                                        shortcutPickerFocused = it.hasFocus
                                                                        if (it.hasFocus) {
                                                                            focusedConfigControl = "shortcuts"
                                                                            categoryContentFocused = true
                                                                        }
                                                                    }
                                                                    .launcherClickable {
                                                                        selectedCategory = shortcutCategoryIndex
                                                                        focusedConfigControl = "shortcuts"
                                                                        categoryContentFocused = true
                                                                        shortcutPickerFocused = true
                                                                        openPublishedShortcuts()
                                                                    }
                                                                    .focusable()
                                                                    .padding((24 * u).dp),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Text(
                                                                    if (publishedShortcutsLoading) "Cargando accesos directos…"
                                                                    else "Ver accesos directos",
                                                                    fontSize = (30 * u).designSp(),
                                                                    lineHeight = (38 * u).designSp(),
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = MaterialTheme.colorScheme.onSurface,
                                                                )
                                                            }
                                                        }
                                                        0 -> {
                                                            Column(verticalArrangement =
                                                                    Arrangement.spacedBy(12.dp)
                                                            ) {
                                                                Text(
                                                                    "Opciones del elemento",
                                                                    style =
                                                                        MaterialTheme.typography
                                                                            .titleMedium,
                                                                )
                                                                Row(
                                                                    modifier =
                                                                        Modifier.fillMaxWidth()
                                                                            .controllerState(
                                                                                "details-hidden",
                                                                                focusedConfigControl ==
                                                                                    "hidden",
                                                                            )
                                                                            .revealOnFocus()
                                                                            .focusRequester(
                                                                                hideItemFocusRequester
                                                                            )
                                                                            .onFocusChanged {
                                                                                if (it.isFocused) {
                                                                                    focusedConfigControl =
                                                                                        "hidden"
                                                                                    categoryContentFocused =
                                                                                        true
                                                                                }
                                                                            }
                                                                            .launcherClickable(
                                                                                interactionSource =
                                                                                    remember {
                                                                                        MutableInteractionSource()
                                                                                    },
                                                                                indication = null,
                                                                            ) {
                                                                                hideItemFocusRequester
                                                                                    .requestFocus()
                                                                                focusedConfigControl =
                                                                                    "hidden"
                                                                                categoryContentFocused =
                                                                                    true
                                                                                updateHidden(
                                                                                    !hidden
                                                                                )
                                                                            }
                                                                            .focusable()
                                                                            .onPreviewKeyEvent {
                                                                                event ->
                                                                                if (
                                                                                    event.type ==
                                                                                        KeyEventType
                                                                                            .KeyDown &&
                                                                                        event.key in
                                                                                            setOf(
                                                                                                Key
                                                                                                    .ButtonA,
                                                                                                Key
                                                                                                    .Enter,
                                                                                                Key
                                                                                                    .DirectionCenter,
                                                                                            )
                                                                                ) {
                                                                                    updateHidden(
                                                                                        !hidden
                                                                                    )
                                                                                    true
                                                                                } else false
                                                                            }
                                                                            .padding(
                                                                                horizontal = 16.dp,
                                                                                vertical = 12.dp,
                                                                            ),
                                                                    verticalAlignment =
                                                                        Alignment.CenterVertically,
                                                                    horizontalArrangement =
                                                                        Arrangement.SpaceBetween,
                                                                ) {
                                                                    Column(Modifier.weight(1f)) {
                                                                        Text(
                                                                            "Ocultar elemento",
                                                                            style =
                                                                                MaterialTheme
                                                                                    .typography
                                                                                    .titleSmall,
                                                                        )
                                                                        Text(
                                                                            "No aparecerá en Home, Aplicaciones ni Biblioteca.",
                                                                            color =
                                                                                androidx.compose
                                                                                    .material3
                                                                                    .LocalContentColor
                                                                                    .current,
                                                                            style =
                                                                                MaterialTheme
                                                                                    .typography
                                                                                    .bodySmall,
                                                                        )
                                                                    }
                                                                    SettingsToggleVisual(hidden, categoryContentFocused && focusedConfigControl == "hidden")
                                                                }
                                                                if (item.packageName != null) {
                                                                    Row(
                                                                        modifier =
                                                                            Modifier.fillMaxWidth()
                                                                                .revealOnFocus()
                                                                                .focusRequester(
                                                                                    gameClassificationFocusRequester
                                                                                )
                                                                                .onFocusChanged {
                                                                                    if (
                                                                                        it.isFocused
                                                                                    ) {
                                                                                        focusedConfigControl =
                                                                                            "game"
                                                                                        categoryContentFocused =
                                                                                            true
                                                                                    }
                                                                                }
                                                                                .launcherClickable(
                                                                                    interactionSource =
                                                                                        remember {
                                                                                            MutableInteractionSource()
                                                                                        },
                                                                                    indication =
                                                                                        null,
                                                                                ) {
                                                                                    gameClassificationFocusRequester
                                                                                        .requestFocus()
                                                                                    focusedConfigControl =
                                                                                        "game"
                                                                                    categoryContentFocused =
                                                                                        true
                                                                                    updateGameClassification(
                                                                                        !consideredGame
                                                                                    )
                                                                                }
                                                                                .focusable()
                                                                                .onPreviewKeyEvent {
                                                                                    event ->
                                                                                    if (
                                                                                        event
                                                                                            .type ==
                                                                                            KeyEventType
                                                                                                .KeyDown &&
                                                                                            event
                                                                                                .key in
                                                                                                setOf(
                                                                                                    Key
                                                                                                        .ButtonA,
                                                                                                    Key
                                                                                                        .Enter,
                                                                                                    Key
                                                                                                        .DirectionCenter,
                                                                                                )
                                                                                    ) {
                                                                                        updateGameClassification(
                                                                                            !consideredGame
                                                                                        )
                                                                                        true
                                                                                    } else false
                                                                                }
                                                                                .padding(
                                                                                    horizontal =
                                                                                        16.dp,
                                                                                    vertical =
                                                                                        12.dp,
                                                                                ),
                                                                        verticalAlignment =
                                                                            Alignment
                                                                                .CenterVertically,
                                                                        horizontalArrangement =
                                                                            Arrangement
                                                                                .SpaceBetween,
                                                                    ) {
                                                                        Column(
                                                                            Modifier.weight(1f)
                                                                        ) {
                                                                            Text(
                                                                                "Considerar como juego",
                                                                                style =
                                                                                    MaterialTheme
                                                                                        .typography
                                                                                        .titleSmall,
                                                                            )
                                                                            Text(
                                                                                "Se mostrará en Biblioteca y dejará Aplicaciones.",
                                                                                color =
                                                                                    androidx.compose
                                                                                        .material3
                                                                                        .LocalContentColor
                                                                                        .current,
                                                                                style =
                                                                                    MaterialTheme
                                                                                        .typography
                                                                                        .bodySmall,
                                                                            )
                                                                        }
                                                                        SettingsToggleVisual(consideredGame, categoryContentFocused && focusedConfigControl == "game")
                                                                    }
                                                                }
                                                                if (isShortcut || isRom || uninstallPackage != null) {
                                                                    val focused = categoryContentFocused && focusedConfigControl == "remove"
                                                                    Box(Modifier.focusRequester(removeFocus).revealOnFocus().onFocusChanged {
                                                                        if (it.isFocused) { categoryContentFocused = true; focusedConfigControl = "remove" }
                                                                    }.launcherFocusBorder(focused, outlineColor, (10*u).dp)
                                                                        .background(Color(0xFFB32632), launcherActionShape())
                                                                        .launcherClickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
                                                                            onClick = ::removeItem)
                                                                        .padding(horizontal = (28*u).dp, vertical = (14*u).dp)) {
                                                                        Text(
                                                                            when {
                                                                                isShortcut -> "Eliminar acceso"
                                                                                isRom -> "Quitar de la biblioteca"
                                                                                else -> "Desinstalar"
                                                                            },
                                                                            color = Color.White,
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        val rail by
                                            remember(detailsContentScroll) {
                                                derivedStateOf {
                                                    scrollRailMetrics(
                                                        detailsContentScroll.value.toFloat(),
                                                        detailsContentScroll.maxValue.toFloat(),
                                                        detailsContentScroll.viewportSize.toFloat(),
                                                    )
                                                }
                                            }
                                        DesignScrollRail(
                                            rail.position,
                                            rail.visibleFraction,
                                            Modifier.align(Alignment.CenterEnd)
                                                .padding(
                                                    end = (48 * u).dp,
                                                    top = (38 * u).dp,
                                                    bottom = (48 * u).dp,
                                                )
                                                .width((16 * u).dp)
                                                .fillMaxHeight(),
                                        )
                                    }
                                    ControllerHints(
                                        hints =
                                            if (renaming)
                                                listOf(
                                                    "B" to "Cancelar",
                                                    "X" to "Guardar",
                                                    "A" to "Teclado",
                                                )
                                            else
                                                listOf(
                                                    "B" to
                                                        if (onReviewNext != null) "Cancelar"
                                                        else "Cerrar",
                                                    "A" to "Confirmar",
                                                ),
                                        modifier =
                                            Modifier.align(Alignment.End)
                                                .padding(
                                                    end = (40 * u).dp,
                                                    bottom = (32 * u).dp,
                                                    top = (20 * u).dp,
                                                ),
                                        onHintClick = { button ->
                                            if (renaming)
                                                when (button) {
                                                    "B" -> finishRename(false)
                                                    "X" -> finishRename(true)
                                                    "A" -> keyboard?.show()
                                                }
                                            else
                                                when (button) {
                                                    "A" ->
                                                        if (!categoryContentFocused)
                                                            focusSelectedCategoryControl()
                                                        else if (selectedCategory == 1) {
                                                            openArtworkWindow()
                                                        } else if (selectedCategory == shortcutCategoryIndex) {
                                                            openPublishedShortcuts()
                                                        } else if (selectedCategory == 0)
                                                            when (focusedConfigControl) {
                                                "remove" -> removeItem()
                                                                "hidden" -> updateHidden(!hidden)
                                                                "game" ->
                                                                    updateGameClassification(
                                                                        !consideredGame
                                                                    )
                                                            }
                                                    "R1" -> onReviewNext?.invoke()
                                                    "B" ->
                                                        if (categoryContentFocused)
                                                            backToCategories()
                                                        else onDismiss()
                                                }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmRemoval)
        LoadingNoticeWindow(
            notice = LoadingNotice(
                when {
                    isShortcut -> "¿Quieres eliminar este acceso directo?"
                    isRom -> "¿Quieres quitar este juego de la biblioteca?"
                    else -> "¿Quieres desinstalar este juego?"
                },
                "",
            ),
            dismissText = "Cancelar",
            confirmText = when {
                isShortcut -> "Eliminar acceso"
                isRom -> "Quitar de la biblioteca"
                else -> "Desinstalar"
            },
            onDismiss = { confirmRemoval = false },
            onConfirm = {
                confirmRemoval = false
                performRemoval()
            },
        )
}


/** Pick a common image color, then preserve its hue while ensuring white text is readable. */
internal fun dominantArtworkColor(pixels: IntArray): Color {
    data class Bin(var weight: Float = 0f, var r: Float = 0f, var g: Float = 0f, var b: Float = 0f)
    val colorful = HashMap<Int, Bin>()
    val all = HashMap<Int, Bin>()
    for (pixel in pixels) {
        if ((pixel ushr 24) < 128) continue
        val r = (pixel ushr 16) and 255
        val g = (pixel ushr 8) and 255
        val b = pixel and 255
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val saturation = if (max == 0) 0f else (max - min).toFloat() / max
        val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
        fun add(map: MutableMap<Int, Bin>) {
            val bin = map.getOrPut(key) { Bin() }
            val weight = 1f + saturation * .4f
            bin.weight += weight
            bin.r += r * weight
            bin.g += g * weight
            bin.b += b * weight
        }
        add(all)
        if (saturation > .12f && max > 28 && min < 235) add(colorful)
    }
    val bin =
        (colorful.takeIf { it.isNotEmpty() } ?: all).values.maxByOrNull { it.weight }
            ?: return Color(0xFF405E81)
    val color =
        Color(bin.r / bin.weight / 255f, bin.g / bin.weight / 255f, bin.b / bin.weight / 255f)
    if (color.luminance() <= .18f) return color
    var low = 0f
    var high = 1f
    repeat(16) {
        val amount = (low + high) / 2
        if (lerp(color, Color.Black, amount).luminance() > .18f) low = amount else high = amount
    }
    return lerp(color, Color.Black, high)
}

internal fun representativeArtworkColor(image: ImageBitmap?): Color {
    if (image == null) return Color(0xFF405E81)
    return runCatching {
            val bitmap = image.asAndroidBitmap()
            val pixels = IntArray(32 * 32)
            for (y in 0 until 32) for (x in 0 until 32) pixels[y * 32 + x] =
                bitmap[
                    (x * bitmap.width / 32).coerceAtMost(bitmap.width - 1),
                    (y * bitmap.height / 32).coerceAtMost(bitmap.height - 1)]
            dominantArtworkColor(pixels)
        }
        .getOrDefault(Color(0xFF405E81))
}

// BLOQUE: DETALLES: TAMAÑO REAL Y ACCESO AL ALMACENAMIENTO
internal const val StorageAccessLabel = "Permitir acceso al tamaño"

internal suspend fun realGameSize(context: Context, packageName: String?, uri: Uri?): String? =
    withContext(Dispatchers.IO) {
        try {
            val bytes =
                if (uri != null) {
                    context.contentResolver
                        .query(
                            uri,
                            arrayOf(android.provider.OpenableColumns.SIZE),
                            null,
                            null,
                            null,
                        )
                        ?.use { c ->
                            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0).takeIf { it >= 0 }
                            else null
                        }
                        ?: context.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
                            it.length.takeIf { n -> n >= 0 }
                        }
                } else if (packageName != null) {
                    val info = context.packageManager.getApplicationInfo(packageName, 0)
                    val stats =
                        context
                            .getSystemService(android.app.usage.StorageStatsManager::class.java)
                            .queryStatsForPackage(
                                info.storageUuid ?: android.os.storage.StorageManager.UUID_DEFAULT,
                                packageName,
                                android.os.Process.myUserHandle(),
                            )
                    stats.appBytes + stats.dataBytes // Cache is already included in dataBytes.
                } else null
            bytes?.let { android.text.format.Formatter.formatFileSize(context, it) }
        } catch (e: SecurityException) {
            if (packageName != null) StorageAccessLabel else null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
    }

internal fun openGameStorageAccess(context: Context) {
    val intent =
        android.content.Intent(
            android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS,
            ("package:" + context.packageName).toUri(),
        )
    runCatching { context.startActivity(intent) }
        .getOrElse {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)
            )
        }
}

@Composable
internal fun rememberRealGameSize(
    packageName: String?,
    uri: Uri?,
    initial: String? = null,
): String? {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var refresh by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(owner) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh++
            }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val value by
        produceState(initial, packageName, uri, refresh) {
            value = realGameSize(context, packageName, uri) ?: initial
        }
    return value
}

// endregion

// region VENTANA DE EXTRACCIÓN Y CUENTAS DE FUENTES
internal class AccountControllerNavigation {
    internal class Control(val focus: FocusRequester) {
        var bounds = Rect.Zero
        var enabled = true
        var textEditor = false
        var activate: () -> Unit = {}
    }

    internal val controls = linkedMapOf<String, Control>()
    internal var focusedId by mutableStateOf<String?>(null)
    internal var editingId by mutableStateOf<String?>(null)
    val isEditing: Boolean
        get() = editingId != null

    internal var nextId = 0

    fun finishEditing() {
        editingId = null
    }

    fun beginEditing() {
        if (controls[focusedId]?.textEditor == true) editingId = focusedId
    }

    fun activate(): Boolean {
        if (isEditing) return true
        val control = controls[focusedId]?.takeIf { it.enabled } ?: return false
        beginEditing()
        control.activate()
        return true
    }

    fun move(direction: ControllerDirection): Boolean {
        if (isEditing) return true
        val origin = focusedId ?: return direction != ControllerDirection.LEFT
        val target =
            directionalControlTarget(
                origin,
                controls.filterValues { it.enabled }.mapValues { it.value.bounds },
                direction,
            )
        if (target != null) {
            controls[target]?.focus?.requestFocus()
            return true
        }
        return direction != ControllerDirection.LEFT
    }
}

private val LocalAccountNavigation = staticCompositionLocalOf<AccountControllerNavigation?> { null }

@Composable
private fun Modifier.accountNavigationControl(
    enabled: Boolean = true,
    textEditor: Boolean = false,
    onActivate: () -> Unit,
): Modifier {
    val navigation = LocalAccountNavigation.current ?: return this
    val id = remember(navigation) { "account-" + navigation.nextId++ }
    val control = remember(navigation) { AccountControllerNavigation.Control(FocusRequester()) }
    DisposableEffect(navigation, id) {
        navigation.controls[id] = control
        onDispose {
            navigation.controls.remove(id)
            if (navigation.focusedId == id) navigation.focusedId = null
            if (navigation.editingId == id) navigation.finishEditing()
        }
    }
    SideEffect {
        control.enabled = enabled
        control.textEditor = textEditor
        control.activate = onActivate
    }
    return this.focusRequester(control.focus)
        .controllerState(id, navigation.focusedId == id)
        .onGloballyPositioned { control.bounds = it.unclippedControlBounds() }
        .onFocusChanged {
            if (it.isFocused) navigation.focusedId = id
            else if (navigation.editingId == id) navigation.finishEditing()
        }
        .then(
            if (textEditor)
                Modifier.pointerInput(navigation, id) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        navigation.focusedId = id
                        navigation.beginEditing()
                        control.focus.requestFocus()
                        waitForUpOrCancellation()
                    }
                }
            else Modifier
        )
}

@Composable
internal fun GameSourceAccounts(
    page: String?,
    onPageChange: (String?) -> Unit,
    entryFocus: FocusRequester,
    navigation: AccountControllerNavigation? = null,
    contentFocused: Boolean = false,
) {
    val accountNavigation = navigation ?: remember { AccountControllerNavigation() }
    val accountKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(page) {
        accountKeyboard?.hide()
        if (contentFocused) {
            withFrameNanos {}
            entryFocus.requestFocus()
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var keys by remember { mutableStateOf(GameSourceCredentials.read(context)) }
    var status by remember(page) { mutableStateOf("") }
    var accountNotice by remember { mutableStateOf<LoadingNotice?>(null) }
    var busy by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalAccountNavigation provides accountNavigation) {
        Column(
            verticalArrangement = Arrangement.spacedBy(if (page == null) 6.dp else 14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (page == null) {
                val u = designUnit()
                val sources = listOf("Steam", "Discord", "RetroAchievements", "SteamGridDB")
                val cardGap = (28 * u).dp
                Column(verticalArrangement = Arrangement.spacedBy(cardGap)) {
                    sources.chunked(2).forEachIndexed { row, entries ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(cardGap)) {
                            entries.forEachIndexed { column, name ->
                                val banner = when(name) {
                                    "Steam" -> R.drawable.account_banner_steam
                                    "Discord" -> R.drawable.account_banner_discord
                                    "RetroAchievements" -> R.drawable.account_banner_retro
                                    "SteamGridDB" -> R.drawable.account_banner_steamgrid
                                    else -> null
                                }
                                val activate = {
                                    if(name == "SteamGridDB") onPageChange(name)
                                    else android.widget.Toast.makeText(context, "La conexión con $name estará disponible próximamente.", android.widget.Toast.LENGTH_SHORT).show()
                                }
                                Box(Modifier.weight(1f).height((126 * u).dp)
                                    .then(if(row == 0 && column == 0) Modifier.focusRequester(entryFocus) else Modifier)
                                    .accountNavigationControl(true, onActivate = activate)
                                    .contentButtonKeys(activate, true, cornerRadius = (18*u).dp)
                                    .revealOnFocus()
                                    .clip(RoundedCornerShape((18 * u).dp))
                                    .background(Color(0xFF28496C))
                                    .launcherClickable(onClick = activate)
                                    .semantics { contentDescription = name }) {
                                    if(banner != null) androidx.compose.foundation.Image(
                                        androidx.compose.ui.res.painterResource(banner), null,
                                        Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.FillBounds)
                                }
                            }
                            if (entries.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                androidx.compose.material3.HorizontalDivider(
                    Modifier.padding(vertical = (26 * u).dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .18f),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SettingsSectionText("Extracción de datos", Modifier.weight(1f))
                    Text(
                        "Próximamente",
                        Modifier
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = .06f),
                                RoundedCornerShape((16 * u).dp),
                            )
                            .padding(horizontal = (30 * u).dp, vertical = (24 * u).dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(page, style = MaterialTheme.typography.titleLarge)
                when (page) {
                    "SteamGridDB" -> {
                        Text(
                            "Añade la clave API de tu cuenta de SteamGridDB para buscar portadas, heroes, logos e iconos."
                        )
                        AccountField("Clave API", keys["sgdb_key"].orEmpty(), secret = true) {
                            keys = keys + ("sgdb_key" to it.trim())
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ContentButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            status = "Comprobando conexión…"
                            accountNotice =
                                LoadingNotice(
                                    "Conectando",
                                    "Comprobando la conexión con " + page + "…",
                                )
                            scope.launch {
                                try {
                                    GameSourceCredentials.save(context, keys)
                                    GameSourceClient.validate(context, page)
                                    status = "Conexión comprobada y guardada."
                                    LauncherAudio.play(context, LauncherSound.SAVE)
                                } catch (e: Exception) {
                                    if (e is CancellationException) throw e
                                    status = e.message ?: "No se pudo comprobar la conexión."
                                } finally {
                                    busy = false
                                    accountNotice = null
                                }
                            }
                        },
                    ) {
                        Text(if (busy) "Comprobando…" else "Guardar y comprobar")
                    }
                    if (page == "SteamGridDB") {
                        ContentTextButton(
                            enabled = !busy,
                            onClick = {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        "https://www.steamgriddb.com/profile/preferences/api".toUri(),
                                    )
                                )
                            },
                        ) {
                            Text("Obtener clave en SteamGrid")
                        }
                    }
                }
                if (status.isNotBlank()) Text(status)
            }
        }
        accountNotice?.let { LoadingNoticeWindow(it) }
    }
}

@Composable
private fun AccountField(
    label: String,
    value: String,
    secret: Boolean = false,
    onChange: (String) -> Unit,
) {
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val navigation = LocalAccountNavigation.current
    var focused by remember { mutableStateOf(false) }
    val editing = focused && navigation?.isEditing == true
    LaunchedEffect(editing) {
        if (editing) {
            withFrameNanos {}
            keyboard?.show()
        }
    }
    val finishEditing = {
        navigation?.finishEditing()
        keyboard?.hide()
        Unit
    }
    OutlinedTextField(
        value,
        onChange,
        label = { Text(label) },
        singleLine = true,
        readOnly = !editing,
        keyboardOptions =
            KeyboardOptions(
                showKeyboardOnFocus = false,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done,
            ),
        keyboardActions =
            androidx.compose.foundation.text.KeyboardActions(onDone = { finishEditing() }),
        modifier =
            Modifier.fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .focusProperties {
                    if (navigation?.isEditing == true) {
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                        next = FocusRequester.Cancel
                        previous = FocusRequester.Cancel
                    }
                }
                .accountNavigationControl(textEditor = true) {}
                .revealOnFocus(),
        visualTransformation =
            if (secret) PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}

private enum class ArtworkPage {
    OPTIONS,
    MATCHES,
    IMAGES,
    INFORMATION,
    VIDEO,
    SOUND,
}

// BLOQUE: EXTRACCIÓN: ESTADO, BÚSQUEDAS Y DISTRIBUCIÓN
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun GameArtworkWindow(
    item: LauncherItemDetails,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    iconOnly: Boolean = false,
    selectionProgress: String = "",
    playWindowSound: Boolean = true,
) {
    val context = LocalContext.current
    val u = designUnit()
    val scope = rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
    val original =
        remember(item.id) {
            val stored = GameContentStore.read(context, item.id)
            stored.copy(
                icon =
                    stored.icon.ifBlank {
                        LauncherItemMetadata.artworkUri(context, item.id)?.toString().orEmpty()
                    }
            )
        }
    var draft by remember(item.id) { mutableStateOf(original) }
    var query by
        remember(item.id) {
            mutableStateOf(LauncherItemMetadata.title(context, item.id, item.title))
        }
    var provider by remember {
        mutableStateOf(
            AutomaticConsoleScraper.providers(context).let {
                if ("SteamGridDB" in it && "IGDB" !in it) "SteamGridDB" else "IGDB"
            }
        )
    }
    var sourcePicker by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(ArtworkPage.OPTIONS) }
    var previewSlot by remember { mutableIntStateOf(if (iconOnly) 3 else 0) }
    val sourceFocus = remember { FocusRequester() }
    LaunchedEffect(page) { keyboard?.hide() }
    var targetKind by remember {
        mutableStateOf(if (iconOnly) GameMediaKind.ICON else GameMediaKind.COVER)
    }
    var captureSlot by remember { mutableIntStateOf(0) }
    var kind by remember { mutableStateOf(GameMediaKind.COVER) }
    var sectionBefore by remember { mutableStateOf(original) }
    var chosenGames by remember { mutableStateOf<Map<String, GameSourceMatch>>(emptyMap()) }
    var sectionGames by remember { mutableStateOf<Map<String, GameSourceMatch>>(emptyMap()) }
    var matches by remember { mutableStateOf<List<GameSourceMatch>>(emptyList()) }
    var results by remember { mutableStateOf<List<GameSourceImage>>(emptyList()) }
    var trailerResults by remember { mutableStateOf<List<GameTrailerResult>>(emptyList()) }
    var youtubeSearch by remember { mutableStateOf(false) }
    var youtubeBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    var useYouTubeVideo by remember { mutableStateOf<(() -> Unit)?>(null) }
    var notice by remember { mutableStateOf<LoadingNotice?>(null) }
    var youtubeLoading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }
    var workJob by remember { mutableStateOf<Job?>(null) }
    var autoMode by remember { mutableStateOf(false) }
    val entryFocus = remember { FocusRequester() }
    val imageFocus = remember { FocusRequester() }
    val sourceButtonFocus = remember { FocusRequester() }
    val matchFocus = remember { FocusRequester() }
    val imageResultsCache =
        remember(item.id) {
            mutableMapOf<Triple<String, Long, GameMediaKind>, List<GameSourceImage>>()
        }
    val imageGrid = rememberLazyGridState()
    val existingArtwork = rememberLauncherArtwork(item.id, item.icon)
    val artTabs =
        listOf(GameMediaKind.COVER, GameMediaKind.HERO, GameMediaKind.LOGO, GameMediaKind.ICON)
    val activeGame =
        chosenGames[provider]
            ?: draft.sourceId(provider).takeIf { it > 0 }?.let { GameSourceMatch(it, query) }
    val browseTabs =
        artTabs +
            if (!iconOnly && provider != "SteamGridDB")
                listOf(GameMediaKind.SCREENSHOTS)
            else emptyList()
    val currentUri =
        when (targetKind) {
            GameMediaKind.COVER -> draft.cover
            GameMediaKind.HERO -> draft.hero
            GameMediaKind.LOGO -> draft.logo
            GameMediaKind.ICON -> draft.icon
            GameMediaKind.SCREENSHOTS -> draft.screenshots.getOrNull(captureSlot).orEmpty()
            else -> draft.cover
        }
    fun returnToOptions(keep: Boolean) {
        workJob?.cancel()
        if (!keep) {
            draft = sectionBefore
            chosenGames = sectionGames
        }
        autoMode = false
        error = ""
        progress = ""
        page = ArtworkPage.OPTIONS
    }
    fun beginSection(target: GameMediaKind, video: Boolean = false) {
        sectionBefore = draft
        sectionGames = chosenGames
        targetKind = target
        kind =
            if (video) GameMediaKind.VIDEO
            else if (target == GameMediaKind.SCREENSHOTS && provider == "SteamGridDB")
                GameMediaKind.HERO
            else target
        captureSlot =
            draft.screenshots.indexOfFirst { it.isBlank() }.takeIf { it >= 0 }
                ?: draft.screenshots.size.coerceAtMost(5)
        error = ""
        progress = ""
        matches = emptyList()
        results = emptyList()
        autoMode = false
        page =
            when {
                video -> ArtworkPage.VIDEO
                target == GameMediaKind.INFORMATION -> ArtworkPage.INFORMATION
                else -> ArtworkPage.MATCHES
            }
    }
    fun setImage(url: String) {
        LauncherAudio.play(context, LauncherSound.CONFIRM)
        draft =
            when (targetKind) {
                GameMediaKind.COVER -> draft.copy(cover = url)
                GameMediaKind.HERO -> draft.copy(hero = url)
                GameMediaKind.LOGO -> draft.copy(logo = url)
                GameMediaKind.ICON -> draft.copy(icon = url)
                GameMediaKind.SCREENSHOTS -> draft.withCapture(captureSlot, url)
                else -> draft
            }
    }
    fun selectBrowseTab(tab: GameMediaKind) {
        kind = tab
        page =
            when (tab) {
                GameMediaKind.INFORMATION -> ArtworkPage.INFORMATION
                GameMediaKind.VIDEO -> ArtworkPage.VIDEO
                else -> ArtworkPage.IMAGES
            }
    }
    fun saveSection() {
        if (
            page == ArtworkPage.VIDEO &&
                draft.trailer.isNotBlank() &&
                youtubeVideoId(draft.trailer) == null
        ) {
            error = "Introduce un enlace de YouTube válido."
            return
        }
        LauncherAudio.play(context, LauncherSound.SAVE, fallback = LauncherSound.CONFIRM)
        returnToOptions(true)
    }
    fun selectMatch(game: GameSourceMatch) {
        chosenGames = chosenGames + (provider to game)
        draft = draft.withSourceId(provider, game.id)
        matches = emptyList()
        error = ""
        if (autoMode) {
            busy = true
            progress = ""
            notice = LoadingNotice("Buscando", "Buscando y preparando los elementos del juego…")
            workJob = scope.launch {
                try {
                    val warnings = linkedSetOf<String>()
                    draft =
                        GameSourceClient.complete(
                            context,
                            provider,
                            game,
                            draft,
                            onWarning = { warnings.add(it) },
                        ) {
                            notice = notice?.copy(message = it)
                        }
                    val available =
                        listOf(
                                draft.cover,
                                draft.hero,
                                draft.logo,
                                draft.icon,
                                draft.description,
                                draft.trailer,
                            )
                            .count { it.isNotBlank() } +
                            if (draft.screenshots.any { it.isNotBlank() }) 1 else 0
                    progress =
                        "Contenido preparado: " +
                            available +
                            " de 7 apartados disponibles. Revisa y pulsa Guardar."
                    error = warnings.joinToString("; ")
                    page = ArtworkPage.OPTIONS
                    autoMode = false
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    error = e.message.orEmpty()
                } finally {
                    busy = false
                    workJob = null
                    notice = null
                }
            }
        } else if (kind == GameMediaKind.INFORMATION) {
            if (provider == "SteamGridDB") {
                error = "Selecciona IGDB para importar información."
                return
            }
            busy = true
            notice = LoadingNotice("Cargando", "Obteniendo la información del juego…")
            workJob = scope.launch {
                try {
                    val info = GameSourceClient.information(context, game.id, provider)
                    draft =
                        draft.copy(
                            description = info.description.ifBlank { draft.description },
                            developer = info.developer.ifBlank { draft.developer },
                            publisher = info.publisher.ifBlank { draft.publisher },
                            release = info.release.ifBlank { draft.release },
                            genre = info.genre.ifBlank { draft.genre },
                            languages = info.languages.ifBlank { draft.languages },
                            rating = info.rating.ifBlank { draft.rating },
                            players = if (info.players > 0) info.players else draft.players,
                            ageRating = info.ageRating.ifBlank { draft.ageRating },
                            ageRatingImage = info.ageRatingImage.ifBlank { draft.ageRatingImage },
                            ageRatingOrganization =
                                info.ageRatingOrganization.ifBlank { draft.ageRatingOrganization },
                            descriptionLanguage = info.descriptionLanguage,
                            descriptionOriginal = info.descriptionOriginal,
                        )
                    page = ArtworkPage.INFORMATION
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    error = e.message.orEmpty()
                } finally {
                    busy = false
                    workJob = null
                    notice = null
                }
            }
        } else page = ArtworkPage.IMAGES
    }
    fun searchTrailers() {
        if (busy) return
        busy = true
        error = ""
        trailerResults = emptyList()
        youtubeSearch = false
        notice = LoadingNotice("Buscando", "Buscando tráileres del juego…")
        workJob = scope.launch {
            try {
                trailerResults =
                    kotlinx.coroutines.coroutineScope {
                        val catalog = async {
                            try {
                                GameSourceClient.searchTrailers(context, query)
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                emptyList()
                            }
                        }
                        val youtube = async { searchYouTubeTrailers(query) }
                        (youtube.await() + catalog.await())
                            .distinctBy { it.videoId }
                            .sortedByDescending { spanishTrailerScore(it.title) }
                    }
                if (trailerResults.isEmpty()) {
                    error =
                        "No se pudieron obtener resultados. Puedes abrir Buscar en YouTube y elegir un vídeo."
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = e.message ?: "No se pudieron cargar los tráileres."
            } finally {
                busy = false
                workJob = null
                notice = null
            }
        }
    }
    fun search() {
        if (busy) return
        busy = true
        error = ""
        progress = ""
        notice = LoadingNotice("Buscando", "Buscando coincidencias en " + provider + "…")
        workJob = scope.launch {
            var automatic: GameSourceMatch? = null
            try {
                matches = GameSourceClient.search(context, provider, query)
                results = emptyList()
                if (matches.isEmpty())
                    error =
                        "No hay coincidencias. Cambia el nombre en Opciones de scrapeo y vuelve a intentar."
                automatic = if (autoMode) chooseScrapeMatch(query, "", matches) else null
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = e.message.orEmpty()
            } finally {
                busy = false
                workJob = null
                notice = null
            }
            automatic?.let { selectMatch(it) }
        }
    }

    fun autoFill() {
        if (busy) return
        sectionBefore = draft
        sectionGames = chosenGames
        autoMode = true
        if ("IGDB" in AutomaticConsoleScraper.providers(context)) provider = "IGDB"
        val game =
            chosenGames[provider]
                ?: draft.sourceId(provider).takeIf { it > 0 }?.let { GameSourceMatch(it, query) }
        if (game != null) selectMatch(game)
        else {
            page = ArtworkPage.MATCHES
            search()
        }
    }
    val localPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch { importLauncherMedia(context, uri, ::setImage) }
            }
        }
    val soundPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    importLauncherMedia(context, uri) { local ->
                        draft = draft.copy(focusSound = local)
                        error = ""
                    }
                }
            }
        }
    fun saveAll() {
        if (busy) return
        if (query.isBlank()) {
            error = "Escribe el nombre del juego."
            return
        }
        val video = youtubeVideoId(draft.trailer)
        if (!iconOnly && draft.trailer.isNotBlank() && video == null) {
            error = "Revisa el enlace de YouTube."
            beginSection(GameMediaKind.INFORMATION, true)
            return
        }
        if (LauncherAudio.track(context, LauncherSound.LOADING) != null) LauncherAudio.claimAction()
        busy = true
        error = ""
        progress = ""
        notice = LoadingNotice("Guardando", "Aplicando los elementos de scrapeo…", 0f)
        val pending = draft
        val name = query.trim()
        workJob = scope.launch {
            try {
                val total =
                    if (iconOnly) (if (pending.icon.isNotBlank()) 1 else 0) + 1
                    else
                        listOf(
                                pending.cover,
                                pending.hero,
                                pending.logo,
                                pending.icon,
                                pending.ageRatingImage,
                            )
                            .count { it.isNotBlank() } +
                            pending.screenshots.count { it.isNotBlank() } +
                            1
                var completed = 0
                suspend fun image(uri: String): String {
                    if (uri.isBlank()) return ""
                    notice =
                        LoadingNotice(
                            "Guardando",
                            "Guardando elemento " + (completed + 1) + " de " + (total - 1) + "…",
                            completed.toFloat() / total,
                        )
                    val local = GameContentStore.importImage(context, uri)
                    completed++
                    notice = notice?.copy(progress = completed.toFloat() / total)
                    return local
                }
                val saved =
                    if (iconOnly) original.copy(icon = image(pending.icon))
                    else
                        pending.copy(
                            cover = image(pending.cover),
                            hero = image(pending.hero),
                            logo = image(pending.logo),
                            icon = image(pending.icon),
                            screenshots = pending.screenshots.map { image(it) },
                            trailer = video.orEmpty(),
                            ageRatingImage = image(pending.ageRatingImage),
                        )
                notice =
                    LoadingNotice(
                        "Guardando",
                        "Aplicando los elementos y la información del juego…",
                        completed.toFloat() / total,
                    )
                GameContentStore.saveForLauncher(
                    context,
                    item.id,
                    if (iconOnly) item.title else name,
                    saved,
                )
                notice = notice?.copy(progress = 1f)
                LauncherAudio.play(context, LauncherSound.SAVE)
                onSaved()
                onDismiss()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error = e.message ?: "No se pudo guardar el contenido."
            } finally {
                busy = false
                progress = ""
                workJob = null
                notice = null
            }
        }
    }
    fun closeSourcePicker() {
        LauncherAudio.play(context, LauncherSound.BACK)
        sourcePicker = false
    }
    fun back() {
        if (page == ArtworkPage.VIDEO && youtubeSearch) {
            youtubeSearch = false
            return
        }
        if (sourcePicker) {
            closeSourcePicker()
            return
        }
        LauncherAudio.play(context, LauncherSound.BACK)
        if (busy) workJob?.cancel()
        else if (page == ArtworkPage.OPTIONS) onDismiss() else returnToOptions(false)
    }
    LaunchedEffect(page, kind, results, matches, sourcePicker, notice != null) {
        if (!sourcePicker && notice == null) {
            withFrameNanos {}
            when {
                page == ArtworkPage.MATCHES && matches.isNotEmpty() -> {
                    inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)
                    matchFocus.requestFocus()
                }
                page == ArtworkPage.IMAGES && results.isNotEmpty() -> imageFocus.requestFocus()
                page == ArtworkPage.IMAGES -> sourceButtonFocus.requestFocus()
                else -> entryFocus.requestFocus()
            }
        }
    }
    LaunchedEffect(sourcePicker) {
        if (sourcePicker) {
            withFrameNanos {}
            sourceFocus.requestFocus()
        }
    }
    LaunchedEffect(page, provider, activeGame?.id, kind) {
        results = emptyList()
        val game = activeGame
        if (page != ArtworkPage.IMAGES || game == null) return@LaunchedEffect
        val cacheKey = Triple(provider, game.id, kind)
        error = ""
        imageResultsCache[cacheKey]?.let {
            results = it
            if (it.isEmpty()) error = "No hay imágenes en esta categoría de " + provider + "."
            return@LaunchedEffect
        }
        busy = true
        notice =
            LoadingNotice(
                "Cargando",
                "Buscando " + kind.label.lowercase() + " en " + provider + "…",
            )
        try {
            results = GameSourceClient.images(context, provider, game.id, kind)
            imageResultsCache[cacheKey] = results
            if (results.isEmpty()) error = "No hay imágenes en esta categoría de " + provider + "."
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message.orEmpty()
        } finally {
            busy = false
            notice = null
        }
    }
    Dialog(
        onDismissRequest = { back() },
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ImmersiveDialogChrome(playWindowSound = playWindowSound)
        CompositionLocalProvider(
            LocalMinimumInteractiveComponentSize provides 0.dp,
            LocalRippleConfiguration provides null,
        ) {
            Surface(
                Modifier.fillMaxSize()
                    .padding(horizontal = (86 * u).dp, vertical = (80 * u).dp)
                    .controllerState("game-artwork-window", true)
                    .controllerKeyInput { event ->
                        if (event.type != KeyEventType.KeyDown) false else
                            when (event.key) {
                                Key.Back,
                                Key.Escape,
                                Key.ButtonB -> {
                                    back()
                                    true
                                }
                                Key.ButtonY -> {
                                    if (!busy) {
                                        if (page == ArtworkPage.OPTIONS) saveAll()
                                        else saveSection()
                                    }
                                    true
                                }
                                Key.ButtonL1,
                                Key.ButtonR1 -> {
                                    if (
                                        page == ArtworkPage.IMAGES &&
                                            activeGame != null &&
                                            !busy
                                    )
                                        selectBrowseTab(
                                            browseTabs[
                                                (browseTabs.indexOf(kind).coerceAtLeast(0) +
                                                        if (event.key == Key.ButtonR1) 1 else -1)
                                                    .coerceIn(0, browseTabs.lastIndex)]
                                        )
                                    true
                                }
                                else -> busy
                            }
                    },
                shape = RoundedCornerShape((24 * u).dp),
            ) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.width((772 * u).dp)
                            .fillMaxHeight()
                            .zIndex(2f)
                            .artworkCardShadow(0f, verticalSeparation = true)
                            .padding((54 * u).dp),
                        verticalArrangement = Arrangement.spacedBy((30 * u).dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy((18 * u).dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ControllerHints(
                                listOf("B" to if (page != ArtworkPage.OPTIONS) "Volver" else if (selectionProgress.isBlank()) "Cerrar" else "Terminar selección",
                                    "Y" to "Guardar"),
                                containerColor = MaterialTheme.colorScheme.background,
                            ) { key ->
                                if (key == "B") back()
                                else if (!busy) { if (page == ArtworkPage.OPTIONS) saveAll() else saveSection() }
                            }
                        }
                        if (page == ArtworkPage.VIDEO) {
                            val video = youtubeVideoId(draft.trailer)
                            var playing by remember(video, youtubeSearch) { mutableStateOf(false) }
                            Column(
                                Modifier.fillMaxWidth().weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement =
                                    Arrangement.spacedBy((18 * u).dp, Alignment.CenterVertically),
                            ) {
                                Box(
                                    Modifier.controllerState("artwork-video-preview", video != null)
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape((16 * u).dp))
                                        .background(artworkTileColor()),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (video == null) Text("Sin tráiler seleccionado")
                                    else if (playing)
                                        YouTubeTrailer(
                                            video,
                                            Modifier.fillMaxSize(),
                                            showExternalLink = false,
                                        )
                                    else
                                        SourceImage(
                                            "https://i.ytimg.com/vi/$video/mqdefault.jpg",
                                            Modifier.fillMaxSize(),
                                            1200,
                                            ContentScale.Fit,
                                        )
                                }
                                if (video != null) {
                                    ContentButton(
                                        onClick = { playing = !playing },
                                        containerColor = MaterialTheme.colorScheme.background,
                                        modifier = Modifier.fillMaxWidth().height((72 * u).dp),
                                    ) {
                                        Text(
                                            if (playing) "Detener vista previa"
                                            else "Reproducir vista previa"
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(
                                Modifier.fillMaxWidth()
                                    .weight(1f)
                                    .clip(RoundedCornerShape((20 * u).dp))
                                    .background(
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = .20f)
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                val preview = if (page == ArtworkPage.OPTIONS) when (previewSlot) {
                                    0 -> draft.cover
                                    1 -> draft.hero
                                    2 -> draft.logo
                                    3 -> draft.icon
                                    4 -> draft.screenshots.firstOrNull { it.isNotBlank() }.orEmpty()
                                    5 -> youtubeVideoId(draft.trailer)?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }.orEmpty()
                                    else -> ""
                                } else currentUri
                                if (page == ArtworkPage.SOUND || (page == ArtworkPage.OPTIONS && previewSlot == 7))
                                    Text("♪", fontSize = (96 * u).designSp())
                                else if (preview.isNotBlank())
                                    SourceImage(
                                        preview,
                                        Modifier.fillMaxSize(),
                                        1200,
                                        ContentScale.Fit,
                                    )
                                else if ((page != ArtworkPage.OPTIONS || previewSlot == 3) && existingArtwork != null)
                                    Image(
                                        existingArtwork,
                                        null,
                                        Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Fit,
                                    )
                            }
                        }
                        if (page != ArtworkPage.SOUND && page != ArtworkPage.VIDEO && !iconOnly)
                            ContentButton(
                                enabled = !busy,
                                onClick = { autoFill() },
                                containerColor = MaterialTheme.colorScheme.background,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .height((102 * u).dp)
                                        .controllerState("artwork-complete", false),
                            ) {
                                Text("⟳", fontSize = (48 * u).designSp())
                                Spacer(Modifier.width((16 * u).dp))
                                Text(
                                    "Extracción automática",
                                    fontSize = (34 * u).designSp(),
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        if (page != ArtworkPage.SOUND && page != ArtworkPage.VIDEO)
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val sourceMenuWidth = maxWidth
                                ContentButton(
                                    enabled = !busy,
                                    onClick = { sourcePicker = true },
                                    containerColor = MaterialTheme.colorScheme.background,
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .height((102 * u).dp)
                                            .focusRequester(sourceButtonFocus)
                                            .controllerState("artwork-source", false),
                                ) {
                                    ArtworkSourceGlyph()
                                    Spacer(Modifier.width((20 * u).dp))
                                    Text(
                                        provider + " ▾",
                                        fontSize = (34 * u).designSp(),
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                val menuInset =
                                    with(LocalDensity.current) { (12 * u).dp.roundToPx() }
                                val menuPosition =
                                    remember(menuInset) {
                                        object : androidx.compose.ui.window.PopupPositionProvider {
                                            override fun calculatePosition(
                                                anchorBounds: androidx.compose.ui.unit.IntRect,
                                                windowSize: androidx.compose.ui.unit.IntSize,
                                                layoutDirection:
                                                    androidx.compose.ui.unit.LayoutDirection,
                                                popupContentSize: androidx.compose.ui.unit.IntSize,
                                            ): androidx.compose.ui.unit.IntOffset {
                                                val x =
                                                    (anchorBounds.left - menuInset).coerceIn(
                                                        0,
                                                        (windowSize.width - popupContentSize.width)
                                                            .coerceAtLeast(0),
                                                    )
                                                val y =
                                                    if (
                                                        anchorBounds.bottom +
                                                            popupContentSize.height <=
                                                            windowSize.height
                                                    )
                                                        anchorBounds.bottom
                                                    else anchorBounds.top - popupContentSize.height
                                                return androidx.compose.ui.unit.IntOffset(
                                                    x,
                                                    y.coerceIn(
                                                        0,
                                                        (windowSize.height -
                                                                popupContentSize.height)
                                                            .coerceAtLeast(0),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                if (sourcePicker)
                                    androidx.compose.ui.window.Popup(
                                        popupPositionProvider = menuPosition,
                                        onDismissRequest = ::closeSourcePicker,
                                        properties = launcherPopupProperties(),
                                    ) {
                                        ImmersivePopupChrome()
                                        val focusManager = LocalFocusManager.current
                                        Box(
                                            Modifier.alpha(LocalTemporaryLauncherOpacity.current)
                                                .padding((12 * u).dp)
                                        ) {
                                            Column(
                                                Modifier.width(sourceMenuWidth)
                                                    .heightIn(max = (650 * u).dp)
                                                    .background(
                                                        MaterialTheme.colorScheme.surface,
                                                        RoundedCornerShape((20 * u).dp),
                                                    )
                                                    .padding(horizontal = 8.dp)
                                                    .padding(vertical = 6.dp)
                                                    .verticalScroll(rememberScrollState())
                                                    .controllerState("artwork-source-bubble", true)
                                                    .controllerKeyInput { event ->
                                                        when (event.key) {
                                                            Key.ButtonB,
                                                            Key.Back,
                                                            Key.Escape -> {
                                                                if (
                                                                    event.type ==
                                                                        KeyEventType.KeyDown
                                                                )
                                                                    closeSourcePicker()
                                                                true
                                                            }
                                                            Key.DirectionUp,
                                                            Key.DirectionDown -> {
                                                                val direction =
                                                                    if (
                                                                        event.key == Key.DirectionUp
                                                                    )
                                                                        FocusDirection.Up
                                                                    else FocusDirection.Down
                                                                if (
                                                                    event.type ==
                                                                        KeyEventType.KeyDown &&
                                                                        focusManager.moveFocus(
                                                                            direction
                                                                        )
                                                                ) {
                                                                    LauncherAudio.play(
                                                                        context,
                                                                        LauncherSound.NAVIGATION,
                                                                    )
                                                                }
                                                                true
                                                            }
                                                            else -> false
                                                        }
                                                    }
                                            ) {
                                                listOf("IGDB", "SteamGridDB")
                                                    .forEach { source ->
                                                        val choose = {
                                                            LauncherAudio.play(
                                                                context,
                                                                LauncherSound.CONFIRM,
                                                            )
                                                            provider = source
                                                            if (
                                                                source == "SteamGridDB" &&
                                                                    kind !in artTabs
                                                            ) {
                                                                kind = GameMediaKind.HERO
                                                            }
                                                            sourcePicker = false
                                                            matches = emptyList()
                                                            error = ""
                                                            if (
                                                                page == ArtworkPage.IMAGES &&
                                                                    chosenGames[source] == null &&
                                                                    draft.sourceId(source) <= 0
                                                            )
                                                                page = ArtworkPage.MATCHES
                                                        }
                                                        ArtworkSourceMenuItem(
                                                            source,
                                                            choose,
                                                            modifier =
                                                                if (source == provider)
                                                                    Modifier.focusRequester(
                                                                        sourceFocus
                                                                    )
                                                                else Modifier,
                                                            marked = source == provider,
                                                        )
                                                    }
                                                HorizontalDivider(
                                                    Modifier.padding(
                                                        horizontal = 8.dp,
                                                        vertical = 4.dp,
                                                    )
                                                )
                                                val addLocal = {
                                                    LauncherAudio.play(
                                                        context,
                                                        LauncherSound.CONFIRM,
                                                    )
                                                    sourcePicker = false
                                                    localPicker.launch(arrayOf("image/*"))
                                                }
                                                ArtworkSourceMenuItem(
                                                    "Agregar imagen del dispositivo",
                                                    addLocal,
                                                    enabled =
                                                        targetKind != GameMediaKind.INFORMATION,
                                                )
                                            }
                                        }
                                    }
                            }
                    }
                    // Margen común del encabezado, resultados y navegador de vídeos.
                    val videoPanelSpacing = (28 * u).dp
                    Box(Modifier.weight(1f).fillMaxHeight().background(artworkPanelColor())) {
                        Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement =
                                Arrangement.spacedBy(
                                    if (page == ArtworkPage.VIDEO) videoPanelSpacing
                                    else (18 * u).dp
                                ),
                        ) {

                            // The header surface stays outside page transitions.
                            Box(
                                Modifier.fillMaxWidth()
                                    .height(
                                        if (page == ArtworkPage.VIDEO)
                                            (64 * u).dp + videoPanelSpacing
                                        else (128 * u).dp
                                    )
                                    .zIndex(1f)
                                    .then(
                                        if (page == ArtworkPage.VIDEO) Modifier
                                        else
                                            Modifier.artworkCardShadow(0f)
                                                .background(MaterialTheme.colorScheme.surface)
                                    )
                            ) {
                                if (page == ArtworkPage.OPTIONS) {
                                    Box(
                                        Modifier.fillMaxSize().padding(horizontal = (44 * u).dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text("Extracción", fontSize = (34 * u).designSp(), fontWeight = FontWeight.Bold)
                                    }
                                } else if (page == ArtworkPage.VIDEO) {
                                    Row(
                                        Modifier.fillMaxSize()
                                            .padding(
                                                start = videoPanelSpacing,
                                                end = videoPanelSpacing,
                                                top = videoPanelSpacing,
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy((12 * u).dp),
                                    ) {
                                        ContentButton(
                                            ::searchTrailers,
                                            Modifier.height((64 * u).dp).focusRequester(entryFocus),
                                            enabled = !busy,
                                            containerColor = artworkTileColor(),
                                        ) {
                                            Text(
                                                "Buscar tráileres",
                                                fontSize = (25 * u).designSp(),
                                                maxLines = 1,
                                            )
                                        }
                                        if (youtubeSearch)
                                            VerticalDivider(
                                                Modifier.height((40 * u).dp),
                                                color = MaterialTheme.colorScheme.outlineVariant,
                                            )
                                        ContentButton(
                                            {
                                                youtubeSearch = true
                                                error = ""
                                            },
                                            Modifier.height((64 * u).dp),
                                            enabled = !busy,
                                            containerColor = artworkTileColor(),
                                        ) {
                                            Text(
                                                "Buscar en YouTube",
                                                fontSize = (25 * u).designSp(),
                                                maxLines = 1,
                                            )
                                        }
                                        if (youtubeSearch) {
                                            ContentButton(
                                                {
                                                    youtubeBack?.invoke()
                                                        ?: run { youtubeSearch = false }
                                                },
                                                Modifier.height((64 * u).dp),
                                                containerColor = artworkTileColor(),
                                            ) {
                                                Text(
                                                    "Atrás",
                                                    fontSize = (25 * u).designSp(),
                                                    maxLines = 1,
                                                )
                                            }
                                            useYouTubeVideo?.let { useVideo ->
                                                ContentButton(
                                                    useVideo,
                                                    Modifier.height((64 * u).dp),
                                                    containerColor = artworkTileColor(),
                                                ) {
                                                    Text(
                                                        "Usar este vídeo",
                                                        fontSize = (25 * u).designSp(),
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else if (page == ArtworkPage.SOUND || page == ArtworkPage.INFORMATION || page == ArtworkPage.MATCHES) {
                                    Text(
                                        when (page) {
                                            ArtworkPage.INFORMATION -> "Información"
                                            ArtworkPage.MATCHES -> "Coincidencias"
                                            else -> "Sonido del juego"
                                        },
                                        Modifier.align(Alignment.CenterStart)
                                            .padding(horizontal = (44 * u).dp),
                                        fontSize = (36 * u).designSp(),
                                        fontWeight = FontWeight.Bold,
                                    )
                                } else {
                                    val shoulderWidth = (80 * u).dp
                                    val shoulderHeight = (48 * u).dp
                                    Row(
                                        Modifier.fillMaxSize().padding(horizontal = (44 * u).dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy((20 * u).dp),
                                    ) {
                                        ShoulderBadge(
                                            "L1",
                                            Modifier.size(shoulderWidth, shoulderHeight),
                                        )
                                        Row(
                                            Modifier.weight(1f)
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement =
                                                Arrangement.spacedBy((18 * u).dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val headerTabs =
                                                if (activeGame != null) browseTabs else artTabs
                                            headerTabs.forEach { tab ->
                                                val chooseTab = {
                                                    LauncherAudio.play(
                                                        context,
                                                        LauncherSound.CONFIRM,
                                                    )
                                                    if (
                                                        page == ArtworkPage.OPTIONS ||
                                                            activeGame == null
                                                    ) {
                                                        beginSection(
                                                            if (iconOnly) GameMediaKind.ICON
                                                            else tab
                                                        )
                                                        kind = tab
                                                    } else selectBrowseTab(tab)
                                                }
                                                Box(
                                                    Modifier.height((60 * u).dp)
                                                        .background(
                                                            androidx.compose.ui.graphics.Brush.linearGradient(if (kind == tab) launcherAccentColors(LocalLauncherOutlineColor.current) else listOf(Color.Transparent, Color.Transparent)),
                                                            RoundedCornerShape((5 * u).dp),
                                                        )
                                                        .focusProperties { canFocus = false }
                                                        .launcherClickable(
                                                            interactionSource =
                                                                remember {
                                                                    androidx.compose.foundation
                                                                        .interaction
                                                                        .MutableInteractionSource()
                                                                },
                                                            indication = null,
                                                            onClick = chooseTab,
                                                        )
                                                        .padding(horizontal = (16 * u).dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        tab.label,
                                                        fontSize = (36 * u).designSp(),
                                                        lineHeight = (44 * u).designSp(),
                                                        maxLines = 1,
                                                        color =
                                                            if (kind == tab) Color.White
                                                            else
                                                                MaterialTheme.colorScheme.onSurface,
                                                        fontWeight = FontWeight.Bold,
                                                        style =
                                                            MaterialTheme.typography.titleMedium
                                                                .copy(
                                                                    platformStyle =
                                                                        androidx.compose.ui.text
                                                                            .PlatformTextStyle(
                                                                                includeFontPadding =
                                                                                    false
                                                                            )
                                                                ),
                                                    )
                                                }
                                            }
                                        }
                                        ShoulderBadge(
                                            "R1",
                                            Modifier.size(shoulderWidth, shoulderHeight),
                                        )
                                    }
                                }
                            }
                            LauncherTransition(page, Modifier.fillMaxWidth().weight(1f)) { shownPage
                                ->
                                Column(
                                    Modifier.fillMaxSize()
                                        .padding(
                                            if (shownPage == ArtworkPage.VIDEO)
                                                PaddingValues(
                                                    start = videoPanelSpacing,
                                                    end = videoPanelSpacing,
                                                    bottom = videoPanelSpacing,
                                                )
                                            else
                                                PaddingValues(
                                                    start = (44 * u).dp,
                                                    end = (26 * u).dp,
                                                    top = (30 * u).dp,
                                                    bottom = (20 * u).dp,
                                                )
                                        ),
                                    verticalArrangement = Arrangement.spacedBy((18 * u).dp),
                                ) {
                                    when (shownPage) {
                                        ArtworkPage.OPTIONS -> {
                                            val cards =
                                                if (iconOnly) listOf(3 to "Icono / Grid")
                                                else
                                                    listOf(
                                                        0 to "Portada de la ficha",
                                                        1 to "Hero",
                                                        2 to "Logo",
                                                        3 to "Icono / Grid",
                                                        4 to "Capturas",
                                                        7 to "Sonido del juego",
                                                        5 to "YouTube",
                                                        6 to "Información",
                                                    )
                                            LazyVerticalGrid(
                                                GridCells.Fixed(8),
                                                contentPadding = PaddingValues((16 * u).dp),
                                                modifier =
                                                    Modifier.weight(1f)
                                                        .fillMaxWidth(.86f)
                                                        .align(Alignment.CenterHorizontally),
                                                horizontalArrangement =
                                                    Arrangement.spacedBy((32 * u).dp),
                                                verticalArrangement =
                                                    Arrangement.spacedBy((32 * u).dp),
                                            ) {
                                                cards.forEachIndexed { index, (slot, label) ->
                                                    item(
                                                        span = {
                                                            GridItemSpan(if (iconOnly) 4 else 2)
                                                        }
                                                    ) {
                                                        val uri =
                                                            when (slot) {
                                                                0 -> draft.cover
                                                                1 -> draft.hero
                                                                2 -> draft.logo
                                                                3 -> draft.icon
                                                                4 ->
                                                                    draft.screenshots
                                                                        .firstOrNull {
                                                                            it.isNotBlank()
                                                                        }
                                                                        .orEmpty()
                                                                5 ->
                                                                    youtubeVideoId(draft.trailer)
                                                                        ?.let {
                                                                            "https://i.ytimg.com/vi/" +
                                                                                it +
                                                                                "/hqdefault.jpg"
                                                                        }
                                                                        .orEmpty()
                                                                else -> ""
                                                            }
                                                        ArtworkOptionCard(
                                                            label,
                                                            uri,
                                                            slot,
                                                            Modifier.onFocusChanged { if (it.hasFocus) previewSlot = slot }.then(
                                                                if (index == 0)
                                                                    Modifier.focusRequester(
                                                                        entryFocus
                                                                    )
                                                                else Modifier
                                                            ),
                                                            informationReady =
                                                                (slot == 6 &&
                                                                    draft.hasGameInformation()) ||
                                                                    (slot == 7 &&
                                                                        draft.focusSound
                                                                            .isNotBlank()),
                                                            showFocus = !sourcePicker,
                                                        ) {
                                                            if (slot == 7) {
                                                                sectionBefore = draft
                                                                sectionGames = chosenGames
                                                                error = ""
                                                                progress = ""
                                                                page = ArtworkPage.SOUND
                                                            } else {
                                                                if (slot == 5) {
                                                                    trailerResults = emptyList()
                                                                    youtubeSearch = false
                                                                }
                                                                beginSection(
                                                                    when (slot) {
                                                                        0 -> GameMediaKind.COVER
                                                                        1 -> GameMediaKind.HERO
                                                                        2 -> GameMediaKind.LOGO
                                                                        3 -> GameMediaKind.ICON
                                                                        4 ->
                                                                            GameMediaKind
                                                                                .SCREENSHOTS
                                                                        else ->
                                                                            GameMediaKind
                                                                                .INFORMATION
                                                                    },
                                                                    slot == 5,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        ArtworkPage.SOUND -> {
                                            Text(
                                                if (draft.focusSound.isBlank()) "Sin pista asignada"
                                                else "Pista asignada"
                                            )
                                            ContentButton(
                                                onClick = {
                                                    soundPicker.launch(arrayOf("audio/*"))
                                                },
                                                modifier = Modifier.focusRequester(entryFocus),
                                                containerColor = artworkTileColor(),
                                            ) {
                                                Text("Elegir pista de audio")
                                            }
                                            if (draft.focusSound.isNotBlank()) {
                                                ContentOutlinedButton(
                                                    onClick = {
                                                        draft = draft.copy(focusSound = "")
                                                    }
                                                ) {
                                                    Text("Quitar pista")
                                                }
                                            }
                                        }
                                        ArtworkPage.MATCHES -> {
                                            ContentButton(
                                                enabled = !busy,
                                                onClick = { search() },
                                                containerColor = artworkTileColor(),
                                                modifier =
                                                    Modifier.focusRequester(entryFocus)
                                                        .controllerState("artwork-search", false),
                                            ) {
                                                Text("Buscar coincidencias")
                                            }
                                            val matchList =
                                                androidx.compose.foundation.lazy
                                                    .rememberLazyListState()
                                            Row(
                                                Modifier.fillMaxWidth().weight(1f),
                                                horizontalArrangement =
                                                    Arrangement.spacedBy((20 * u).dp),
                                            ) {
                                                androidx.compose.foundation.lazy.LazyColumn(
                                                    state = matchList,
                                                    contentPadding = PaddingValues(6.dp),
                                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                                    verticalArrangement =
                                                        Arrangement.spacedBy((16 * u).dp),
                                                ) {
                                                    items(matches.size) { index ->
                                                        val game = matches[index]
                                                        var focused by remember {
                                                            mutableStateOf(false)
                                                        }
                                                        val accent =
                                                            LocalLauncherOutlineColor.current
                                                        val highlighted = focused && !sourcePicker
                                                        val ink =
                                                            if (highlighted)
                                                                selectedAccentInk(accent)
                                                            else MaterialTheme.colorScheme.onSurface
                                                        val activate = {
                                                            LauncherAudio.confirmAction(context) {
                                                                selectMatch(game)
                                                            }
                                                        }
                                                        Column(
                                                            Modifier.fillMaxWidth()
                                                                .then(
                                                                    if (index == 0)
                                                                        Modifier.focusRequester(
                                                                            matchFocus
                                                                        )
                                                                    else Modifier
                                                                )
                                                                .onFocusChanged {
                                                                    focused = it.isFocused
                                                                }
                                                                .revealOnFocus()
                                                                .background(
                                                                    artworkTileColor(),
                                                                    RoundedCornerShape((18 * u).dp),
                                                                )
                                                                .designCategorySelection(
                                                                    highlighted,
                                                                    accent,
                                                                    focused = highlighted,
                                                                    fitRowWidth = true,

                                                                )
                                                                .controllerKeyInput { event ->
                                                                    if (
                                                                        event.type ==
                                                                            KeyEventType.KeyDown &&
                                                                            event.key == Key.ButtonA
                                                                    ) {
                                                                        activate()
                                                                        true
                                                                    } else false
                                                                }
                                                                .launcherClickable(
                                                                    interactionSource =
                                                                        remember {
                                                                            androidx.compose
                                                                                .foundation
                                                                                .interaction
                                                                                .MutableInteractionSource()
                                                                        },
                                                                    indication = null,
                                                                    onClick = activate,
                                                                )
                                                                .padding(
                                                                    horizontal = 24.dp,
                                                                    vertical = (20 * u).dp,
                                                                )
                                                        ) {
                                                            Text(game.name, color = ink)
                                                            if (game.platform.isNotBlank())
                                                                Text(
                                                                    game.platform,
                                                                    style =
                                                                        MaterialTheme.typography
                                                                            .bodySmall,
                                                                    color = ink,
                                                                )
                                                        }
                                                    }
                                                }
                                                val rail by
                                                    remember(matchList, matches.size) {
                                                        derivedStateOf {
                                                            val layout = matchList.layoutInfo
                                                            gridScrollRailMetrics(
                                                                matches.size,
                                                                1,
                                                                layout.visibleItemsInfo
                                                                    .firstOrNull()
                                                                    ?.size ?: 0,
                                                                layout.mainAxisItemSpacing,
                                                                layout.viewportSize.height,
                                                                layout.beforeContentPadding,
                                                                layout.afterContentPadding,
                                                                matchList.firstVisibleItemIndex,
                                                                matchList
                                                                    .firstVisibleItemScrollOffset,
                                                                matchList.canScrollBackward,
                                                                matchList.canScrollForward,
                                                            )
                                                        }
                                                    }
                                                DesignScrollRail(
                                                    rail.position,
                                                    rail.visibleFraction,
                                                    Modifier.width((16 * u).dp).fillMaxHeight(),
                                                )
                                            }
                                        }
                                        ArtworkPage.IMAGES -> {
                                            if (targetKind == GameMediaKind.SCREENSHOTS) {
                                                Text(
                                                    "Elige una posición y después la imagen. Puedes usar grids, heroes, logos o iconos.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                                Row(
                                                    horizontalArrangement =
                                                        Arrangement.spacedBy((12 * u).dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    repeat(6) { slot ->
                                                        ContentOutlinedButton(
                                                            onClick = { captureSlot = slot }
                                                        ) {
                                                            Text(
                                                                (slot + 1).toString() +
                                                                    if (
                                                                        draft.screenshots
                                                                            .getOrNull(slot)
                                                                            .isNullOrBlank()
                                                                    )
                                                                        ""
                                                                    else " ✓",
                                                                color =
                                                                    if (captureSlot == slot)
                                                                        LocalLauncherOutlineColor
                                                                            .current
                                                                    else
                                                                        MaterialTheme.colorScheme
                                                                            .onSurface,
                                                            )
                                                        }
                                                    }
                                                    ContentTextButton(
                                                        onClick = {
                                                            draft =
                                                                draft.withCapture(captureSlot, "")
                                                        }
                                                    ) {
                                                        Text("Vaciar")
                                                    }
                                                }
                                            }
                                            ArtworkResultsGrid(
                                                results,
                                                kind,
                                                targetKind,
                                                draft.screenshots,
                                                currentUri,
                                                imageGrid,
                                                imageFocus,
                                                Modifier.weight(1f),
                                                showFocus = !sourcePicker,
                                                onSelect = ::setImage,
                                            )
                                            if (targetKind == GameMediaKind.SCREENSHOTS)
                                                Text(
                                                    "Capturas seleccionadas: " +
                                                        draft.screenshots.count {
                                                            it.isNotBlank()
                                                        } +
                                                        " / 6"
                                                )
                                        }
                                        ArtworkPage.INFORMATION -> {
                                            ContentOutlinedButton(
                                                onClick = {
                                                    page = ArtworkPage.MATCHES
                                                    matches = emptyList()
                                                },
                                                modifier = Modifier.focusRequester(entryFocus),
                                            ) {
                                                Text("Buscar información")
                                            }
                                            Column(
                                                Modifier.weight(1f)
                                                    .verticalScroll(rememberScrollState()),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                ContentField(
                                                    "Descripción",
                                                    draft.description,
                                                    false,
                                                ) {
                                                    draft = draft.copy(description = it)
                                                }
                                                ContentField("Desarrollador", draft.developer) {
                                                    draft = draft.copy(developer = it)
                                                }
                                                ContentField("Editor", draft.publisher) {
                                                    draft = draft.copy(publisher = it)
                                                }
                                                ContentField("Lanzamiento", draft.release) {
                                                    draft = draft.copy(release = it)
                                                }
                                                ContentField("Géneros", draft.genre) {
                                                    draft = draft.copy(genre = it)
                                                }
                                                ContentField("Idiomas", draft.languages) {
                                                    draft = draft.copy(languages = it)
                                                }
                                                ContentField("Valoración (0–5)", draft.rating) {
                                                    draft = draft.copy(rating = it)
                                                }
                                                ContentField(
                                                    "Jugadores",
                                                    draft.players
                                                        .takeIf { it > 0 }
                                                        ?.toString()
                                                        .orEmpty(),
                                                ) {
                                                    draft =
                                                        draft.copy(
                                                            players =
                                                                it.toIntOrNull()?.coerceIn(0, 64)
                                                                    ?: 0
                                                        )
                                                }
                                                ContentField(
                                                    "Clasificación de edad",
                                                    draft.ageRating,
                                                ) {
                                                    draft = draft.copy(ageRating = it)
                                                }
                                            }
                                        }
                                        ArtworkPage.VIDEO -> {
                                            Column(Modifier.weight(1f).fillMaxWidth()) {
                                                if (youtubeSearch) {
                                                    ArtworkYouTubeSearch(
                                                        query,
                                                        Modifier.fillMaxWidth().weight(1f),
                                                        onLoadingChanged = { youtubeLoading = it },
                                                        onBackChanged = { youtubeBack = it },
                                                        onUseVideoChanged = {
                                                            useYouTubeVideo = it
                                                        },
                                                    ) { id ->
                                                        draft =
                                                            draft.copy(
                                                                trailer = id,
                                                                trailerLanguage = "",
                                                            )
                                                    }
                                                } else
                                                    Column(
                                                        Modifier.weight(1f)
                                                            .fillMaxWidth()
                                                            .verticalScroll(rememberScrollState()),
                                                        verticalArrangement =
                                                            Arrangement.spacedBy((22 * u).dp),
                                                    ) {
                                                        for (result in trailerResults) {
                                                            val accent =
                                                                LocalLauncherOutlineColor.current
                                                            val marked =
                                                                youtubeVideoId(draft.trailer) ==
                                                                    result.videoId
                                                            val spanishInTitle =
                                                                spanishTrailerScore(result.title) >
                                                                    0
                                                            val ink =
                                                                if (marked)
                                                                    selectedAccentInk(accent)
                                                                else
                                                                    MaterialTheme.colorScheme
                                                                        .onSurface
                                                            var focused by
                                                                remember(result.videoId) {
                                                                    mutableStateOf(false)
                                                                }
                                                            val choose = {
                                                                LauncherAudio.confirmAction(
                                                                    context
                                                                ) {
                                                                    draft =
                                                                        draft.copy(
                                                                            trailer =
                                                                                result.videoId,
                                                                            trailerLanguage =
                                                                                if (spanishInTitle)
                                                                                    "es"
                                                                                else "",
                                                                        )
                                                                }
                                                            }
                                                            Column(
                                                                Modifier.fillMaxWidth()
                                                                    .onFocusChanged {
                                                                        focused = it.isFocused
                                                                    }
                                                                    .revealOnFocus()
                                                                    .background(
                                                                        artworkTileColor(),
                                                                        RoundedCornerShape(8.dp),
                                                                    )
                                                                    .designCategorySelection(
                                                                        marked,
                                                                        accent,
                                                                        focused = focused,
                                                                        fitRowWidth = true,

                                                                    )
                                                                    .controllerKeyInput { event ->
                                                                        if (
                                                                            event.type ==
                                                                                KeyEventType
                                                                                    .KeyDown &&
                                                                                event.key ==
                                                                                    Key.ButtonA
                                                                        ) {
                                                                            choose()
                                                                            true
                                                                        } else false
                                                                    }
                                                                    .launcherClickable(
                                                                        interactionSource =
                                                                            remember {
                                                                                MutableInteractionSource()
                                                                            },
                                                                        indication = null,
                                                                        onClick = choose,
                                                                    )
                                                                    .padding(
                                                                        horizontal = 24.dp,
                                                                        vertical = 10.dp,
                                                                    )
                                                            ) {
                                                                Text(
                                                                    result.title,
                                                                    fontWeight = FontWeight.Medium,
                                                                    color = ink,
                                                                )
                                                                val language =
                                                                    if (spanishInTitle)
                                                                        "Español indicado en el título"
                                                                    else "Idioma sin confirmar"
                                                                Text(
                                                                    "${result.gameTitle} · ${result.source} · $language",
                                                                    style =
                                                                        MaterialTheme.typography
                                                                            .bodySmall,
                                                                    color = ink,
                                                                )
                                                            }
                                                        }
                                                        Text(
                                                            "Guarda la selección para volver. El guardado final aplica todos los cambios.",
                                                            style =
                                                                MaterialTheme.typography.bodySmall,
                                                        )
                                                    }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val feedback = listOf(error, progress).filter { it.isNotBlank() }.distinct().joinToString("\n")
                        var visibleMessage by remember { mutableStateOf("") }
                        LaunchedEffect(feedback, notice != null) {
                            visibleMessage = if (notice == null) feedback else ""
                            if (visibleMessage.isNotEmpty()) {
                                kotlinx.coroutines.delay(4000)
                                visibleMessage = ""
                                error = ""
                                progress = ""
                            }
                        }
                        if (visibleMessage.isNotEmpty()) Surface(
                            Modifier.align(Alignment.BottomEnd).padding((20*u).dp).widthIn(max = (720*u).dp),
                            shape = RoundedCornerShape((32*u).dp), color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 3.dp,
                        ) { Text(visibleMessage, Modifier.padding(horizontal = (22*u).dp, vertical = (12*u).dp), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
    (notice ?: if (youtubeLoading) LoadingNotice("Cargando", "Cargando YouTube…") else null)?.let {
        LoadingNoticeWindow(it)
    }
}

// BLOQUE: EXTRACCIÓN: CASILLAS Y VISTA DE YOUTUBE
@Composable
private fun ArtworkOptionCard(
    label: String,
    uri: String,
    index: Int,
    modifier: Modifier = Modifier,
    informationReady: Boolean = false,
    showFocus: Boolean = true,
    onClick: () -> Unit,
) {
    val u = designUnit()
    val context = LocalContext.current
    val activate = {
        LauncherAudio.play(context, LauncherSound.CONFIRM)
        onClick()
    }
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .controllerState("artwork-option-" + index, focused)
            .onFocusChanged { focused = it.isFocused }
            .revealOnFocus()
            .controllerKeyInput { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.ButtonA) {
                    activate()
                    true
                } else false
            }
            .launcherClickable(
                interactionSource =
                    remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = activate,
            )
            .semantics {
                stateDescription =
                    if (informationReady) "Hecho"
                    else if (uri.isNotBlank()) "Asignado" else "Sin asignar"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy((12 * u).dp),
    ) {
        Box(
            Modifier.fillMaxWidth()
                .aspectRatio(1f)
                .artworkSelectionOutline(focused && showFocus, LocalLauncherOutlineColor.current)
                .clip(RoundedCornerShape((18 * u).dp))
                .background(artworkTileColor()),
            contentAlignment = Alignment.Center,
        ) {
            if (uri.isNotBlank()) SourceImage(uri, Modifier.fillMaxSize(), scale = ContentScale.Fit)
            else if (informationReady)
                Text("Hecho", fontSize = (30 * u).designSp(), fontWeight = FontWeight.Bold)
            else Text("+", fontSize = (60 * u).designSp(), fontWeight = FontWeight.Bold)
        }
        Text(label, fontSize = (25 * u).designSp(), maxLines = 1)
    }
}

@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ArtworkYouTubeSearch(
    query: String,
    modifier: Modifier,
    onLoadingChanged: (Boolean) -> Unit,
    onBackChanged: ((() -> Unit)?) -> Unit,
    onUseVideoChanged: ((() -> Unit)?) -> Unit,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    val searchTerm = "$query español latino"
    val searchRegion = "MX"
    val searchUrl =
        remember(searchTerm, searchRegion) {
            "https://m.youtube.com/results"
                .toUri()
                .buildUpon()
                .appendQueryParameter("search_query", searchTerm)
                .appendQueryParameter("hl", "es")
                .appendQueryParameter("gl", searchRegion)
                .build()
                .toString()
        }
    var currentVideo by remember(searchUrl) { mutableStateOf<String?>(null) }

    var canGoBack by remember(searchUrl) { mutableStateOf(false) }
    var error by remember(searchUrl) { mutableStateOf("") }
    val selectedCallback by rememberUpdatedState(onSelect)
    val useVideoChanged by rememberUpdatedState(onUseVideoChanged)
    val backChanged by rememberUpdatedState(onBackChanged)
    val loadingChanged by rememberUpdatedState(onLoadingChanged)
    val browser =
        remember(context, searchUrl) {
            android.webkit.WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.textZoom = 85
                settings.setSupportZoom(true)
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                setInitialScale(85)
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mediaPlaybackRequiresUserGesture = true
                webViewClient =
                    object : android.webkit.WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: android.webkit.WebView,
                            request: android.webkit.WebResourceRequest,
                        ): Boolean {
                            val host = request.url.host.orEmpty().lowercase()
                            return request.url.scheme != "https" ||
                                !(host == "youtube.com" ||
                                    host.endsWith(".youtube.com") ||
                                    host == "youtu.be" ||
                                    host == "consent.google.com")
                        }

                        override fun onPageStarted(
                            view: android.webkit.WebView,
                            url: String?,
                            favicon: android.graphics.Bitmap?,
                        ) {
                            loadingChanged(true)

                            error = ""
                            currentVideo = url?.let(::youtubeVideoId)
                        }

                        override fun doUpdateVisitedHistory(
                            view: android.webkit.WebView,
                            url: String?,
                            isReload: Boolean,
                        ) {
                            canGoBack = view.canGoBack()
                            currentVideo = view.url?.let(::youtubeVideoId)
                        }

                        override fun onPageFinished(view: android.webkit.WebView, url: String?) {
                            loadingChanged(false)
                            canGoBack = view.canGoBack()
                            view.evaluateJavascript(
                                """
                                (function() {
                                    if (document.getElementById('launcher-youtube-style')) return;
                                    var style = document.createElement('style');
                                    style.id = 'launcher-youtube-style';
                                    style.textContent = 'ytm-pivot-bar-renderer,ytm-pivot-bar-item-renderer,.pivot-bar-renderer{display:none!important}ytm-app{padding-bottom:0!important}';
                                    (document.head || document.documentElement).appendChild(style);
                                })();
                                """
                                    .trimIndent(),
                                null,
                            )

                            currentVideo = url?.let(::youtubeVideoId)
                        }

                        override fun onReceivedError(
                            view: android.webkit.WebView,
                            request: android.webkit.WebResourceRequest,
                            failure: android.webkit.WebResourceError,
                        ) {
                            if (request.isForMainFrame) {
                                loadingChanged(false)

                                currentVideo = null
                                error =
                                    "No se pudo cargar YouTube. Cierra esta vista con B y vuelve a abrirla."
                            }
                        }
                    }
                setOnKeyListener { view, code, event ->
                    if (code == android.view.KeyEvent.KEYCODE_BUTTON_A) {
                        view.dispatchKeyEvent(
                            android.view.KeyEvent(
                                event.downTime,
                                event.eventTime,
                                event.action,
                                android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                                event.repeatCount,
                            )
                        )
                        true
                    } else false
                }
                loadUrl(searchUrl)
            }
        }
    DisposableEffect(browser, currentVideo) {
        val video = currentVideo
        useVideoChanged(
            if (video == null) null
            else {
                {
                    browser.evaluateJavascript(
                        "document.querySelectorAll('video').forEach(function(v){v.pause();});",
                        null,
                    )
                    selectedCallback(video)
                }
            }
        )
        onDispose { useVideoChanged(null) }
    }
    DisposableEffect(browser, canGoBack) {
        backChanged(if (canGoBack) ({ browser.goBack() }) else null)
        onDispose { backChanged(null) }
    }
    DisposableEffect(browser) {
        onDispose {
            loadingChanged(false)
            browser.stopLoading()
            browser.loadUrl("about:blank")
            browser.destroy()
        }
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(browser, owner) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) browser.onPause()
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) browser.onResume()
            }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { browser },
            modifier =
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(12.dp),
                    ),
            update = {},
            onRelease = {},
        )
    }
}

// BLOQUE: EXTRACCIÓN: COLORES, CONTORNOS Y CONTROLES
@Composable
private fun artworkPanelColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (colors.surface.luminance() > .5f) colors.surface else colors.background
}

@Composable
private fun artworkTileColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (colors.surface.luminance() > .5f) colors.background else colors.surface
}

@Composable
private fun Modifier.artworkSelectionOutline(
    active: Boolean,
    color: Color,
    radius: Float = 18f,
): Modifier {
    val u = designUnit()
    return launcherFocusBorder(active, color, (radius*u).dp)
}

@Composable
private fun ContentField(
    label: String,
    value: String,
    singleLine: Boolean = true,
    onChange: (String) -> Unit,
) {
    var editing by remember(label) { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val row = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun finish() {
        editing = false
        keyboard?.hide()
    }
    androidx.activity.compose.BackHandler(enabled = editing) { finish() }
    LaunchedEffect(editing) {
        if (editing) { field.requestFocus(); keyboard?.show() }
    }
    if (!editing) {
        Column(Modifier.fillMaxWidth().focusRequester(row).revealOnFocus()
            .launcherClickable { editing = true }.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    OutlinedTextField(
        value,
        onChange,
        label = { Text(label) },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(imeAction = if (singleLine) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { finish() }),
        minLines = if (singleLine) 1 else 4,
        modifier = Modifier.fillMaxWidth().focusRequester(field).revealOnFocus(),

    )
}

@Composable
internal fun SourceImage(
    uri: String,
    modifier: Modifier = Modifier,
    limit: Int = 600,
    scale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val image by
        produceState<ImageBitmap?>(GameContentStore.cachedImage(context, uri, limit), uri, limit) {
            value = GameContentStore.image(context, uri, limit)
        }
    val bitmap = image
    if (bitmap != null) Image(bitmap, null, modifier, contentScale = scale)
    else
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Vista previa", style = MaterialTheme.typography.labelSmall)
        }
}

@Composable
private fun Modifier.contentButtonKeys(onClick: () -> Unit, enabled: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp = launcherActionRadius()): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this.onFocusChanged { focused = it.isFocused }
        .launcherFocusBorder(focused && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused,
            LocalLauncherOutlineColor.current, cornerRadius)
        .controllerKeyInput { event ->
            if (enabled && event.type == KeyEventType.KeyDown && event.key == Key.ButtonA) {
                onClick()
                true
            } else false
        }
}

// BLOQUE: SELECTOR COMPACTO COMPARTIDO POR LAS VENTANAS Y LA BIBLIOTECA.
@Composable
internal fun LauncherChoicePopup(
    labels: List<String>,
    selected: Int,
    anchor: androidx.compose.ui.unit.IntRect,
    tag: String,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val u = designUnit()
    val context = LocalContext.current
    var focused by remember {
        mutableIntStateOf(selected.coerceIn(0, labels.lastIndex.coerceAtLeast(0)))
    }
    val focusers = remember(labels) { List(labels.size) { FocusRequester() } }
    val scroll = rememberScrollState()
    val choose = { index: Int -> LauncherAudio.confirmAction(context) { onSelect(index) } }
    androidx.compose.ui.window.Popup(
        popupPositionProvider =
            remember(anchor, u) {
                object : androidx.compose.ui.window.PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: androidx.compose.ui.unit.IntRect,
                        windowSize: androidx.compose.ui.unit.IntSize,
                        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                        popupContentSize: androidx.compose.ui.unit.IntSize,
                    ): androidx.compose.ui.unit.IntOffset {
                        val margin = (16 * u * context.resources.displayMetrics.density).toInt()
                        return androidx.compose.ui.unit.IntOffset(
                            (anchor.right + margin).coerceIn(
                                margin,
                                (windowSize.width - popupContentSize.width - margin).coerceAtLeast(
                                    margin
                                ),
                            ),
                            anchor.top.coerceIn(
                                margin,
                                (windowSize.height - popupContentSize.height - margin)
                                    .coerceAtLeast(margin),
                            ),
                        )
                    }
                }
            },
        onDismissRequest = onDismiss,
        properties =
            androidx.compose.ui.window.PopupProperties(focusable = true, clippingEnabled = false),
    ) {
        Column(
            Modifier.padding((12 * u).dp)
                .width((410 * u).dp)
                .heightIn(max = (650 * u).dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape((20 * u).dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .verticalScroll(scroll)
                .controllerState(tag, true)
                .controllerKeyInput { event ->
                    if (event.type != KeyEventType.KeyDown) true
                    else
                        when (event.key) {
                            Key.ButtonB,
                            Key.Back,
                            Key.Escape -> {
                                LauncherAudio.play(context, LauncherSound.BACK)
                                onDismiss()
                                true
                            }
                            Key.DirectionUp,
                            Key.DirectionDown -> {
                                val next =
                                    (focused + if (event.key == Key.DirectionUp) -1 else 1)
                                        .coerceIn(0, labels.lastIndex)
                                if (next != focused) {
                                    focused = next
                                    LauncherAudio.play(context, LauncherSound.NAVIGATION)
                                    focusers[next].requestFocus()
                                }
                                true
                            }
                            Key.ButtonA,
                            Key.Enter,
                            Key.DirectionCenter -> {
                                choose(focused)
                                true
                            }
                            else -> true
                        }
                }
                .controllerEntryFocus()
        ) {
            labels.forEachIndexed { index, label ->
                val active = focused == index
                ArtworkSourceMenuItem(label, { choose(index) },
                    modifier = Modifier.focusRequester(focusers[index])
                        .onFocusChanged { if (it.isFocused) focused = index }
                        .revealOnFocus().controllerState("$tag-$index", active),
                    marked = selected == index)

            }
        }
        LaunchedEffect(Unit) {
            withFrameNanos {}
            focusers.getOrNull(focused)?.requestFocus()
        }
    }
}

@Composable
private fun ArtworkSourceMenuItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    marked: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalLauncherOutlineColor.current
    val u = designUnit()
    val shape = RoundedCornerShape((8*u).dp)
    Box(modifier.fillMaxWidth().padding(horizontal = LauncherFocusGap + LauncherFocusStroke, vertical = LauncherFocusGap + LauncherFocusStroke + 1.dp).heightIn(min = (74*u).dp)
        .onFocusChanged { focused = it.isFocused }
        .then(if (marked) Modifier.background(Brush.horizontalGradient(launcherAccentColors(accent)), shape) else Modifier)
        .launcherFocusBorder(marked || focused, accent, (8*u).dp)
        .controllerKeyInput { event ->
            if (enabled && event.type == KeyEventType.KeyDown && event.key == Key.ButtonA) {
                onClick()
                true
            } else false
        }
        .launcherClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onClick)
        .padding(horizontal = (22*u).dp, vertical = (7*u).dp),
        contentAlignment = Alignment.CenterStart) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width((18*u).dp), contentAlignment = Alignment.CenterStart) {
                if (marked) Box(Modifier.size((8*u).dp, (32*u).dp)
                    .background(Color.White, RoundedCornerShape(50)))
            }
            Text(label, fontSize = (29*u).designSp(), lineHeight = (36*u).designSp(),
                fontWeight = if (marked) FontWeight.Medium else FontWeight.Normal,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
                    marked -> selectedAccentInk(accent)
                    else -> MaterialTheme.colorScheme.onSurface
                })
        }
    }
}

@Composable
private fun ContentButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = LocalLauncherOutlineColor.current.copy(alpha = .09f),
    content: @Composable RowScope.() -> Unit,
) {
    val context = LocalContext.current
    val activate = { LauncherAudio.confirmAction(context, onClick) }
    Button(
        activate,
        modifier
            .accountNavigationControl(enabled, onActivate = activate)
            .contentButtonKeys(activate, enabled),
        enabled = enabled,
        shape = launcherActionShape(),
        colors = launcherActionColors(containerColor),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        content = content,
    )
}

@Composable
private fun ContentOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val context = LocalContext.current
    val activate = { LauncherAudio.confirmAction(context, onClick) }
    TextButton(
        activate,
        modifier
            .accountNavigationControl(enabled, onActivate = activate)
            .contentButtonKeys(activate, enabled),
        enabled = enabled,
        shape = launcherActionShape(),
        colors = launcherActionColors(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        content = content,
    )
}

@Composable
private fun ContentTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val context = LocalContext.current
    val activate = { LauncherAudio.confirmAction(context, onClick) }
    TextButton(
        activate,
        modifier
            .accountNavigationControl(enabled, onActivate = activate)
            .contentButtonKeys(activate, enabled),
        enabled = enabled,
        shape = launcherActionShape(),
        colors = launcherActionColors(),
        content = content,
    )
}

internal fun GameSavedContent.hasGameInformation() =
    listOf(description, developer, publisher, release, genre, languages, ageRating).any {
        it.isNotBlank()
    }

internal fun artworkImageSpan(image: GameSourceImage, kind: GameMediaKind): Int =
    if (
        kind in listOf(GameMediaKind.HERO, GameMediaKind.LOGO, GameMediaKind.SCREENSHOTS) &&
            (image.width <= 0 || image.height <= 0 || image.width.toFloat() / image.height > 1.2f)
    )
        2
    else 1

@Composable
private fun Modifier.artworkCardShadow(
    radius: Float,
    verticalSeparation: Boolean = false,
): Modifier {
    val scale = designUnit() * LocalDensity.current.density
    val surface = MaterialTheme.colorScheme.surface.toArgb()
    return drawBehind {
        drawLauncherCardShadow(
            drawContext.canvas.nativeCanvas,
            android.graphics.RectF(0f, 0f, size.width, size.height),
            radius * scale,
            scale,
            surface,
            verticalSeparation,
        )
    }
}

private fun artworkGridRail(
    state: LazyGridState,
    images: List<GameSourceImage>,
    kind: GameMediaKind,
): ScrollRailMetrics {
    val lines = IntArray(images.size)
    var row = 0
    var used = 0
    images.forEachIndexed { index, image ->
        val span = artworkImageSpan(image, kind)
        if (used + span > 4) {
            row++
            used = 0
        }
        lines[index] = row
        used += span
        if (used == 4 && index < images.lastIndex) {
            row++
            used = 0
        }
    }
    val layout = state.layoutInfo
    val first = layout.visibleItemsInfo.firstOrNull()
    return gridScrollRailMetrics(
        if (images.isEmpty()) 0 else row + 1,
        1,
        first?.size?.height ?: 0,
        layout.mainAxisItemSpacing,
        layout.viewportSize.height,
        layout.beforeContentPadding,
        layout.afterContentPadding,
        first?.index?.let { lines.getOrElse(it) { 0 } } ?: 0,
        state.firstVisibleItemScrollOffset,
        state.canScrollBackward,
        state.canScrollForward,
    )
}

@Composable
internal fun ArtworkResultsGrid(
    results: List<GameSourceImage>,
    kind: GameMediaKind,
    targetKind: GameMediaKind,
    screenshots: List<String>,
    currentUri: String,
    imageGrid: LazyGridState,
    imageFocus: FocusRequester,
    modifier: Modifier = Modifier,
    showFocus: Boolean = true,
    onSelect: (String) -> Unit,
) {
    val u = designUnit()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = (32 * u).dp
        val resultsKind = remember(results) { kind }
        val railWidth = (16 * u).dp
        val cellHeight = (maxWidth - railWidth - (60 * u).dp - gap * 3) / 4
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy((20 * u).dp)) {
            LazyVerticalGrid(
                GridCells.Fixed(4),
                state = imageGrid,
                modifier =
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .controllerState("artwork-results-grid", false),
                contentPadding = PaddingValues((20 * u).dp),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                itemsIndexed(
                    results,
                    span = { _, image -> GridItemSpan(artworkImageSpan(image, resultsKind)) },
                ) { index, image ->
                    val chosen =
                        if (targetKind == GameMediaKind.SCREENSHOTS) image.url in screenshots
                        else currentUri == image.url
                    var focused by remember { mutableStateOf(false) }
                    Box(
                        Modifier.fillMaxWidth()
                            .height(cellHeight)
                            .artworkSelectionOutline(
                                chosen || (focused && showFocus),
                                if (chosen) Color(0xFF2DA45B)
                                else LocalLauncherOutlineColor.current,
                            )
                            .clip(RoundedCornerShape((18 * u).dp))
                            .background(artworkTileColor())
                            .then(if (index == 0) Modifier.focusRequester(imageFocus) else Modifier)
                            .onFocusChanged { focused = it.isFocused }
                            .revealOnFocus()
                            .controllerState("artwork-result-" + index, chosen)
                            .controllerKeyInput { event ->
                                if (
                                    event.type == KeyEventType.KeyDown && event.key == Key.ButtonA
                                ) {
                                    onSelect(image.url)
                                    true
                                } else false
                            }
                            .launcherClickable(
                                interactionSource =
                                    remember {
                                        androidx.compose.foundation.interaction
                                            .MutableInteractionSource()
                                    },
                                indication = null,
                            ) {
                                onSelect(image.url)
                            }
                    ) {
                        SourceImage(image.preview, Modifier.fillMaxSize(), scale = ContentScale.Fit)
                        if (chosen)
                            MediaActionBadge(
                                "A",
                                "✓",
                                Color(0xFF2DA45B),
                                Modifier.align(Alignment.TopEnd).padding((8 * u).dp),
                            )
                    }
                }
            }
            val metrics by
                remember(imageGrid, results, resultsKind) {
                    derivedStateOf { artworkGridRail(imageGrid, results, resultsKind) }
                }
            Box(Modifier.width(railWidth).fillMaxHeight().padding(vertical = (12 * u).dp)) {
                DesignScrollRail(metrics.position, metrics.visibleFraction, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun ArtworkSourceGlyph() {
    val u = designUnit()
    androidx.compose.foundation.Canvas(Modifier.size((90 * u).dp, (60 * u).dp)) {
        val unit = size.width / 90f
        for (index in 0..2) {
            val origin =
                androidx.compose.ui.geometry.Offset((3 + index * 12) * unit, (3 + index * 9) * unit)
            val dimensions = androidx.compose.ui.geometry.Size(62 * unit, 36 * unit)
            drawRoundRect(
                Color(0xFF0788CD),
                origin,
                dimensions,
                androidx.compose.ui.geometry.CornerRadius(3 * unit),
            )
            drawRoundRect(
                Color.White,
                origin,
                dimensions,
                androidx.compose.ui.geometry.CornerRadius(3 * unit),
                style = androidx.compose.ui.graphics.drawscope.Stroke(3 * unit),
            )
        }
    }
}

// endregion

// region VENTANA DE EDICIÓN DE CONSOLA
@Composable
internal fun ConsoleSetupWindow(
    console: String?,
    consoles: List<String>,
    formats: String,
    emulators: List<Pair<String, String>>,
    emulator: String,
    directories: List<String>,
    editing: Boolean,
    onConsole: (String) -> Unit,
    onEmulator: (String) -> Unit,
    onAddDirectory: () -> Unit,
    onRemoveDirectory: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onScrape: (String) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val u = designUnit()
    val accent = LocalLauncherOutlineColor.current
    val sections =
        listOf("Consolas", "Emulador", "Directorios ROM") +
            if (editing) listOf("Scrapeo automático") else emptyList()
    var section by remember { mutableIntStateOf(0) }
    var contentFocused by remember { mutableStateOf(false) }
    var choice by remember { mutableIntStateOf(consoles.indexOf(console).coerceAtLeast(0)) }
    val listState = rememberLazyListState()
    val rows =
        when (section) {
            0 -> consoles
            1 -> emulators.map { it.second }
            3 -> listOf("Scrapear esta consola")
            else ->
                directories.map { Uri.decode(it.substringAfterLast('/')) } +
                    listOf("Añadir directorio")
        }
    fun chooseSection(index: Int) {
        section = index
        choice =
            when (index) {
                0 -> consoles.indexOf(console).coerceAtLeast(0)
                1 -> emulators.indexOfFirst { it.first == emulator }.coerceAtLeast(0)
                else -> 0
            }
    }
    fun activate() {
        if (!contentFocused) {
            contentFocused = true
            return
        }
        when (section) {
            0 -> consoles.getOrNull(choice)?.let(onConsole)
            1 -> emulators.getOrNull(choice)?.let { onEmulator(it.first) }
            3 -> console?.let(onScrape)
            else -> if (choice == directories.size && console != null) onAddDirectory()
        }
    }
    fun back() {
        if (contentFocused) contentFocused = false else onDismiss()
    }
    fun remove() {
        if (section == 2 && contentFocused && choice in directories.indices) {
            onRemoveDirectory(directories[choice])
            choice = (choice - 1).coerceAtLeast(0)
        } else if (editing) onDelete()
    }
    LaunchedEffect(section, choice, contentFocused, rows.size) {
        if (rows.isEmpty()) return@LaunchedEffect
        val index = choice.coerceIn(0, rows.lastIndex)
        withFrameNanos {}
        listState.revealListItem(index)
    }
    Dialog(
        onDismissRequest = {
            LauncherAudio.play(context, LauncherSound.BACK)
            onDismiss()
        },
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ImmersiveDialogChrome(playWindowSound = false)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                Modifier.width((1820 * u).dp)
                    .requiredHeight((920 * u).dp)
                    .controllerState("console-dialog", true)
                    .controllerKeyInput { event ->
                        if (event.type != KeyEventType.KeyDown) false
                        else
                            when (event.key) {
                                Key.ButtonB,
                                Key.Back,
                                Key.Escape -> {
                                    back()
                                    true
                                }
                                Key.DirectionLeft -> {
                                    contentFocused = false
                                    true
                                }
                                Key.DirectionRight -> {
                                    contentFocused = true
                                    true
                                }
                                Key.DirectionUp,
                                Key.DirectionDown -> {
                                    val delta = if (event.key == Key.DirectionUp) -1 else 1
                                    if (contentFocused)
                                        choice =
                                            (choice + delta).coerceIn(
                                                0,
                                                (rows.size - 1).coerceAtLeast(0),
                                            )
                                    else
                                        chooseSection(
                                            (section + delta).coerceIn(0, sections.lastIndex)
                                        )
                                    true
                                }
                                Key.ButtonA,
                                Key.Enter,
                                Key.DirectionCenter -> {
                                    LauncherAudio.confirmAction(context, ::activate)
                                    true
                                }
                                Key.ButtonY -> {
                                    onSave()
                                    true
                                }
                                Key.ButtonX -> {
                                    remove()
                                    true
                                }
                                else -> false
                            }
                    }
                    .controllerEntryFocus(),
                shape = RoundedCornerShape((24 * u).dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.width((512 * u).dp)
                            .fillMaxHeight()
                            .zIndex(2f)
                            .launcherPanelShadow()
                            .padding((32 * u).dp)
                    ) {
                        Text(
                            if (editing) "Configurar consola" else "Agregar consola",
                            fontSize = (40 * u).designSp(),
                            lineHeight = (52 * u).designSp(),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height((18 * u).dp))
                        Box(
                            Modifier.fillMaxWidth()
                                .height((2 * u).dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .35f))
                        )
                        Spacer(Modifier.height((18 * u).dp))
                        sections.forEachIndexed { index, label ->
                            val marked = section == index
                            val selected = marked && !contentFocused
                            Text(
                                label,
                                fontSize = (32 * u).designSp(),
                                lineHeight = (42 * u).designSp(),
                                fontWeight = if (marked) FontWeight.Medium else FontWeight.Normal,
                                color =
                                    if (marked) selectedAccentInk(accent)
                                    else MaterialTheme.colorScheme.onSurface,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .controllerState("console-section-$index", selected)
                                        .designCategorySelection(marked, accent, focused = selected)
                                        .focusProperties { canFocus = false }
                                        .launcherClickable(
                                            interactionSource =
                                                remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            LauncherAudio.play(context, LauncherSound.NAVIGATION)
                                            contentFocused = false
                                            chooseSection(index)
                                        }
                                        .padding(horizontal = (42 * u).dp, vertical = (24 * u).dp),
                            )
                            Spacer(Modifier.height((30 * u).dp))
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Column(
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .height((128 * u).dp)
                                .zIndex(1f)
                                .artworkCardShadow(0f)
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(horizontal = (56 * u).dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy((24 * u).dp),
                        ) {
                            Text(
                                console ?: "Selecciona una consola",
                                fontSize = (38 * u).designSp(),
                                lineHeight = (46 * u).designSp(),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            ControllerHints(
                                listOf("Y" to "Guardar"),
                                containerColor = MaterialTheme.colorScheme.background,
                            ) { onSave() }
                        }
                        Column(
                            Modifier.fillMaxWidth()
                                .weight(1f)
                                .padding(
                                    start = (48 * u).dp,
                                    end = (40 * u).dp,
                                    top = (32 * u).dp,
                                    bottom = (32 * u).dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy((20 * u).dp),
                        ) {
                            if (section != 0)
                                Text(
                                    sections[section],
                                    fontSize = (34 * u).designSp(),
                                    lineHeight = (44 * u).designSp(),
                                    fontWeight = FontWeight.Bold,
                                )
                            if (section == 0 && console != null)
                                Text(
                                    "Formatos ROM: $formats",
                                    fontSize = (25 * u).designSp(),
                                    lineHeight = (32 * u).designSp(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            if (section == 1 && emulators.isEmpty())
                                Text(
                                    if (console == null) "Primero selecciona una consola."
                                    else
                                        "No se encontraron emuladores instalados compatibles con esta consola."
                                )
                            if (section == 2)
                                Text(
                                    "Carpetas del dispositivo o de la tarjeta SD.",
                                    fontSize = (28 * u).designSp(),
                                    lineHeight = (36 * u).designSp(),
                                )
                            if (section == 3)
                                Text(
                                    "Busca y completa los elementos que faltan en las ROMs de esta consola. Se conservan los elementos que ya elegiste.",
                                    fontSize = (28 * u).designSp(),
                                    lineHeight = (36 * u).designSp(),
                                )
                            Row(
                                Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy((24 * u).dp),
                            ) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy((12 * u).dp),
                                    contentPadding = PaddingValues((4 * u).dp),
                                ) {
                                    itemsIndexed(rows) { index, label ->
                                        val selected = contentFocused && choice == index
                                        val configured =
                                            when (section) {
                                                0 -> consoles[index] == console
                                                1 -> emulators.getOrNull(index)?.first == emulator
                                                else -> false
                                            }
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .controllerState("console-choice-$index", selected)
                                                .designCategorySelection(
                                                    false,
                                                    accent,
                                                    focused = selected && section != 1,
                                                    fitRowWidth = true,
                                                )
                                                .focusProperties { canFocus = false }
                                                .launcherClickable(
                                                    interactionSource =
                                                        remember { MutableInteractionSource() },
                                                    indication = null,
                                                ) {
                                                    contentFocused = true
                                                    choice = index
                                                    LauncherAudio.confirmAction(context, ::activate)
                                                }
                                                .padding(
                                                    horizontal = (32 * u).dp,
                                                    vertical = (22 * u).dp,
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                label,
                                                fontSize = (30 * u).designSp(),
                                                lineHeight = (40 * u).designSp(),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (section == 0 || section == 1 && index in emulators.indices) {
                                                LauncherRadioMark(configured, selected && section == 1)
                                            }
                                            if (section == 2 && index < directories.size)
                                                Text(
                                                    "Quitar",
                                                    fontSize = (25 * u).designSp(),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier =
                                                        Modifier.focusProperties {
                                                                canFocus = false
                                                            }
                                                            .launcherClickable(
                                                                interactionSource =
                                                                    remember {
                                                                        MutableInteractionSource()
                                                                    },
                                                                indication = null,
                                                            ) {
                                                                onRemoveDirectory(
                                                                    directories[index]
                                                                )
                                                                choice =
                                                                    choice.coerceAtMost(
                                                                        (directories.size - 1)
                                                                            .coerceAtLeast(0)
                                                                    )
                                                            }
                                                            .padding((10 * u).dp),
                                                )
                                        }
                                    }
                                }
                                val rail by
                                    remember(listState, rows.size) {
                                        derivedStateOf {
                                            val layout = listState.layoutInfo
                                            gridScrollRailMetrics(
                                                rows.size,
                                                1,
                                                layout.visibleItemsInfo.firstOrNull()?.size ?: 0,
                                                layout.mainAxisItemSpacing,
                                                layout.viewportSize.height,
                                                layout.beforeContentPadding,
                                                layout.afterContentPadding,
                                                listState.firstVisibleItemIndex,
                                                listState.firstVisibleItemScrollOffset,
                                                listState.canScrollBackward,
                                                listState.canScrollForward,
                                            )
                                        }
                                    }
                                DesignScrollRail(
                                    rail.position,
                                    rail.visibleFraction,
                                    Modifier.width((16 * u).dp).fillMaxHeight(),
                                )
                            }
                            val removingDirectory =
                                section == 2 && contentFocused && choice in directories.indices
                            val footerHints = buildList {
                                if (removingDirectory || editing)
                                    add(
                                        "X" to
                                            if (removingDirectory) "Quitar directorio"
                                            else "Eliminar consola"
                                    )
                                add("B" to "Cerrar")
                                add("A" to "Confirmar")
                            }
                            ControllerHints(footerHints, Modifier.align(Alignment.End)) {
                                when (it) {
                                    "X" -> remove()
                                    "B" -> back()
                                    "A" -> activate()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// endregion

// region SELECCIÓN DEL EMULADOR PARA UNA ROM
internal fun Context.startRomChooser(target: Intent, onTargetChosen: ((String) -> Unit)?) {
    if (onTargetChosen == null || Build.VERSION.SDK_INT < 34) {
        startActivity(
            Intent.createChooser(target, "Abrir ROM con").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return
    }

    val appContext = applicationContext
    val handler = Handler(Looper.getMainLooper())
    val action = "$packageName.ROM_TARGET.${UUID.randomUUID()}"
    val pending =
        PendingIntent.getBroadcast(
            appContext,
            0,
            Intent(action).setPackage(packageName),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_ONE_SHOT,
        )
    val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                handler.removeCallbacksAndMessages(null)
                appContext.unregisterReceiver(this)
                val component =
                    if (Build.VERSION.SDK_INT >= 35) {
                        intent
                            .getParcelableExtra(
                                Intent.EXTRA_CHOOSER_RESULT,
                                ChooserResult::class.java,
                            )
                            ?.selectedComponent
                    } else null
                @Suppress("DEPRECATION")
                val chosen =
                    component
                        ?: intent.getParcelableExtra(
                            Intent.EXTRA_CHOSEN_COMPONENT,
                            ComponentName::class.java,
                        )
                if (
                    chosen != null &&
                        chosen.packageName != "android" &&
                        chosen.packageName != packageName
                ) {
                    onTargetChosen(chosen.packageName)
                }
            }
        }
    ContextCompat.registerReceiver(
        appContext,
        receiver,
        IntentFilter(action),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    val expire = Runnable {
        pending.cancel()
        appContext.unregisterReceiver(receiver)
    }
    handler.postDelayed(expire, 90_000)
    val chooser =
        Intent.createChooser(target, "Abrir ROM con", pending.intentSender)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(chooser)
    } catch (error: RuntimeException) {
        handler.removeCallbacks(expire)
        expire.run()
        throw error
    }
}
// endregion
