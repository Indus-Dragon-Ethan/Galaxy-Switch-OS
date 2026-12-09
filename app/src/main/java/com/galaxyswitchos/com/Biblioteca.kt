package com.galaxyswitchos.com

import androidx.compose.foundation.layout.offset
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Canvas as NativeCanvas
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// BLOQUE: DATOS Y CACHÉ DE LA BIBLIOTECA
private data class LibraryEntry(
    val id: String,
    val title: String,
    val icon: ImageBitmap?,
    val packageName: String? = null,
    val romUri: Uri? = null,
    val emulatorPackage: String? = null,
    val vitaTitleId: String? = null,
    val artworkUri: Uri? = null,
    val console: String? = null,
    val shortcutId: String? = null,
)

internal suspend fun discoverConfiguredRomRecentTiles(context: Context): List<HomeRecentTile> =
    LibraryEntriesRepository.load(context)
        .filter { it.romUri != null }
        .map { entry ->
            HomeRecentTile(
                item =
                    RecentLibraryItem(
                        id = entry.id,
                        title = LauncherItemMetadata.title(context, entry.id, entry.title),
                        romUri = entry.romUri,
                        emulatorPackage = entry.emulatorPackage,
                        vitaTitleId = entry.vitaTitleId,
                    ),
                icon = entry.icon,
                artworkUri = entry.artworkUri,
            )
        }

private object LibraryEntriesRepository {
    @Volatile
    var cachedEntries: List<LibraryEntry>? = null
        private set

    private val mutex = Mutex()
    @Volatile private var generation = 0

    suspend fun load(context: Context): List<LibraryEntry> = mutex.withLock {
        cachedEntries?.let {
            return@withLock it
        }
        while (true) {
            val loadGeneration = generation
            val entries =
                withContext(Dispatchers.IO) {
                    loadAndroidGames(context) + loadRomEntries(context)
                }
            if (publish(entries, loadGeneration)) {
                return@withLock entries
            }
        }
        @Suppress("UNREACHABLE_CODE") emptyList()
    }

    @Synchronized
    private fun publish(entries: List<LibraryEntry>, expectedGeneration: Int): Boolean {
        if (generation != expectedGeneration) return false
        cachedEntries = entries
        return true
    }

    @Synchronized
    fun updateArtwork(id: String, uri: Uri, bitmap: ImageBitmap) {
        generation++
        cachedEntries = cachedEntries?.map {
            if (it.id == id) it.copy(icon = bitmap, artworkUri = uri) else it
        }
    }

    @Synchronized
    fun invalidate() {
        generation++
        cachedEntries = null
    }
}

internal fun currentRomEmulator(item: RecentLibraryItem): RecentLibraryItem {
    if (item.romUri == null) return item
    val entry = LibraryEntriesRepository.cachedEntries?.firstOrNull { it.id == item.id } ?: return item
    return item.copy(emulatorPackage = entry.emulatorPackage)
}

internal suspend fun configuredScrapeTargets(context: Context): List<AutomaticScrapeTarget> =
    LibraryEntriesRepository.load(context)
        .filter { it.romUri != null }
        .map {
            AutomaticScrapeTarget(
                it.id,
                LauncherItemMetadata.title(context, it.id, it.title),
                it.console.orEmpty(),
            )
        }

internal suspend fun preloadLibraryEntries(context: Context) {
    LibraryEntriesRepository.load(context)
}

internal fun invalidateLibraryEntries() {
    LibraryEntriesRepository.invalidate()
}

internal fun updateLibraryArtwork(id: String, uri: Uri, bitmap: ImageBitmap) {
    LibraryEntriesRepository.updateArtwork(id, uri, bitmap)
}

internal fun cachedLibraryArtwork(id: String, uri: Uri?): ImageBitmap? =
    if (uri == null) null
    else
        LibraryEntriesRepository.cachedEntries
            ?.firstOrNull { it.id == id && it.artworkUri == uri }
            ?.icon

// BLOQUE: PANTALLA DE BIBLIOTECA Y NAVEGACIÓN
@Composable
fun Biblioteca(
    profileImage: ImageBitmap? = null,
    onGamePageChanged: (Boolean) -> Unit = {},
    active: Boolean = true,
) {
    val u = designUnit()
    var filter by remember { mutableStateOf<String?>(null) }
    var sortOrder by remember { mutableIntStateOf(0) }
    val columns = 6
    var selectedTool by remember { mutableStateOf<Int?>(null) }
    val toolFocusers = remember { List(2) { FocusRequester() } }
    var toolBounds by remember { mutableStateOf(List(2) { IntRect.Zero }) }
    var toolDialog by remember { mutableIntStateOf(-1) }
    val context = LocalContext.current
    val outlineColor = LocalLauncherOutlineColor.current
    val referenceScale = u * LocalDensity.current.density
    val cardSurface = MaterialTheme.colorScheme.surface.toArgb()
    val windowHeightDp =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp().value }
    var selectedTileTop by remember { mutableFloatStateOf(0f) }
    var bubbleTailCenterPx by remember { mutableStateOf<Float?>(null) }
    var catalogRefresh by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val launcherService = context.getSystemService(LauncherApps::class.java)
        val callback = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: android.os.UserHandle) = Unit
            override fun onPackageAdded(packageName: String, user: android.os.UserHandle) = Unit
            override fun onPackageChanged(packageName: String, user: android.os.UserHandle) = Unit
            override fun onPackagesAvailable(packageNames: Array<out String>, user: android.os.UserHandle, replacing: Boolean) = Unit
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: android.os.UserHandle, replacing: Boolean) = Unit
            override fun onPackagesSuspended(packageNames: Array<out String>, user: android.os.UserHandle) = Unit
            override fun onPackagesUnsuspended(packageNames: Array<out String>, user: android.os.UserHandle) = Unit
            override fun onShortcutsChanged(
                packageName: String,
                shortcuts: MutableList<ShortcutInfo>,
                user: android.os.UserHandle,
            ) {
                invalidateLauncherCatalogCaches()
                catalogRefresh++
            }
        }
        launcherService.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose { launcherService.unregisterCallback(callback) }
    }
    val loadedEntries by
        produceState(
            initialValue = LibraryEntriesRepository.cachedEntries,
            key1 = context,
            key2 = catalogRefresh,
            key3 = LauncherCatalogRevision.value,
        ) {
            value = LibraryEntriesRepository.load(context)
        }
    LaunchedEffect(active) {
        if (active) {
            invalidateLibraryEntries()
            catalogRefresh++
        }
    }
    val importRevision = RomImportPresentation.revision
    val importingId = RomImportPresentation.activeId
    val pendingIds = remember(importRevision) { RecentLibraryItems.pendingRomIds(context) }
    val hasLibraryEntries = loadedEntries.orEmpty().any { it.id !in pendingIds || it.id == importingId }
    fun openLibraryTool(index: Int) {
        if (!hasLibraryEntries) return
        selectedTool = index
        LauncherAudio.play(context, LauncherSound.WINDOW, fallback = LauncherSound.CONFIRM)
        toolDialog = index
    }
    val favoritesPreferences = remember(context) { context.getSharedPreferences("game_page_favorites", Context.MODE_PRIVATE) }
    var favoriteIds by remember { mutableStateOf(favoritesPreferences.getStringSet("items", emptySet()).orEmpty()) }
    DisposableEffect(favoritesPreferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "items" || key == null) favoriteIds = prefs.getStringSet("items", emptySet()).orEmpty()
        }
        favoritesPreferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { favoritesPreferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val entries =
        remember(favoriteIds, loadedEntries, pendingIds, importingId, filter, sortOrder, catalogRefresh) {
            loadedEntries
                .orEmpty()
                .filter {
                    (it.id !in pendingIds || it.id == importingId) &&
                        (filter == null || (filter == "Favoritos" && it.id in favoriteIds) ||
                            (filter == "Android" && it.romUri == null) ||
                            (it.romUri != null && it.console == filter))
                }
                .sortedBy {
                    LauncherItemMetadata.title(context, it.id, it.title)
                        .lowercase(java.util.Locale.ROOT)
                }
                .let { sorted ->
                    when (sortOrder) {
                        1 -> sorted.reversed()
                        2 -> {
                            val recent =
                                RecentLibraryItems.read(context)
                                    .mapIndexed { index, item -> item.id to index }
                                    .toMap()
                            sorted.sortedBy { recent[it.id] ?: Int.MAX_VALUE }
                        }
                        else -> sorted
                    }
                }
        }
    var selectedIndex by remember(entries) { mutableIntStateOf(0) }
    var gamePage by remember { mutableStateOf<LibraryEntry?>(null) }
    var preparedPage by remember { mutableStateOf<PreparedGamePage?>(null) }
    var openingJob by remember { mutableStateOf<Job?>(null) }
    var selectedDetails by remember { mutableStateOf<LauncherItemDetails?>(null) }
    var openingPage by remember { mutableStateOf(false) }
    GameFocusSound(
        entries.getOrNull(selectedIndex)?.id?.takeIf {
            active &&
                gamePage == null && !openingPage &&
                toolDialog < 0 &&
                selectedDetails == null &&
                selectedTool == null
        }
    )
    var artworkReload by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val libraryBounce = rememberTileBounce<String>(active && gamePage == null)
    fun openGame(entry: LibraryEntry) {
        if (!active) return
        libraryBounce.confirm(
            entry.id,
            onStart = {
                openingJob?.cancel()
                openingPage = true
                LauncherAudio.silencePosterEntry()
            },
        ) {
            openingJob = scope.launch {
                val model =
                    GameDetailsContent(
                        entry.id,
                        LauncherItemMetadata.title(context, entry.id, entry.title),
                        entry.icon,
                        entry.artworkUri,
                        if (entry.romUri == null) "Android" else entry.console ?: "ROM",
                        fileUri = entry.romUri,
                        packageName = entry.packageName,
                    )
                preparedPage = prepareGamePage(context, model)
                LauncherAudio.play(context, LauncherSound.GAME_DETAILS)
                gamePage = entry
                openingPage = false
                onGamePageChanged(true)
            }
        }
    }
    LaunchedEffect(active) { if (!active) { openingJob?.cancel(); openingPage = false } }
    var navigationJob by remember { mutableStateOf<Job?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { navigationJob?.cancel() }
    }
    val focusRequesters =
        remember(entries) {
            entries.associate { it.id to FocusRequester() }
        }

    LaunchedEffect(hasLibraryEntries) {
        if (!hasLibraryEntries) {
            selectedTool = null
            toolDialog = -1
        }
    }
    LaunchedEffect(entries, columns) {
        if (entries.isNotEmpty()) {
            selectedIndex = 0
            gridState.scrollToItem(0)
            withFrameNanos {}
            if (selectedTool == null) focusRequesters[entries.first().id]?.requestFocus()
        }
    }

    fun focusLibraryTool(index: Int) {
        if (!hasLibraryEntries) return
        selectedTool = index
        toolFocusers[index].requestFocus()
    }
    fun leaveLibraryTools() {
        selectedTool = null
        entries.getOrNull(selectedIndex)?.let { focusRequesters[it.id]?.requestFocus() }
    }
    val controllerKeys = Modifier.controllerKeyInput { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else if (selectedTool != null) {
            when (event.key) {
                Key.DirectionUp -> focusLibraryTool(0)
                Key.DirectionDown -> focusLibraryTool(1)
                Key.DirectionRight,
                Key.ButtonB -> if (entries.isNotEmpty()) leaveLibraryTools()
                Key.ButtonA,
                Key.Enter,
                Key.DirectionCenter,
                Key.ButtonSelect -> openLibraryTool(selectedTool!!)
                else -> Unit
            }
            true
        } else if (entries.isEmpty()) {
            if (hasLibraryEntries) focusLibraryTool(0)
            true
        } else {
            val current = selectedIndex.coerceIn(0, entries.lastIndex)
            val column = current % columns
            val target =
                when (event.key) {
                    Key.ButtonSelect -> {
                        return@controllerKeyInput true
                    }
                    Key.DirectionLeft -> {
                        if (column > 0) current - 1
                        else {
                            focusLibraryTool(0)
                            current
                        }
                    }
                    Key.DirectionRight ->
                        if (column < columns - 1 && current < entries.lastIndex) {
                            current + 1
                        } else current
                    Key.DirectionUp -> if (current >= columns) current - columns else current
                    Key.DirectionDown ->
                        if (current / columns < entries.lastIndex / columns)
                            (current + columns).coerceAtMost(entries.lastIndex)
                        else current
                    Key.ButtonX -> {
                        val entry = entries[current]
                        LauncherAudio.play(
                            context,
                            LauncherSound.WINDOW,
                            fallback = LauncherSound.CONFIRM,
                        )
                        selectedDetails =
                            LauncherItemDetails(
                                id = entry.id,
                                title = LauncherItemMetadata.title(context, entry.id, entry.title),
                                packageName = entry.packageName,
                                uri = entry.romUri,
                                emulatorPackage = entry.emulatorPackage,
                                vitaTitleId = entry.vitaTitleId,
                                console = entry.console,
                                icon = entry.icon,
                            )
                        return@controllerKeyInput true
                    }
                    Key.Enter,
                    Key.DirectionCenter,
                    Key.ButtonA -> {
                        openGame(entries[current])
                        return@controllerKeyInput true
                    }
                    else -> return@controllerKeyInput false
                }

            if (target != current) {
                selectedIndex = target
                navigationJob?.cancel()
                navigationJob = scope.launch {
                    gridState.revealGridItem(target, columns, 0f, uniformMotion = true)
                    withFrameNanos {}
                    focusRequesters[entries[target].id]?.requestFocus()
                }
            }
            true
        }
    }
    LaunchedEffect(gamePage) {
        if (gamePage == null) {
            withFrameNanos {}
            entries.getOrNull(selectedIndex)?.let { focusRequesters[it.id]?.requestFocus() }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (gamePage == null) controllerKeys.controllerEntryFocus()
                        else
                            Modifier.alpha(0f)
                                .focusProperties { canFocus = false }
                                .clearAndSetSemantics {}
                    )
        ) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .padding(
                            start = (225 * u).dp,
                            end = (225 * u).dp,
                            top = (236 * u).dp,
                            bottom = (140 * u).dp,
                        )
                        .drawWithContent {
                            // Shadows are drawn outside the scrolling clip, like the outer focus
                            // ring.
                            val shadowLayout = gridState.layoutInfo
                            shadowLayout.visibleItemsInfo.forEach { tile ->
                                if (
                                    tile.offset.y >= shadowLayout.viewportStartOffset &&
                                        tile.offset.y + tile.size.height <=
                                            shadowLayout.viewportEndOffset
                                ) {
                                    drawLauncherCardShadow(
                                        drawContext.canvas.nativeCanvas,
                                        RectF(
                                            tile.offset.x.toFloat(),
                                            tile.offset.y.toFloat(),
                                            (tile.offset.x + tile.size.width).toFloat(),
                                            (tile.offset.y + tile.size.height).toFloat(),
                                        ),
                                        20f * referenceScale,
                                        referenceScale,
                                        cardSurface,
                                        outsideOnly = true,
                                    )
                                }
                            }
                            drawContent()
                            // Draw outside the scrolling layer so its clip cannot cut the focus
                            // ring.
                            val layout = gridState.layoutInfo
                            val tile =
                                layout.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
                            if (
                                selectedTool == null &&
                                    tile != null &&
                                    tile.offset.y >= layout.viewportStartOffset &&
                                    tile.offset.y + tile.size.height <= layout.viewportEndOffset
                            ) {
                                drawNavigationRing(outlineColor, 20f * referenceScale,
                                    Offset(tile.offset.x.toFloat(), tile.offset.y.toFloat()),
                                    Size(tile.size.width.toFloat(), tile.size.height.toFloat()))
                            }
                        },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (loadedEntries == null) {
                    Spacer(Modifier.fillMaxWidth().weight(1f))
                } else if (entries.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f).controllerState("library-empty-content", true),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text =
                                if (filter == null) "No hay juegos ni ROMs agregados"
                                else "No hay juegos en este filtro",
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    // Medidas y forma de las tarjetas de esta cuadrícula.
                    val tileShape = RoundedCornerShape((20f * u).dp)
                    val cellGap = (28f * u).dp
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = gridState,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(0.dp),
                        horizontalArrangement = Arrangement.spacedBy(cellGap),
                        verticalArrangement = Arrangement.spacedBy(cellGap),
                    ) {
                        itemsIndexed(entries, key = { _, entry -> entry.id }) { index, game ->
                            val selected = selectedIndex == index
                            Column(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .controllerState("library-entry-$index", selected)
                                        .onGloballyPositioned {
                                            if (selected) selectedTileTop = it.boundsInRoot().top
                                        }
                                        .focusRequester(focusRequesters.getValue(game.id))
                                        .onFocusChanged {
                                            if (it.isFocused) {
                                                selectedIndex = index
                                                selectedTool = null
                                            }
                                        }
                                        .focusable()
                                        .zIndex(if (selected) 1f else 0f)
                                        .launcherClickable(
                                        sound = LauncherSound.NAVIGATION,
                                            interactionSource =
                                                remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            selectedIndex = index
                                            selectedTool = null
                                            focusRequesters[game.id]?.requestFocus()
                                        },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .aspectRatio(1f)
                                            .tileBounce(libraryBounce, game.id),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (game.romUri != null && game.icon == null) {
                                        Box(
                                            modifier =
                                                Modifier.fillMaxSize()
                                                    .clip(tileShape)
                                                    .background(
                                                        MaterialTheme.colorScheme.surfaceVariant
                                                    ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                "ROM",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    LauncherItemArtwork(
                                        itemId = game.id,
                                        fallback = game.icon,
                                        fallbackArtworkUri = game.artworkUri,
                                        reloadToken = artworkReload,
                                        contentDescription = game.title,
                                        modifier = Modifier.fillMaxSize().clip(tileShape),
                                        contentScale = ContentScale.Fit,
                                    )
                                    if (game.id == importingId) {
                                        Box(
                                            Modifier.align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height((58f * windowHeightDp / 1080f).dp)
                                                .clip(
                                                    RoundedCornerShape(
                                                        bottomStart = (20 * u).dp,
                                                        bottomEnd = (20 * u).dp,
                                                    )
                                                )
                                                .background(Color.Black)
                                        ) {
                                            Box(
                                                Modifier.align(Alignment.CenterStart)
                                                    .padding(horizontal = 12.dp)
                                                    .fillMaxWidth(
                                                        RomImportPresentation.progress.coerceIn(
                                                            0f,
                                                            1f,
                                                        )
                                                    )
                                                    .height(4.dp)
                                                    .background(
                                                        outlineColor,
                                                        RoundedCornerShape(2.dp),
                                                    )
                                            )
                                        }
                                    }
                                    val tileFullyVisible by
                                        remember(gridState, index) {
                                            derivedStateOf {
                                                val layout = gridState.layoutInfo
                                                val visibleTile =
                                                    layout.visibleItemsInfo.firstOrNull {
                                                        it.index == index
                                                    }
                                                visibleTile != null &&
                                                    visibleTile.offset.y >=
                                                        layout.viewportStartOffset &&
                                                    visibleTile.offset.y +
                                                        visibleTile.size.height <=
                                                        layout.viewportEndOffset
                                            }
                                        }
                                    if (
                                        active &&
                                            gamePage == null &&
                                            toolDialog < 0 &&
                                            selectedTool == null &&
                                            selected &&
                                            tileFullyVisible
                                    ) {
                                        val showBubbleAbove =
                                            selectedTileTop >= 268f * referenceScale
                                        Popup(
                                            popupPositionProvider =
                                                object : PopupPositionProvider {
                                                    override fun calculatePosition(
                                                        anchorBounds: IntRect,
                                                        windowSize: IntSize,
                                                        layoutDirection: LayoutDirection,
                                                        popupContentSize: IntSize,
                                                    ): IntOffset {
                                                        val margin = (24f * referenceScale).toInt()
                                                        val centered =
                                                            Alignment.TopCenter.align(
                                                                popupContentSize,
                                                                IntSize(
                                                                    anchorBounds.width,
                                                                    popupContentSize.height,
                                                                ),
                                                                layoutDirection,
                                                            )
                                                        val x =
                                                            (anchorBounds.left + centered.x)
                                                                .coerceIn(
                                                                    margin,
                                                                    (windowSize.width -
                                                                            popupContentSize.width -
                                                                            margin)
                                                                        .coerceAtLeast(margin),
                                                                )
                                                        bubbleTailCenterPx =
                                                            (anchorBounds.center.x - x).toFloat()
                                                        val above =
                                                            anchorBounds.top -
                                                                popupContentSize.height +
                                                                (12f * referenceScale).toInt()
                                                        val below =
                                                            anchorBounds.bottom -
                                                                (12f * referenceScale).toInt()
                                                        val y =
                                                            if (showBubbleAbove && above >= margin)
                                                                above
                                                            else if (
                                                                !showBubbleAbove &&
                                                                    below +
                                                                        popupContentSize.height <=
                                                                        windowSize.height - margin
                                                            )
                                                                below
                                                            else if (above >= margin) above
                                                            else below
                                                        return IntOffset(
                                                            x,
                                                            y.coerceIn(
                                                                margin,
                                                                (windowSize.height -
                                                                        popupContentSize.height -
                                                                        margin)
                                                                    .coerceAtLeast(margin),
                                                            ),
                                                        )
                                                    }
                                                },
                                            properties = PopupProperties(focusable = false),
                                        ) {
                                            OriginalSpeechBubble(
                                                name =
                                                    LauncherItemMetadata.title(
                                                        context,
                                                        game.id,
                                                        game.title,
                                                    ),
                                                above = showBubbleAbove,
                                                tailCenterPx = bubbleTailCenterPx,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Column(
                Modifier.align(Alignment.TopStart).padding(start = (68 * u).dp, top = (236 * u).dp),
                verticalArrangement = Arrangement.spacedBy((28 * u).dp),
            ) {
                listOf("Filtro", "Orientación").forEachIndexed { index, label ->
                    Box(
                        Modifier.size((104 * u).dp)
                            .onGloballyPositioned { coordinates ->
                                val rect = coordinates.boundsInRoot()
                                val bounds =
                                    IntRect(
                                        rect.left.toInt(),
                                        rect.top.toInt(),
                                        rect.right.toInt(),
                                        rect.bottom.toInt(),
                                    )
                                if (toolBounds[index] != bounds)
                                    toolBounds =
                                        toolBounds.toMutableList().also { it[index] = bounds }
                            }
                            .focusRequester(toolFocusers[index])
                            .onFocusChanged {
                                if (it.isFocused && hasLibraryEntries)
                                    selectedTool = index
                            }
                            .focusProperties { canFocus = hasLibraryEntries }
                            .focusable()
                            .controllerState("library-tool-$index", selectedTool == index)
                            .drawWithContent {
                                drawContent()
                                if (selectedTool == index) {
                                    drawNavigationRing(outlineColor, size.minDimension / 2f)
                                }
                            }
                    ) {
                        LibraryToolButton(index, label) { openLibraryTool(index) }
                    }
                }
            }
            val railMetrics by
                remember(gridState, entries.size, columns) {
                    derivedStateOf {
                        val layout = gridState.layoutInfo
                        gridScrollRailMetrics(
                            entries.size,
                            columns,
                            layout.visibleItemsInfo.firstOrNull()?.size?.height ?: 0,
                            layout.mainAxisItemSpacing,
                            layout.viewportSize.height,
                            layout.beforeContentPadding,
                            layout.afterContentPadding,
                            gridState.firstVisibleItemIndex,
                            gridState.firstVisibleItemScrollOffset,
                            gridState.canScrollBackward,
                            gridState.canScrollForward,
                        )
                    }
                }
            DesignScrollRail(
                railMetrics.position,
                railMetrics.visibleFraction,
                Modifier.align(Alignment.TopEnd)
                    .padding(top = (236 * u).dp, end = (176 * u).dp)
                    .width((16 * u).dp)
                    .height((704 * u).dp),
            )
            if (toolDialog >= 0) {
                val consoles =
                    (context
                            .getSharedPreferences("library_preferences", Context.MODE_PRIVATE)
                            .getStringSet("consoles", emptySet())
                            .orEmpty() + loadedEntries.orEmpty().mapNotNull { it.console })
                        .sorted()
                val filterKeys: List<String?> = listOf(null, "Android") + consoles + "Favoritos"
                val labels =
                    if (toolDialog == 0) listOf("Todos", "Juegos Android") + consoles + "Favoritos"
                    else listOf("Nombre: A–Z", "Nombre: Z–A", "Recientes")
                val menu = toolDialog
                LauncherChoicePopup(
                    labels,
                    if (menu == 0) filterKeys.indexOf(filter).coerceAtLeast(0) else sortOrder,
                    toolBounds[menu],
                    "library-tool-menu",
                    onSelect = { index ->
                        if (menu == 0) filter = filterKeys[index] else sortOrder = index
                        toolDialog = -1
                        scope.launch {
                            withFrameNanos {}
                            focusLibraryTool(menu)
                        }
                    },
                    onDismiss = {
                        toolDialog = -1
                        scope.launch {
                            withFrameNanos {}
                            focusLibraryTool(menu)
                        }
                    },
                )
            } else
                selectedTool?.let { index ->
                    if (hasLibraryEntries)
                        Box(
                            Modifier.align(Alignment.TopStart)
                                .offset(x = (176 * u).dp, y = ((236 + index * 132) * u).dp)
                                .height((104 * u).dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            OriginalSpeechBubble(
                                if (index == 0) "Filtro" else "Orientación",
                                above = false,
                                sideLabel = true,
                            )
                        }
                }
            PageControllerHints(
                hints =
                    if (!hasLibraryEntries) emptyList()
                    else if (selectedTool != null) listOf("B" to "Atrás", "A" to "Abrir")
                    else listOf("≡" to "Opciones", "X" to "Detalles", "A" to "Jugar"),
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                onHintClick = { button ->
                    val entry = entries.getOrNull(selectedIndex)
                    when (button) {
                        "B" -> leaveLibraryTools()
                        "A" ->
                            if (selectedTool != null) openLibraryTool(selectedTool!!)
                            else entry?.let { openGame(it) }
                        "X" ->
                            entry?.let {
                                LauncherAudio.play(
                                    context,
                                    LauncherSound.WINDOW,
                                    fallback = LauncherSound.CONFIRM,
                                )
                                selectedDetails =
                                    LauncherItemDetails(
                                        id = it.id,
                                        title =
                                            LauncherItemMetadata.title(context, it.id, it.title),
                                        packageName = it.packageName,
                                        uri = it.romUri,
                                        emulatorPackage = it.emulatorPackage,
                                        vitaTitleId = it.vitaTitleId,
                                        console = it.console,
                                        icon = it.icon,
                                    )
                            }
                    }
                },
            )
        }
        selectedDetails?.let { details ->
            LauncherItemDetailsWindow(
                item = details,
                playWindowSound = false,
                onDismiss = { selectedDetails = null },
                onMetadataChanged = { artworkReload++ },
                onCatalogChanged = {
                    invalidateLauncherCatalogCaches()
                    catalogRefresh++
                },
            )
        }

        val entry = gamePage
        if (entry != null) {
            val requestLaunch = LocalGameLaunch.current
            GameDetailsScreen(
                item =
                    GameDetailsContent(
                        entry.id,
                        LauncherItemMetadata.title(context, entry.id, entry.title),
                        entry.icon,
                        entry.artworkUri,
                        if (entry.romUri == null) "Android" else entry.console ?: "ROM",
                        fileUri = entry.romUri,
                        packageName = entry.packageName,
                    ),
                profileImage = profileImage,
                onPlay = {
                    val title = LauncherItemMetadata.title(context, entry.id, entry.title)
                    val request =
                        GameLaunchRequest(
                            entry.id,
                            title,
                            preparedPage?.hero ?: entry.icon,
                            entry.packageName ?: entry.emulatorPackage,
                        ) { onTargetChosen ->
                            launchLibraryEntry(context, entry, onTargetChosen)
                        }
                    if (requestLaunch != null) requestLaunch(request)
                    else {
                        LauncherAudio.play(context, LauncherSound.GAME)
                        request.launch(null)
                    }
                },
                onClose = {
                    gamePage = null
                    preparedPage = null
                    onGamePageChanged(false)
                },
                prepared = preparedPage,
            )
        }
    }
}

// BLOQUE: DIBUJO DE TARJETA Y BURBUJA
private fun drawLibraryGameCard(
    c: NativeCanvas,
    cy: Float,
    drawable: android.graphics.drawable.Drawable,
) {
    drawGameCardVector(c, 35.5f, cy, 31f, 40f, drawable)
}

@Composable
private fun OriginalSpeechBubble(name: String, above: Boolean, tailCenterPx: Float? = null, sideLabel: Boolean = false) {
    val context = LocalContext.current
    val cardDrawable =
        remember(context) {
            androidx.core.content.ContextCompat.getDrawable(context, R.drawable.game_card)!!
        }
    val density = LocalDensity.current
    val unit = designUnit()
    val text =
        remember(context) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = ResourcesCompat.getFont(context, R.font.dm_sans_bold)
                textSize = 36f
            }
        }
    val displayName = name.trim()
    val width = max(170f, (if (sideLabel) 0f else 31f + 15f) + text.measureText(displayName) + 40f)
    val surface = MaterialTheme.colorScheme.surface.toArgb()
    val selectedAccent = LocalLauncherOutlineColor.current
    val accent =
        (if (isMonochromeAccent(selectedAccent))
                readableAccent(selectedAccent, MaterialTheme.colorScheme.surface)
            else selectedAccent)
            .toArgb()
    androidx.compose.foundation.Canvas(
        Modifier.controllerState(if (sideLabel) "library-tool-bubble" else "library-name-bubble", true)
            .alpha(LocalTemporaryLauncherOpacity.current)
            .padding((12f * unit).dp)
            .requiredSize(((width + if (sideLabel) 20f else 0f) * unit).dp, ((if (sideLabel) 78f else 102f) * unit).dp)
    ) {
        val c = drawContext.canvas.nativeCanvas
        c.withScale(unit * density.density, unit * density.density) {
            val bodyTop = if (sideLabel || above) 0f else 24f
            val bodyLeft = if (sideLabel) 20f else 0f
            val bottom = bodyTop + 78f
            val body =
                Path().apply {
                    addRoundRect(RectF(bodyLeft, bodyTop, bodyLeft + width, bottom), 24f, 24f, Path.Direction.CW)
                }
            val tail =
                Path().apply {
                    val center =
                        tailCenterPx?.div(unit * density.density)?.minus(12f) ?: (width / 2f)
                    if (sideLabel) {
                        moveTo(bodyLeft + 2f, 23f)
                        lineTo(bodyLeft - 10f, 39f)
                        lineTo(bodyLeft + 2f, 55f)
                    } else if (above) {
                        moveTo(center - 16, bottom - 2)
                        lineTo(center, bottom + 10)
                        lineTo(center + 16, bottom - 2)
                    } else {
                        moveTo(center - 16, bodyTop + 2)
                        lineTo(center, bodyTop - 10)
                        lineTo(center + 16, bodyTop + 2)
                    }
                    close()
                }
            body.op(tail, Path.Op.UNION)
            val fill =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = surface
                    setShadowLayer(7f, 0f, 0f, android.graphics.Color.argb(42, 0, 0, 0))
                }
            drawPath(body, fill)
            if (!sideLabel) drawLibraryGameCard(this, bodyTop + 39f, cardDrawable)
            text.color = accent
            val metrics = text.fontMetrics
            val baseline = bodyTop + 39f - (metrics.ascent + metrics.descent) / 2f
            drawText(displayName, if (sideLabel) bodyLeft + (width - text.measureText(displayName)) / 2f else 20f + 31f + 15f, baseline, text)
        }
    }
}

internal fun loadHiddenRomDetails(context: Context): List<LauncherItemDetails> =
    loadRomEntries(context, includeHidden = true)
        .filter { LauncherItemMetadata.isHidden(context, it.id) }
        .map {
            LauncherItemDetails(
                it.id,
                LauncherItemMetadata.title(context, it.id, it.title),
                uri = it.romUri,
                emulatorPackage = it.emulatorPackage,
                vitaTitleId = it.vitaTitleId,
                console = it.console,
                icon = it.icon,
            )
        }

// BLOQUE: DESCUBRIMIENTO DE JUEGOS ANDROID Y ROMS
@Suppress("DEPRECATION")
private fun loadAndroidGames(context: Context): List<LibraryEntry> {
    val packageManager = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val activities =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0L),
            )
        } else {
            packageManager.queryIntentActivities(launcherIntent, 0)
        }

    val installedGames = activities
        .asSequence()
        .map { it.activityInfo.applicationInfo }
        .filter { appInfo ->
            val id = "app:${appInfo.packageName}"
            appInfo.packageName != context.packageName &&
                !LauncherItemMetadata.isHidden(context, id) &&
                LauncherItemMetadata.isGame(
                    context,
                    id,
                    appInfo.category == android.content.pm.ApplicationInfo.CATEGORY_GAME,
                )
        }
        .distinctBy { it.packageName }
        .map { appInfo ->
            val id = "app:${appInfo.packageName}"
            val artUri = LauncherItemMetadata.artworkUri(context, id)
            val artwork = LauncherItemMetadata.loadArtworkBitmap(context, id)
            LibraryEntry(
                id = id,
                packageName = appInfo.packageName,
                title = packageManager.getApplicationLabel(appInfo).toString(),
                artworkUri = artUri,
                icon =
                    if (artUri != null) artwork
                    else renderExpandedLauncherIcon(
                        context,
                        appInfo.packageName,
                        128,
                        roundCorners = false,
                    ),
            )
        }
        .sortedBy { it.title.lowercase() }
        .toList()

    val shortcutGames = queryPinnedLauncherShortcuts(context)
        .asSequence()
        .filter { it.`package` != context.packageName }
        .mapNotNull { shortcut ->
            val id = "shortcut:${shortcut.`package`}:${shortcut.id}"
            if (
                LauncherItemMetadata.isHidden(context, id) ||
                    !LauncherItemMetadata.isGame(context, id, false)
            ) return@mapNotNull null
            val title = shortcut.shortLabel?.toString()?.takeIf(String::isNotBlank)
                ?: shortcut.longLabel?.toString()?.takeIf(String::isNotBlank)
                ?: shortcut.id
            val artUri = LauncherItemMetadata.artworkUri(context, id)
            val icon = if (artUri != null) LauncherItemMetadata.loadArtworkBitmap(context, id)
                else renderShortcutIcon(context, shortcut, 192, roundCorners = false)
            LibraryEntry(
                id = id,
                title = title,
                icon = icon,
                packageName = shortcut.`package`,
                artworkUri = artUri,
                shortcutId = shortcut.id,
            )
        }
        .toList()

    return (installedGames + shortcutGames)
        .distinctBy { it.id }
        .sortedBy { it.title.lowercase() }
}

private fun loadRomEntries(context: Context, includeHidden: Boolean = false): List<LibraryEntry> {
    val preferences = context.getSharedPreferences("library_preferences", Context.MODE_PRIVATE)
    val consoles = preferences.getStringSet("consoles", emptySet()).orEmpty()
    val entries = mutableListOf<LibraryEntry>()
    val supportedExtensions =
        setOf(
            "nes",
            "fds",
            "unf",
            "unif",
            "smc",
            "sfc",
            "fig",
            "swc",
            "gb",
            "gbc",
            "gba",
            "nds",
            "dsi",
            "3ds",
            "cia",
            "cxi",
            "cci",
            "n64",
            "z64",
            "v64",
            "iso",
            "gcm",
            "wbfs",
            "wia",
            "rvz",
            "wud",
            "wux",
            "xci",
            "nsp",
            "cue",
            "bin",
            "chd",
            "pbp",
            "cso",
            "md",
            "gen",
            "smd",
            "32x",
            "sms",
            "gg",
            "sg",
            "a26",
            "a52",
            "a78",
            "jag",
            "lnx",
            "pce",
            "s16",
            "mdf",
            "mds",
            "ecm",
            "ccd",
            "zip",
            "7z",
            "rar",
            "tar",
            "gz",
            "rom",
            "vpk",
            "pkg",
            "mai",
            "psvita",
            "psv",
            "vita",
            "dpt",
            "j64",
            "d64",
            "t64",
            "tap",
            "crt",
            "prg",
            "adf",
            "adz",
            "hdf",
            "lha",
            "dsk",
            "img",
            "cdi",
            "gdi",
            "gbs",
            "nds",
            "gbx",
            "a78",
            "cas",
            "pzx",
            "tzx",
            "dsk",
            "sna",
            "z80",
            "tap",
            "atr",
            "xfd",
            "d88",
            "m3u",
            "bml",
            "key",
            "gcz",
            "wbfs",
            "ciso",
            "nrg",
            "ccd",
            "sub",
            "cue",
        )

    consoles.forEach { console ->
        val emulator = preferences.getString("emulator_$console", null)
        val directories = preferences.getStringSet("rom_dirs_$console", emptySet()).orEmpty()
        directories.forEach { rawUri ->
            runCatching {
                val treeUri = Uri.parse(rawUri)
                val rootId = DocumentsContract.getTreeDocumentId(treeUri)
                collectRomFiles(
                    context = context,
                    treeUri = treeUri,
                    documentId = rootId,
                    console = console,
                    emulatorPackage = emulator,
                    extensions = supportedExtensions,
                    output = entries,
                    depth = 0,
                    includeHidden = includeHidden,
                )
            }
        }
    }
    return entries.distinctBy { it.id }.sortedBy { it.title.lowercase() }
}

private fun collectRomFiles(
    context: Context,
    treeUri: Uri,
    documentId: String,
    console: String,
    emulatorPackage: String?,
    extensions: Set<String>,
    output: MutableList<LibraryEntry>,
    depth: Int,
    includeHidden: Boolean = false,
) {
    if (depth > 12) return
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
    val projection =
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameColumn =
            cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
        while (cursor.moveToNext()) {
            val childId = cursor.getString(idColumn)
            val name = cursor.getString(nameColumn) ?: continue
            val mime = cursor.getString(mimeColumn)
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                runCatching {
                    collectRomFiles(
                        context,
                        treeUri,
                        childId,
                        console,
                        emulatorPackage,
                        extensions,
                        output,
                        depth + 1,
                        includeHidden,
                    )
                }
            } else if (name.substringAfterLast('.', "").lowercase() in extensions) {
                val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                val itemId = "rom:$fileUri"
                if (includeHidden || !LauncherItemMetadata.isHidden(context, itemId)) {
                    val extension = name.substringAfterLast('.', "").lowercase()
                    val vitaTitleId =
                        if (extension in setOf("psvita", "dpt", "psv", "vita")) {
                            readVitaTitleId(context, fileUri, extension)
                        } else null
                    val artwork = LauncherItemMetadata.loadArtworkBitmap(context, itemId)
                    output +=
                        LibraryEntry(
                            id = itemId,
                            title = name.substringBeforeLast('.'),
                            icon = artwork,
                            artworkUri =
                                if (artwork != null)
                                    LauncherItemMetadata.artworkUri(context, itemId)
                                else null,
                            romUri = fileUri,
                            console = console,
                            emulatorPackage = emulatorPackage,
                            vitaTitleId = vitaTitleId,
                        )
                }
            }
        }
    }
}

private fun readVitaTitleId(context: Context, uri: Uri, extension: String): String? = runCatching {
    val contents =
        context.contentResolver
            .openInputStream(uri)
            ?.bufferedReader()
            ?.use { it.readText() }
            .orEmpty()
    val id =
        if (extension == "dpt") {
            Regex("(?i)\\[vita_game_id\\]\\s*([A-Z0-9]{9})").find(contents)?.groupValues?.get(1)
                ?: Regex("(?i)\\b([A-Z]{4}[0-9]{5})\\b").find(contents)?.groupValues?.get(1)
        } else {
            Regex("(?i)\\b([A-Z]{4}[0-9]{5})\\b").find(contents)?.groupValues?.get(1)
                ?: contents.trim().takeIf { it.matches(Regex("(?i)[A-Z0-9]{9}")) }
        }
    id?.uppercase()
}
    .getOrNull()

// BLOQUE: APERTURA DEL JUEGO O ROM
private fun launchLibraryEntry(
    context: Context,
    entry: LibraryEntry,
    onTargetChosen: ((String) -> Unit)?,
): Boolean {
    val packageName = entry.packageName
    val shortcutId = entry.shortcutId
    if (packageName != null && shortcutId != null) {
        if (!launchPinnedLauncherShortcut(context, packageName, shortcutId)) return false
        RecentLibraryItems.record(
            context,
            RecentLibraryItem(
                entry.id,
                entry.title,
                packageName = packageName,
                shortcutId = shortcutId,
            ),
        )
        return true
    }
    if (packageName != null) {
        if (!launchInstalledApp(context, packageName, game = true)) return false
        RecentLibraryItems.record(
            context,
            RecentLibraryItem("app:$packageName", entry.title, packageName = packageName),
        )
        return true
    }

    val uri = entry.romUri ?: return false
    val launched =
        if (entry.vitaTitleId != null && !entry.emulatorPackage.isNullOrBlank()) {
            launchVitaGameExternally(context, entry.emulatorPackage, entry.vitaTitleId)
        } else {
            launchRomInExternalEmulator(context, uri, entry.emulatorPackage, onTargetChosen)
        }
    if (launched) {
        RecentLibraryItems.record(
            context,
            RecentLibraryItem(
                id = "rom:$uri",
                title = entry.title,
                romUri = uri,
                emulatorPackage = entry.emulatorPackage,
                vitaTitleId = entry.vitaTitleId,
            ),
        )
    }
    return launched
}
