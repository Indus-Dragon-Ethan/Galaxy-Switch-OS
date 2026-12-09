package com.galaxyswitchos.com

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.edit
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withClip
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlin.math.abs

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// BLOQUE: MODELOS Y ESTADO DE INICIO
private const val SLOT_COUNT = 12

private enum class HomeSection {
    HOME,
    APPLICATIONS,
    SETTINGS,
    PROFILE,
    NEWS,
    ALBUM,
    FRIENDS,
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDockOutline(
    color: Color,
) {
    drawNavigationRing(color, size.minDimension / 2f)
}

private enum class FocusZone {
    CAROUSEL,
    DOCK,
}

private enum class DockIcon {
    NEWS,
    STORE,
    ALBUM,
    FRIENDS,
    APPLICATIONS,
    CONTROLS,
    SETTINGS,
    SLEEP,
}

private data class DockItem(
    val name: String,
    val icon: DockIcon,
    val color: Color,
    val active: Boolean = false,
)

internal data class HomeRecentTile(
    val item: RecentLibraryItem,
    val icon: androidx.compose.ui.graphics.ImageBitmap?,
    val artworkUri: Uri? = null,
)

private var cachedHomeRecentTiles: List<HomeRecentTile> = emptyList()

internal fun prepareHomeRecentTiles(context: Context) {
    loadHomeRecentTiles(context)
}

internal data class PreparedHomeBackground(
    val uri: String?,
    val bitmap: androidx.compose.ui.graphics.ImageBitmap?,
    val heroId: String?,
    val hero: androidx.compose.ui.graphics.ImageBitmap?,
)

internal suspend fun prepareHomeBackground(context: Context): PreparedHomeBackground =
    withContext(Dispatchers.IO) {
        prepareHomeRecentTiles(context)
        val prefs = context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
        val uri = prefs.getString("wallpaper_uri", null)
        val bitmap =
            uri?.takeUnless { prefs.getBoolean("wallpaper_is_video", false) }
                ?.let { GameContentStore.image(context, it) }
        val heroId =
            cachedHomeRecentTiles.firstOrNull()?.item?.id.takeIf {
                prefs.getBoolean("wallpaper_game_heroes", false)
            }
        val hero =
            heroId
                ?.let { GameContentStore.read(context, it).hero }
                ?.takeIf { it.isNotBlank() }
                ?.let { GameContentStore.image(context, it) }
        PreparedHomeBackground(uri, bitmap, heroId, hero)
    }

private val dockItems =
    listOf(
        DockItem("Noticias", DockIcon.NEWS, Color(0xFFF44242), true),
        DockItem("Tienda", DockIcon.STORE, Color(0xFFF5B500), true),
        DockItem("Álbum", DockIcon.ALBUM, Color(0xFF4888D9), true),
        DockItem("Amigos", DockIcon.FRIENDS, Color(0xFF00C873), true),
        DockItem("Aplicaciones", DockIcon.APPLICATIONS, Color(0xFF368F99), true),
        DockItem("Controles", DockIcon.CONTROLS, Color(0xFF1762C1), true),
        DockItem("Configuración", DockIcon.SETTINGS, Color(0xFF858585), true),
        DockItem("Bloquear pantalla", DockIcon.SLEEP, Color(0xFF2CADCE), true),
    )

// BLOQUE: PANTALLA DE INICIO Y DISTRIBUCIÓN GENERAL
@Composable
fun GalaxySwitchHome(
    themeMode: String,
    outlineColor: Color,
    onThemeModeChange: (String) -> Unit,
    onOutlineColorChange: (Color?) -> Unit,
    homeIntentVersion: Int = 0,
    foregroundReturnVersion: Int = 0,
    profileRequestVersion: Int = 0,
    onReturnPrepared: (Int, Int) -> Unit = { _, _ -> },
    initialWallpaperUri: String? = null,
    initialWallpaperBitmap: androidx.compose.ui.graphics.ImageBitmap? = null,
    initialHeroId: String? = null,
    initialHeroBitmap: androidx.compose.ui.graphics.ImageBitmap? = null,
    setupReady: Boolean = true,
) {
    val designScale = designUnit()
    val context = LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current as? MainActivity
    val preferences = remember {
        context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
    }
    var selectedTile by remember { mutableIntStateOf(0) }
    var recentTiles by remember { mutableStateOf(cachedHomeRecentTiles) }
    var useGameHeroes by remember {
        mutableStateOf(preferences.getBoolean("wallpaper_game_heroes", false))
    }
    var wallpaperUri by remember {
        mutableStateOf(preferences.getString("wallpaper_uri", null))
    }
    var profileImageUri by remember {
        mutableStateOf(preferences.getString("profile_image_uri", null))
    }
    val homeScope = rememberCoroutineScope()
    val profileImagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                homeScope.launch {
                    importLauncherMedia(context, uri) { local ->
                        profileImageUri = local
                        preferences.edit { putString("profile_image_uri", local) }
                    }
                }
            }
        }
    val profileImage by
        produceState<androidx.compose.ui.graphics.ImageBitmap?>(
            initialValue = null,
            key1 = profileImageUri,
        ) {
            value = null
            value = profileImageUri?.let { rawUri ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        android.graphics.ImageDecoder.decodeBitmap(
                                android.graphics.ImageDecoder.createSource(
                                    context.contentResolver,
                                    rawUri.toUri(),
                                )
                            ) { decoder, info, _ ->
                                val ratio =
                                    minOf(1f, 512f / maxOf(info.size.width, info.size.height))
                                decoder.setTargetSize(
                                    maxOf(1, (info.size.width * ratio).toInt()),
                                    maxOf(1, (info.size.height * ratio).toInt()),
                                )
                                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                            }
                            .asImageBitmap()
                    }
                        .getOrNull()
                }
            }
        }
    // Temporary visual adjustment setting, independent of the selected wallpaper.
    var temporaryTransparencyEnabled by remember {
        mutableStateOf(preferences.getBoolean(TEMPORARY_TRANSPARENCY_KEY, false))
    }
    var wallpaperIsVideo by remember {
        mutableStateOf(preferences.getBoolean("wallpaper_is_video", false))
    }
    val wallpaperPicker =
        rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocument()) { uri
            ->
            if (uri != null) {
                homeScope.launch {
                    val video = withContext(Dispatchers.IO) { isVideoWallpaper(context, uri) }
                    importLauncherMedia(context, uri) { local ->
                        wallpaperUri = local
                        wallpaperIsVideo = video
                        preferences.edit {
                            putString("wallpaper_uri", local)
                            putBoolean("wallpaper_is_video", video)
                        }
                    }
                }
            }
        }
    LaunchedEffect(preferences) {
        for ((key, raw) in preferences.all) {
            if (key != "profile_image_uri" && key != "wallpaper_uri" && !key.startsWith("audio_track_")) continue
            if (raw !is String || raw.toUri().scheme != "content") continue
            val local = try {
                copyLauncherMedia(context, raw.toUri())
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                continue
            }
            if (preferences.getString(key, null) == raw) {
                preferences.edit { putString(key, local) }
                when (key) {
                    "profile_image_uri" -> profileImageUri = local
                    "wallpaper_uri" -> wallpaperUri = local
                }
            }
        }
    }
    val manualWallpaperBitmap by
        produceState<androidx.compose.ui.graphics.ImageBitmap?>(
            initialValue = initialWallpaperBitmap.takeIf { wallpaperUri == initialWallpaperUri },
            key1 = wallpaperUri,
            key2 = wallpaperIsVideo,
        ) {
            value =
                if (wallpaperIsVideo) null
                else if (wallpaperUri == initialWallpaperUri && initialWallpaperBitmap != null)
                    initialWallpaperBitmap
                else
                    wallpaperUri?.let { rawUri ->
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver
                                    .openInputStream(rawUri.toUri())
                                    ?.use { stream -> BitmapFactory.decodeStream(stream) }
                                    ?.asImageBitmap()
                            }
                                .getOrNull()
                        }
                    }
        }

    val heroRevision = GameContentStore.revision
    val selectedHeroId = recentTiles.getOrNull(selectedTile)?.item?.id.takeIf { useGameHeroes }
    val selectedHero by
        produceState<androidx.compose.ui.graphics.ImageBitmap?>(
            initialHeroBitmap.takeIf { selectedHeroId == initialHeroId },
            selectedHeroId,
            heroRevision,
        ) {
            if (selectedHeroId == null) {
                value = null
                return@produceState
            }
            val uri =
                withContext(Dispatchers.IO) { GameContentStore.read(context, selectedHeroId).hero }
            value =
                if (uri.isBlank()) null
                else
                    GameContentStore.cachedImage(context, uri)
                        ?: GameContentStore.image(context, uri)
        }
    val wallpaperBitmap =
        if (useGameHeroes) selectedHero ?: manualWallpaperBitmap else manualWallpaperBitmap

    val wallpaperVideo = wallpaperUri?.takeIf {
        wallpaperIsVideo && (!useGameHeroes || selectedHero == null)
    }
    val hasBackdrop = wallpaperBitmap != null || wallpaperVideo != null
    val temporaryOpacity = temporaryLauncherOpacity(temporaryTransparencyEnabled)

    val videoFrame by
        produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, wallpaperVideo) {
            value = wallpaperVideo?.let { videoWallpaperFrame(context, it) }
        }
    val contrastBitmap = wallpaperBitmap ?: videoFrame.takeIf { wallpaperVideo != null }
    val contrastMap =
        remember(contrastBitmap) {
            contrastBitmap?.let { image ->
                val bitmap = image.asAndroidBitmap()
                val ratio = 256f / maxOf(bitmap.width, bitmap.height)
                val reduced =
                    bitmap.scale(
                        maxOf(1, (bitmap.width * ratio).toInt()),
                        maxOf(1, (bitmap.height * ratio).toInt()),
                    )
                val pixels = IntArray(reduced.width * reduced.height)
                reduced.getPixels(pixels, 0, reduced.width, 0, 0, reduced.width, reduced.height)
                WallpaperContrastMap(pixels, reduced.width, reduced.height)
            }
        }
    val viewportSize = LocalWindowInfo.current.containerSize
    val backdropColor = MaterialTheme.colorScheme.background

    var currentSection by remember {
        mutableStateOf(HomeSection.HOME)
    }

    var sectionBeforeProfile by remember { mutableStateOf(HomeSection.HOME) }

    fun openProfile() {
        if (currentSection == HomeSection.PROFILE) return
        sectionBeforeProfile = currentSection
        currentSection = HomeSection.PROFILE
        LauncherAudio.play(context, LauncherSound.PROFILE_OPEN)
    }

    val tileFocusers = remember {
        List(SLOT_COUNT) { FocusRequester() }
    }
    val homeInputFocusRequester = remember { FocusRequester() }

    val dockFocusers = remember {
        List(dockItems.size) { FocusRequester() }
    }

    val horizontalScroll = rememberScrollState()
    val screenWidthPx = LocalWindowInfo.current.containerSize.width.toFloat()
    val density = LocalDensity.current
    val carouselRailState = remember { mutableFloatStateOf(0f) }
    var dockCenters by remember { mutableStateOf<Map<Int, Float>>(emptyMap()) }
    var selectedDock by remember { mutableIntStateOf(-1) }
    var focusZone by remember { mutableStateOf(FocusZone.CAROUSEL) }
    var selectedHomePage by remember { mutableIntStateOf(0) }
    var gamePageOpen by remember(currentSection, selectedHomePage) { mutableStateOf(false) }
    val pageHintStates = remember {
        mutableMapOf<Pair<HomeSection, Int>, PageControllerHintState>()
    }
    val currentPageHints =
        pageHintStates.getOrPut(currentSection to selectedHomePage) { PageControllerHintState() }
    var sectionMotionInitialized by remember { mutableStateOf(false) }
    val homeContentOpacity =
        remember(currentSection, selectedHomePage) {
            androidx.compose.animation.core.Animatable(if (sectionMotionInitialized) 0f else 1f)
        }
    LaunchedEffect(homeContentOpacity) {
        sectionMotionInitialized = true
        homeContentOpacity.animateTo(
            1f,
            tween(
                220,
                delayMillis = 160,
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            ),
        )
    }
    var pendingRomImports by remember { mutableStateOf<List<HomeRecentTile>>(emptyList()) }
    var activeRomImportId by remember { mutableStateOf<String?>(null) }
    var romImportElapsedMs by remember { mutableIntStateOf(0) }
    var selectedDetails by remember { mutableStateOf<LauncherItemDetails?>(null) }
    var artworkReload by remember { mutableIntStateOf(0) }
    var catalogRefresh by remember { mutableIntStateOf(0) }
    var returnVersion by remember { mutableIntStateOf(0) }
    var returningToFirstTile by remember { mutableStateOf(false) }

    var launchRequest by remember { mutableStateOf<GameLaunchRequest?>(null) }
    fun finishGameLaunch() {
        LauncherAudio.endGameLaunchAudio()
        launchRequest = null
    }
    val nativeGameSetup = remember(context) { NativeGameSetupFlow(context) }
    val nativeHomeReady = setupReady && launchRequest == null &&
        currentSection == HomeSection.HOME && selectedHomePage == 0 &&
        !gamePageOpen && selectedDetails == null
    var nativeInventoryReady by remember(nativeHomeReady, catalogRefresh) { mutableStateOf(false) }
    val carouselBounce =
        rememberTileBounce<Int>(currentSection == HomeSection.HOME && selectedHomePage == 0)

    fun closeProfile() {
        currentSection = sectionBeforeProfile
        if (currentSection == HomeSection.HOME && selectedHomePage == 0) {
            LauncherAudio.playBackToHome(context)
        }
    }

    fun selectHomePage(index: Int, previousSound: LauncherSound? = null) {
        val returning = selectedHomePage != 0 && index == 0
        selectedHomePage = index
        if (returning) LauncherAudio.playBackToHome(context, fallback = previousSound)
    }

    fun returnToFirstHomeTile() {
        LauncherAudio.playBackToHome(context)
        returningToFirstTile = true
        selectedTile = 0
        selectedDock = -1
        focusZone = FocusZone.CAROUSEL
        selectedHomePage = 0
        carouselRailState.floatValue = 0f
        currentSection = HomeSection.HOME
        returnVersion++
    }

    fun enqueueGameArrivals(arrivals: List<HomeRecentTile>) {
        val existing = pendingRomImports.mapTo(mutableSetOf()) { it.item.id }
        val additions = arrivals.filter {
            it.item.id !in existing && isRecentGame(context, it.item)
        }
        if (additions.isEmpty()) return
        val ids = additions.mapTo(mutableSetOf()) { it.item.id }
        RecentLibraryItems.markRomImportsPending(context, ids)
        recentTiles = recentTiles.filterNot { it.item.id in ids }
        pendingRomImports = pendingRomImports + additions
        currentSection = HomeSection.HOME
        selectedHomePage = 0
        selectedTile = 0
        selectedDock = -1
        focusZone = FocusZone.CAROUSEL
        carouselRailState.floatValue = 0f
        returnVersion++
    }

    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(receiverContext: Context, intent: Intent) {
                    if (
                        intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                            intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                    )
                        return
                    if (
                        intent.action == Intent.ACTION_PACKAGE_ADDED &&
                            intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                    )
                        return
                    invalidateLauncherCatalogCaches()
                    catalogRefresh++
                    homeScope.launch {
                        preloadLauncherApplications(context)
                        preloadLibraryEntries(context)
                    }
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }

    val lifecycleOwner = remember(context) { findLifecycleOwner(context) }

    LaunchedEffect(selectedTile) {
        // Keep only the selected end tile inset; the opposite end may clip off-screen.
        if (selectedTile == 0) horizontalScroll.animateScrollTo(0)
        else if (selectedTile == SLOT_COUNT - 1) {
            horizontalScroll.animateScrollTo(horizontalScroll.maxValue)
        }
    }

    fun focusTile(index: Int) {
        returningToFirstTile = false
        val target = index.coerceIn(0, SLOT_COUNT - 1)
        selectedTile = target
        focusZone = FocusZone.CAROUSEL
        tileFocusers[target].requestFocus()
    }

    fun focusDock(index: Int) {
        returningToFirstTile = false
        val target = index.coerceIn(0, dockItems.lastIndex)
        selectedDock = target
        focusZone = FocusZone.DOCK
        dockFocusers[target].requestFocus()
    }

    fun launchAndPromoteRecent(tile: HomeRecentTile) {
        if (tile.item.id == PanelGameSession.item?.id) {
            if (tile.item.romUri != null) {
                if (!GlobalControlPanelService.selectGame(tile.item)) GlobalControlPanelService.recents()
                return
            }
            val pkg = tile.item.packageName ?: tile.item.emulatorPackage
            if (pkg != null && launchInstalledApp(context, pkg)) return
            GlobalControlPanelService.recents()
            return
        }
        val updatedItem =
            currentRomEmulator(tile.item).copy(
                title = LauncherItemMetadata.title(context, tile.item.id, tile.item.title)
            )
        val updatedTile = tile.copy(item = updatedItem)
        if (launchRequest != null) return
        carouselBounce.confirm(
            selectedTile,
            onStart = { LauncherAudio.play(context, LauncherSound.GAME) },
        ) {
            if (
                currentSection == HomeSection.HOME && selectedHomePage == 0 && launchRequest == null
            ) {
                LauncherAudio.beginGameLaunchAudio()
                launchRequest =
                    GameLaunchRequest(
                        updatedItem.id,
                        updatedItem.title,
                        tile.icon,
                        updatedItem.packageName ?: updatedItem.emulatorPackage,
                    ) { onTargetChosen ->
                        launchRecentTile(context, updatedTile, onTargetChosen).also { launched ->
                            if (launched) RecentLibraryItems.record(context, updatedItem)
                        }
                    }
            }
        }
    }

    var showSleepPowerMenu by remember { mutableStateOf(false) }
    var restoreAfterLock by remember { mutableStateOf(false) }
    fun lockFromDock() {
        restoreAfterLock = true
        lockLauncherDevice(context)
    }
    val sleepPress =
        remember(context) {
            SleepButtonPress(
                { lockFromDock() },
                {
                    if (!GlobalControlPanelService.powerDialog()) showSleepPowerMenu = true
                },
            )
        }
    DisposableEffect(lifecycleOwner, sleepPress) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) sleepPress.cancel()
            if (event == Lifecycle.Event.ON_RESUME && restoreAfterLock) {
                restoreAfterLock = false
                returnToFirstHomeTile()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
            sleepPress.cancel()
        }
    }
    LaunchedEffect(currentSection, selectedHomePage, focusZone, selectedDock) {
        if (
            currentSection != HomeSection.HOME ||
                selectedHomePage != 0 ||
                focusZone != FocusZone.DOCK ||
                selectedDock != 7
        )
            sleepPress.cancel()
    }

    var showControls by remember { mutableStateOf(false) }
    val showCloseGame = PanelGameSession.item != null && currentSection == HomeSection.HOME &&
        selectedHomePage == 0 && !gamePageOpen && selectedDetails == null &&
        launchRequest == null && !showControls && !showSleepPowerMenu
    fun openGameRecents() {
        if (PanelGameSession.item != null && !GlobalControlPanelService.recents()) {
            android.widget.Toast.makeText(context, "Activa el servicio de accesibilidad del panel de control para abrir Recientes.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val previewTile =
        recentTiles.getOrNull(selectedTile)?.takeIf { it.item.id != activeRomImportId }
    GameFocusSound(
        previewTile?.item?.id?.takeIf {
            currentSection == HomeSection.HOME &&
                selectedHomePage == 0 &&
                focusZone == FocusZone.CAROUSEL &&
                !gamePageOpen && selectedDetails == null &&
                launchRequest == null &&
                !showControls &&
                !showSleepPowerMenu
        }
    )

    fun openDockItem(index: Int) {
        val icon = dockItems[index].icon
        if (icon != DockIcon.SLEEP) LauncherAudio.play(context, LauncherSound.valueOf(icon.name))
        if (!dockItems[index].active) return
        if (icon == DockIcon.STORE) {
            val store = preferences.getString("store_package", null)
            if (store == null || !runCatching { launchInstalledApp(context, store) }.getOrDefault(false))
                android.widget.Toast.makeText(context, "Elige una aplicación en Apariencia → Elegir tienda.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (icon == DockIcon.CONTROLS) {
            showControls = true
            return
        }
        if (icon == DockIcon.SLEEP) {
            lockFromDock()
            return
        }

        currentSection =
            when (dockItems[index].icon) {
                DockIcon.NEWS -> HomeSection.NEWS
                DockIcon.ALBUM -> HomeSection.ALBUM
                DockIcon.FRIENDS -> HomeSection.FRIENDS
                DockIcon.APPLICATIONS -> HomeSection.APPLICATIONS
                DockIcon.SETTINGS -> HomeSection.SETTINGS
                else -> HomeSection.HOME
            }
    }

    LaunchedEffect(currentSection) {
        if (currentSection == HomeSection.PROFILE) {
            withFrameNanos {}
            homeInputFocusRequester.requestFocus()
        }
    }

    LaunchedEffect(Unit) {
        homeInputFocusRequester.requestFocus()
        preloadLauncherApplications(context)
    }

    var externalReturnPresentation by remember { mutableIntStateOf(0) }
    var handledHomeIntent by remember { mutableIntStateOf(0) }
    var handledForegroundReturn by remember { mutableIntStateOf(0) }
    LaunchedEffect(homeIntentVersion, foregroundReturnVersion) {
        val homeRequested = handledHomeIntent != homeIntentVersion
        val resumed = handledForegroundReturn != foregroundReturnVersion
        handledHomeIntent = homeIntentVersion
        handledForegroundReturn = foregroundReturnVersion
        val externalLaunch = preferences.getBoolean("return_home_after_external", false)
        if (homeRequested || externalLaunch) {
            if (externalLaunch) externalReturnPresentation++
            finishGameLaunch()
            preferences.edit { remove("return_home_after_external") }
            gamePageOpen = false
            currentSection = HomeSection.HOME
            selectedHomePage = 0
            selectedTile = 0
            carouselRailState.floatValue = 0f
            selectedDock = -1
            focusZone = FocusZone.CAROUSEL
            returnVersion++
        }
        if (resumed || homeRequested || externalLaunch) {
            withFrameNanos {}
            if (currentSection == HomeSection.HOME && selectedHomePage == 0 && !gamePageOpen) {
                LauncherAudio.play(context, LauncherSound.RETURN)
            }
        }
    }

    // Solo permite presentar la ventana cuando esta composición ya contiene el destino de regreso.
    androidx.compose.runtime.SideEffect {
        if (handledHomeIntent == homeIntentVersion && handledForegroundReturn == foregroundReturnVersion) {
            onReturnPrepared(homeIntentVersion, foregroundReturnVersion)
        }
    }

    LaunchedEffect(profileRequestVersion) {
        if (profileRequestVersion > 0 && !gamePageOpen && launchRequest == null) openProfile()
    }

    LaunchedEffect(Unit) {
        preloadLibraryEntries(context)
    }

    LaunchedEffect(Unit) {
        val pendingIds = RecentLibraryItems.pendingRomIds(context)
        if (pendingIds.isNotEmpty()) {
            val restored =
                discoverConfiguredRomRecentTiles(context).filter { it.item.id in pendingIds }
            pendingRomImports = (pendingRomImports + restored).distinctBy { it.item.id }
        }
    }

    LaunchedEffect(currentSection, selectedHomePage, returnVersion) {
        if (currentSection == HomeSection.HOME && selectedHomePage == 0 && returningToFirstTile) {
            withFrameNanos {}
            tileFocusers.first().requestFocus()
            returningToFirstTile = false
        }
    }

    LaunchedEffect(
        currentSection,
        selectedHomePage,
        catalogRefresh,
        LauncherCatalogRevision.value,
        returnVersion,
        RomImportPresentation.revision,
        PanelGameSession.item,
    ) {
        pendingRomImports = pendingRomImports.filter {
            isRecentGame(context, it.item) &&
                (it.item.romUri == null || it.item.id in RecentLibraryItems.pendingRomIds(context))
        }
        if (
            activeRomImportId != null && pendingRomImports.none { it.item.id == activeRomImportId }
        ) {
            activeRomImportId = null
            RomImportPresentation.activeId = null
            romImportElapsedMs = 0
        }
        if (currentSection == HomeSection.HOME && selectedHomePage == 0) {
            val loaded = withContext(Dispatchers.IO) { loadHomeRecentTiles(context) }
            val activeTile = pendingRomImports.firstOrNull { it.item.id == activeRomImportId }
            recentTiles =
                (listOfNotNull(activeTile) +
                        loaded.filterNot { it.item.id == activeTile?.item?.id })
                    .take(SLOT_COUNT)
            cachedHomeRecentTiles = recentTiles
        }
        if (currentSection == HomeSection.HOME && selectedHomePage == 0) {
            withFrameNanos {}
            if (focusZone == FocusZone.DOCK && selectedDock in dockFocusers.indices)
                dockFocusers[selectedDock].requestFocus()
            else tileFocusers[selectedTile.coerceIn(0, tileFocusers.lastIndex)].requestFocus()
        }
    }

    val romSettings =
        rememberRomLibrarySettings(
            onSaved = {
                homeScope.launch {
                    val queuedIds =
                        pendingRomImports.mapTo(mutableSetOf()) {
                            it.item.id
                        }
                    queuedIds += RecentLibraryItems.importedRomIds(context)
                    activeRomImportId?.let(queuedIds::add)
                    val newRoms =
                        discoverConfiguredRomRecentTiles(context).filter {
                            it.item.id !in queuedIds
                        }
                    if (newRoms.isNotEmpty()) {
                        val newIds =
                            newRoms.mapTo(mutableSetOf()) {
                                it.item.id
                            }
                        RecentLibraryItems.markRomImportsPending(
                            context,
                            newIds,
                        )
                        recentTiles = recentTiles.filterNot {
                            it.item.id in newIds
                        }
                        pendingRomImports = pendingRomImports + newRoms
                    }
                }
            }
        )
    LaunchedEffect(
        pendingRomImports,
        currentSection,
        selectedHomePage,
        nativeGameSetup.holdsNativeArrivals,
        nativeInventoryReady,
        romSettings.holdsArrivals,
        nativeGameSetup.stage,
    ) {
        if (romSettings.holdsArrivals || nativeGameSetup.stage !in setOf(NativeGameSetupStage.WAITING, NativeGameSetupStage.DONE) || currentSection != HomeSection.HOME || pendingRomImports.isEmpty()) {
            return@LaunchedEffect
        }
        val nextRom =
            pendingRomImports.firstOrNull {
                (nativeInventoryReady && !nativeGameSetup.holdsNativeArrivals) || it.item.packageName == null
            } ?: return@LaunchedEffect
        if (activeRomImportId != nextRom.item.id) {
            activeRomImportId = nextRom.item.id
            RomImportPresentation.activeId = nextRom.item.id
            RomImportPresentation.progress = 0f
            romImportElapsedMs = 0
            recentTiles =
                (listOf(nextRom) + recentTiles.filterNot { it.item.id == nextRom.item.id }).take(
                    SLOT_COUNT
                )
            selectedTile = 0
            carouselRailState.floatValue = 0f
            focusZone = FocusZone.CAROUSEL
            if (selectedHomePage == 0) tileFocusers.first().requestFocus()
        }
        while (romImportElapsedMs < 5_000) {
            val tickStarted = android.os.SystemClock.elapsedRealtime()
            delay(40.milliseconds)
            romImportElapsedMs =
                (romImportElapsedMs +
                        (android.os.SystemClock.elapsedRealtime() - tickStarted).toInt())
                    .coerceAtMost(5_000)
            RomImportPresentation.progress = romImportElapsedMs / 5_000f
        }
        RecentLibraryItems.record(context, nextRom.item)
        RecentLibraryItems.markRomImported(context, nextRom.item.id)
        pendingRomImports = pendingRomImports.filterNot { it.item.id == nextRom.item.id }
        activeRomImportId = null
        RomImportPresentation.activeId = null
        romImportElapsedMs = 0
    }

    BackHandler(enabled = !gamePageOpen && launchRequest == null) {
        if (currentSection == HomeSection.PROFILE) closeProfile()
        else if (currentSection != HomeSection.HOME) returnToFirstHomeTile()
    }

    val backdropInk: ((androidx.compose.ui.geometry.Rect) -> Color)? =
        remember(
            contrastMap,
            viewportSize,
            backdropColor,
            temporaryOpacity,
            currentSection,
            selectedHomePage,
        ) {
            contrastMap
                ?.takeIf { currentSection == HomeSection.HOME && selectedHomePage == 0 }
                ?.let { map ->
                    { bounds ->
                        wallpaperForeground(
                            map,
                            viewportSize.width,
                            viewportSize.height,
                            bounds,
                            backdropColor,
                            temporaryOpacity == 1f,
                        )
                    }
                }
        }
    CompositionLocalProvider(
        LocalLauncherOutlineColor provides outlineColor,
        LocalLauncherBackdropInk provides backdropInk,
        LocalTemporaryLauncherOpacity provides temporaryOpacity,
        LocalGameLaunch provides
            { request ->
                if (launchRequest == null) {
                    LauncherAudio.play(context, LauncherSound.GAME)
                    LauncherAudio.beginGameLaunchAudio()
                    launchRequest = request
                }
            },
    ) {
        romSettings.dialogs()
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .focusRequester(homeInputFocusRequester)
                    .controllerKeyInput { event ->
                        if (launchRequest != null) {
                            if (
                                event.type == KeyEventType.KeyDown &&
                                    event.key in setOf(Key.Back, Key.Escape, Key.ButtonB)
                            ) {
                                finishGameLaunch()
                                LauncherAudio.play(context, LauncherSound.BACK)
                            }
                            true
                        } else if (currentSection == HomeSection.PROFILE) {
                            if (
                                event.type == KeyEventType.KeyDown &&
                                    event.key in setOf(Key.Back, Key.Escape, Key.ButtonB)
                            )
                                closeProfile()
                            true
                        } else if (showCloseGame && event.key == Key.ButtonY) {
                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                                LauncherAudio.confirmAction(context, ::openGameRecents)
                            }
                            true
                        } else if (gamePageOpen) {
                            false
                        } else if (
                            event.key in setOf(Key.ButtonA, Key.Enter, Key.DirectionCenter) &&
                                currentSection == HomeSection.HOME &&
                                selectedHomePage == 0 &&
                                focusZone == FocusZone.DOCK &&
                                selectedDock == 7
                        ) {
                            sleepPress.handleKey(event.nativeKeyEvent)
                        } else if (event.type != KeyEventType.KeyDown) {
                            false
                        } else if (
                            currentSection == HomeSection.HOME &&
                                selectedHomePage == 0 &&
                                event.key == Key.ButtonSelect
                        ) {
                            true
                        } else if (
                            currentSection == HomeSection.HOME && event.key == Key.ButtonL1
                        ) {
                            selectHomePage(0, LauncherSound.SHOULDER)
                            true
                        } else if (
                            currentSection == HomeSection.HOME && event.key == Key.ButtonR1
                        ) {
                            selectedHomePage = 1
                            true
                        } else if (
                            currentSection == HomeSection.SETTINGS &&
                                event.key in setOf(Key.Back, Key.Escape, Key.ButtonB)
                        ) {
                            false
                        } else if (
                            (currentSection == HomeSection.APPLICATIONS ||
                                currentSection == HomeSection.SETTINGS ||
                                (currentSection == HomeSection.HOME && selectedHomePage == 1)) &&
                                event.key != Key.Back &&
                                event.key != Key.Escape &&
                                event.key != Key.ButtonB
                        ) {
                            false
                        } else if (event.type != KeyEventType.KeyDown) {
                            false
                        } else {
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    if (focusZone == FocusZone.CAROUSEL) {
                                        activity?.controllerNavigation?.markCarouselStep()
                                        focusTile(selectedTile - 1)
                                    } else {
                                        focusDock((if (selectedDock < 0) 0 else selectedDock) - 1)
                                    }
                                    true
                                }

                                Key.DirectionRight -> {
                                    if (focusZone == FocusZone.CAROUSEL) {
                                        activity?.controllerNavigation?.markCarouselStep()
                                        focusTile(selectedTile + 1)
                                    } else {
                                        focusDock((if (selectedDock < 0) 0 else selectedDock) + 1)
                                    }
                                    true
                                }

                                Key.DirectionDown -> {
                                    if (focusZone == FocusZone.CAROUSEL) {
                                        val center =
                                            (159f + selectedTile * 406f + 192f -
                                                carouselRailState.floatValue) *
                                                designScale *
                                                density.density
                                        val target =
                                            dockCenters.minByOrNull { abs(it.value - center) }?.key
                                                ?: 0
                                        focusDock(target)
                                        true
                                    } else {
                                        true
                                    }
                                }

                                Key.DirectionUp -> {
                                    if (focusZone == FocusZone.DOCK) {
                                        val current = if (selectedDock < 0) 0 else selectedDock

                                        val center = dockCenters[current] ?: 0f
                                        val scale = designScale * density.density
                                        val target =
                                            (0 until SLOT_COUNT)
                                                .filter {
                                                    val x =
                                                        (159f + it * 406f + 192f -
                                                            carouselRailState.floatValue) * scale
                                                    x in 0f..screenWidthPx
                                                }
                                                .minByOrNull {
                                                    abs(
                                                        (159f + it * 406f + 192f -
                                                            carouselRailState.floatValue) * scale -
                                                            center
                                                    )
                                                } ?: selectedTile
                                        focusTile(target)
                                        true
                                    } else {
                                        true
                                    }
                                }

                                Key.ButtonX -> {
                                    if (focusZone != FocusZone.CAROUSEL)
                                        return@controllerKeyInput false
                                    recentTiles.getOrNull(selectedTile)?.let { tile ->
                                        LauncherAudio.play(
                                            context,
                                            LauncherSound.WINDOW,
                                            fallback = LauncherSound.CONFIRM,
                                        )
                                        selectedDetails =
                                            LauncherItemDetails(
                                                id = tile.item.id,
                                                title =
                                                    LauncherItemMetadata.title(
                                                        context,
                                                        tile.item.id,
                                                        tile.item.title,
                                                    ),
                                                packageName = tile.item.packageName,
                                                uri = tile.item.romUri,
                                                emulatorPackage = tile.item.emulatorPackage,
                                                vitaTitleId = tile.item.vitaTitleId,
                                                icon = tile.icon,
                                            )
                                        true
                                    } ?: false
                                }

                                Key.Enter,
                                Key.DirectionCenter,
                                Key.ButtonA -> {
                                    if (focusZone == FocusZone.DOCK && selectedDock >= 0) {
                                        openDockItem(selectedDock)
                                        true
                                    } else {
                                        recentTiles.getOrNull(selectedTile)?.let { tile ->
                                            launchAndPromoteRecent(tile)
                                            true
                                        } ?: false
                                    }
                                }

                                Key.Back,
                                Key.Escape,
                                Key.ButtonB -> {
                                    if (currentSection == HomeSection.SETTINGS) {
                                        false
                                    } else if (currentSection != HomeSection.HOME) {
                                        returnToFirstHomeTile()
                                        true
                                    } else if (selectedHomePage == 1) {
                                        if (currentPageHints.hints.any { it.first == "B" })
                                            currentPageHints.onHintClick("B")
                                        true
                                    } else {
                                        false
                                    }
                                }

                                else -> false
                            }
                        }
                    }
                    .controllerEntryFocus()
        ) {
            HomeWallpaper(
                wallpaperBitmap = wallpaperBitmap,
                wallpaperVideo = wallpaperVideo,
                temporaryOpacity = temporaryOpacity,
                scale = designScale,
                currentSection = currentSection,
                selectedHomePage = selectedHomePage,
                hasBackdrop = hasBackdrop,
            )

            Box(Modifier.fillMaxSize().alpha(temporaryOpacity)) {
                Column(modifier = Modifier.fillMaxSize()) {

                    // Carrusel superior: exactamente 12 espacios vacíos
                    // Área superior
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (currentSection == HomeSection.HOME && !gamePageOpen) {
                            Row(
                                modifier =
                                    Modifier.align(Alignment.TopStart)
                                        .padding(
                                            start = (54 * designScale).dp,
                                            top = (44 * designScale).dp,
                                        )
                                        .zIndex(2f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy((14 * designScale).dp),
                            ) {
                                HomeProfileButton(
                                    profileImage,
                                    outlineColor,
                                    designScale,
                                    ::openProfile,
                                )

                                Spacer(Modifier.width((26 * designScale).dp))
                                HomePageSelector(selectedHomePage, designScale) {
                                    selectHomePage(it)
                                }
                            }
                        }
                        LauncherTransition(
                            currentSection to selectedHomePage,
                            Modifier.fillMaxSize(),
                            softPage = true,
                            resetKey = externalReturnPresentation,
                        ) { route ->
                            Box(Modifier.fillMaxSize()) {
                                HomeStatusBar(
                                    route.first,
                                    route.second,
                                    gamePageOpen,
                                    hasBackdrop,
                                    designScale,
                                    Modifier.align(Alignment.TopEnd),
                                )
                            }
                        }
                        LauncherTransition(
                            currentSection to selectedHomePage,
                            Modifier.fillMaxSize(),
                            softPage = true,
                            resetKey = externalReturnPresentation,
                        ) { route ->
                            CompositionLocalProvider(
                                LocalPageControllerHints provides
                                    pageHintStates.getOrPut(route) { PageControllerHintState() }
                            ) {
                                when (route.first) {
                                    HomeSection.HOME -> {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            if (route.second == 0) {
                                                OriginalHomeCarousel(
                                                    tiles = recentTiles,
                                                    profileImage = profileImage,
                                                    selected = selectedTile,
                                                    showSelection = focusZone == FocusZone.CAROUSEL,
                                                    importingId = activeRomImportId,
                                                    progress = romImportElapsedMs / 5_000f,
                                                    reloadToken = artworkReload,
                                                    resetToken = returnVersion,
                                                    railState = carouselRailState,
                                                    bounce = carouselBounce,
                                                    titleColor =
                                                        if (hasBackdrop) Color.White
                                                        else if (isMonochromeAccent(outlineColor))
                                                            readableAccent(
                                                                outlineColor,
                                                                MaterialTheme.colorScheme
                                                                    .background,
                                                            )
                                                        else outlineColor,
                                                    modifier = Modifier.fillMaxSize().zIndex(-1f),
                                                    onSelect = {
                                                        if (
                                                            focusZone != FocusZone.CAROUSEL ||
                                                                selectedTile != it
                                                        )
                                                            LauncherAudio.play(
                                                                context,
                                                                LauncherSound.NAVIGATION,
                                                            )
                                                        focusTile(it)
                                                    },
                                                )
                                                repeat(SLOT_COUNT) { index ->
                                                    Box(
                                                        Modifier.size(1.dp)
                                                            .controllerState(
                                                                "home-slot-$index",
                                                                selectedTile == index &&
                                                                    focusZone == FocusZone.CAROUSEL,
                                                            )
                                                            .focusRequester(tileFocusers[index])
                                                            .onFocusChanged {
                                                                if (
                                                                    it.isFocused &&
                                                                        (!returningToFirstTile ||
                                                                            index == 0)
                                                                ) {
                                                                    selectedTile = index
                                                                    focusZone = FocusZone.CAROUSEL
                                                                }
                                                            }
                                                            .focusable()
                                                    )
                                                }
                                            } else {
                                                Biblioteca(
                                                    profileImage = profileImage,
                                                    onGamePageChanged = {
                                                        gamePageOpen =
                                                            it &&
                                                                currentSection ==
                                                                    HomeSection.HOME &&
                                                                selectedHomePage == 1
                                                    },
                                                    active =
                                                        currentSection == HomeSection.HOME &&
                                                            selectedHomePage == 1,
                                                )
                                            }
                                        }
                                    }

                                    HomeSection.PROFILE -> ProfileScreen()
                                    HomeSection.NEWS -> NewsScreen(::returnToFirstHomeTile)
                                    HomeSection.ALBUM -> AlbumScreen(::returnToFirstHomeTile)
                                    HomeSection.FRIENDS -> FriendsScreen(::returnToFirstHomeTile)

                                    HomeSection.APPLICATIONS -> {
                                        ApplicationsScreen(
                                            onBack = ::returnToFirstHomeTile,
                                            active = currentSection == HomeSection.APPLICATIONS,
                                        )
                                    }

                                    HomeSection.SETTINGS -> {
                                        SettingsScreen(
                                            showChrome = false,
                                            themeMode = themeMode,
                                            onThemeModeChange = onThemeModeChange,
                                            outlineColor = outlineColor,
                                            onOutlineColorChange = onOutlineColorChange,
                                            hasWallpaper = wallpaperUri != null,
                                            useGameHeroes = useGameHeroes,
                                            onUseGameHeroesChange = { enabled ->
                                                useGameHeroes = enabled
                                                preferences.edit {
                                                    putBoolean("wallpaper_game_heroes", enabled)
                                                }
                                            },
                                            hasProfileImage = profileImageUri != null,
                                            onPickProfileImage = {
                                                profileImagePicker.launch(arrayOf("image/*"))
                                            },
                                            onRemoveProfileImage = {
                                                profileImageUri?.let { rawUri ->
                                                    if (rawUri != wallpaperUri)
                                                        runCatching {
                                                            context.contentResolver
                                                                .releasePersistableUriPermission(
                                                                    rawUri.toUri(),
                                                                    Intent
                                                                        .FLAG_GRANT_READ_URI_PERMISSION,
                                                                )
                                                        }
                                                }
                                                profileImageUri = null
                                                preferences.edit { remove("profile_image_uri") }
                                            },
                                            temporaryTransparencyEnabled =
                                                temporaryTransparencyEnabled,
                                            onTemporaryTransparencyChange = { enabled ->
                                                temporaryTransparencyEnabled = enabled
                                                preferences.edit {
                                                    putBoolean(TEMPORARY_TRANSPARENCY_KEY, enabled)
                                                }
                                            },
                                            onPickWallpaper = {
                                                wallpaperPicker.launch(
                                                    arrayOf("image/*", "video/*")
                                                )
                                            },
                                            onRemoveWallpaper = {
                                                wallpaperUri?.let { rawUri ->
                                                    if (rawUri != profileImageUri)
                                                        runCatching {
                                                            context.contentResolver
                                                                .releasePersistableUriPermission(
                                                                    rawUri.toUri(),
                                                                    Intent
                                                                        .FLAG_GRANT_READ_URI_PERMISSION,
                                                                )
                                                        }
                                                }
                                                wallpaperUri = null
                                                wallpaperIsVideo = false
                                                preferences.edit {
                                                    remove("wallpaper_uri")
                                                    remove("wallpaper_is_video")
                                                }
                                            },
                                            onBack = ::returnToFirstHomeTile,
                                            onRomsSaved = {},
                                            sharedRomSettings = romSettings,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                HomeDock(
                    currentSection,
                    selectedHomePage,
                    designScale,
                    { homeContentOpacity.value },
                    focusZone,
                    selectedDock,
                    dockFocusers,
                    returningToFirstTile,
                    sleepPress,
                    dockCenters,
                    onCenter = { index, center -> dockCenters = dockCenters + (index to center) },
                    onFocused = { index ->
                        selectedDock = index
                        focusZone = FocusZone.DOCK
                    },
                    focusDock = ::focusDock,
                    openDockItem = ::openDockItem,
                )

                if (showSleepPowerMenu) SleepPowerMenu { showSleepPowerMenu = false }
                val openControlPanel = LocalOpenControlPanel.current
                if (!gamePageOpen)
                    DesignDeviceMark(
                        Modifier.align(Alignment.BottomStart).pointerInput(openControlPanel) {
                            detectTapGestures(onLongPress = { openControlPanel() })
                        }
                    )
                Row(Modifier.align(Alignment.BottomEnd).padding(16.dp).offset(y = (8 * designScale).dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((14 * designScale).dp)) {
                    if (showCloseGame) {
                        ControllerHints(listOf("Y" to "Cerrar juego")) { openGameRecents() }
                    }
                    ControllerHints(
                        hints =
                            when {
                                gamePageOpen -> emptyList()
                                currentSection == HomeSection.PROFILE -> listOf("B" to "Atrás")
                                currentSection == HomeSection.HOME && selectedHomePage == 0 ->
                                    buildList {
                                        add("≡" to "Opciones")
                                        add(
                                            "A" to
                                                if (focusZone == FocusZone.DOCK) "Abrir"
                                                else "Jugar"
                                        )
                                    }
                                currentSection == HomeSection.HOME -> currentPageHints.hints
                                currentSection == HomeSection.APPLICATIONS -> currentPageHints.hints
                                else -> currentPageHints.hints
                            },
                        onHintClick = { button ->
                            if (currentSection == HomeSection.PROFILE) {
                                if (button == "B") closeProfile()
                            } else if (currentSection != HomeSection.HOME || selectedHomePage != 0)
                                currentPageHints.onHintClick(button)
                            else
                                when (button) {
                                    "B" ->
                                        if (currentSection != HomeSection.HOME) {
                                            returnToFirstHomeTile()
                                        }
                                    "A" ->
                                        if (
                                            currentSection == HomeSection.HOME &&
                                                selectedHomePage == 0
                                        ) {
                                            if (
                                                focusZone == FocusZone.DOCK &&
                                                    selectedDock in dockItems.indices
                                            )
                                                openDockItem(selectedDock)
                                            else
                                                recentTiles
                                                    .getOrNull(selectedTile)
                                                    ?.let(::launchAndPromoteRecent)
                                        }
                                    "X" ->
                                        if (
                                            currentSection == HomeSection.HOME &&
                                                selectedHomePage == 0 &&
                                                focusZone == FocusZone.CAROUSEL
                                        ) {
                                            recentTiles.getOrNull(selectedTile)?.let { tile ->
                                                LauncherAudio.play(
                                                    context,
                                                    LauncherSound.WINDOW,
                                                    fallback = LauncherSound.CONFIRM,
                                                )
                                                selectedDetails =
                                                    LauncherItemDetails(
                                                        id = tile.item.id,
                                                        title =
                                                            LauncherItemMetadata.title(
                                                                context,
                                                                tile.item.id,
                                                                tile.item.title,
                                                            ),
                                                        packageName = tile.item.packageName,
                                                        uri = tile.item.romUri,
                                                        emulatorPackage = tile.item.emulatorPackage,
                                                        vitaTitleId = tile.item.vitaTitleId,
                                                        icon = tile.icon,
                                                    )
                                            }
                                        }
                                }
                        },
                    )
                }
                if (showControls) ControlsWindow { showControls = false }
                selectedDetails?.let { details ->
                    LauncherItemDetailsWindow(
                        item = details,
                        playWindowSound = false,
                        onDismiss = { selectedDetails = null },
                        onMetadataChanged = {
                            val cover =
                                LauncherItemMetadata.cachedArtwork(
                                    LauncherItemMetadata.artworkUri(context, details.id)
                                )
                            if (cover != null) {
                                recentTiles = recentTiles.map {
                                    if (it.item.id == details.id)
                                        it.copy(
                                            icon = cover,
                                            artworkUri =
                                                LauncherItemMetadata.artworkUri(
                                                    context,
                                                    details.id,
                                                ),
                                        )
                                    else it
                                }
                                cachedHomeRecentTiles = recentTiles
                            }
                            artworkReload++
                        },
                        onCatalogChanged = {
                            invalidateLauncherCatalogCaches()
                            catalogRefresh++
                        },
                    )
                }
                NativeGameSetupWindow(
                    nativeGameSetup,
                    catalogRevision = catalogRefresh,
                    onInventoryReady = {
                        nativeInventoryReady = true
                        enqueueGameArrivals(
                            discoverGamePackageArrivals(context) +
                                discoverGameShortcutArrivals(context)
                        )
                    },
                    ready = nativeHomeReady,
                    onCompleted = { arrivals ->
                        val ids = arrivals.mapTo(mutableSetOf()) { it.item.id }
                        pendingRomImports = pendingRomImports.filterNot { it.item.id in ids }
                        enqueueGameArrivals(arrivals)
                    },
                    onCatalogChanged = {
                        invalidateLauncherCatalogCaches()
                        catalogRefresh++
                    },
                )
                launchRequest?.let { request ->
                    GameLaunchTransition(
                        request,
                        onFinished = ::finishGameLaunch,
                        Modifier.zIndex(20f),
                    )
                }
            }
        }
    }
}

// BLOQUE: MARCADORES INFERIORES — POSICIÓN, TARJETAS, ICONOS Y NOMBRE
@Composable
private fun androidx.compose.foundation.layout.BoxScope.HomeDock(
    currentSection: HomeSection,
    selectedHomePage: Int,
    designScale: Float,
    opacity: () -> Float,
    focusZone: FocusZone,
    selectedDock: Int,
    dockFocusers: List<FocusRequester>,
    returningToFirstTile: Boolean,
    sleepPress: SleepButtonPress,
    dockCenters: Map<Int, Float>,
    onCenter: (Int, Float) -> Unit,
    onFocused: (Int) -> Unit,
    focusDock: (Int) -> Unit,
    openDockItem: (Int) -> Unit,
) {
    if (currentSection == HomeSection.HOME && selectedHomePage == 0) {
        val feed by PanelNotifications.feed.collectAsState()
        val prefs = LocalContext.current.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
        val store = prefs.getString("store_package", null)
        val storeNotice = feed.orEmpty().any { it.packageName == store && !isPanelMessage(it.notification) }
        val appNotice = feed.orEmpty().any { it.packageName != store && !isPanelMessage(it.notification) }
        Surface(
            modifier =
                Modifier.align(Alignment.TopCenter)
                    .offset(y = (770f * designScale).dp)
                    .graphicsLayer {
                        alpha = opacity()
                        compositingStrategy =
                            androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                    },
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Row(
                modifier =
                    Modifier.padding(
                        horizontal = (22 * designScale).dp,
                        vertical = (20 * designScale).dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy((40 * designScale).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dockItems.forEachIndexed { index, item ->
                    val selected = focusZone == FocusZone.DOCK && selectedDock == index
                    val scope = rememberCoroutineScope()
                    val touchStart = remember { longArrayOf(0L) }

                    Box(
                        modifier =
                            Modifier.size((98 * designScale).dp)
                                .controllerState("home-dock-$index", selected)
                                .onGloballyPositioned {
                                    val center = it.boundsInRoot().center.x
                                    if (dockCenters[index] != center) onCenter(index, center)
                                }
                                .background(
                                    if (MaterialTheme.colorScheme.background.luminance() < .5f) Color(0xFF312F3F) else Color(0xFFEBF0F3),
                                    CircleShape,
                                )
                                .focusRequester(dockFocusers[index])
                                .onFocusChanged {
                                    if (it.isFocused && !returningToFirstTile) {
                                        onFocused(index)
                                    }
                                }
                                .drawWithContent {
                                    drawContent()
                                    if (selected) {
                                        when (item.icon) {
                                            DockIcon.APPLICATIONS -> drawBicolorDockRing(Color(0xFFA52380), Color(0xFF26A39F))
                                            DockIcon.CONTROLS -> drawBicolorDockRing(Color(0xFFC30B15), item.color)
                                            else -> drawDockOutline(item.color)
                                        }
                                    }
                                }
                                .then(
                                    if (item.icon == DockIcon.SLEEP)
                                        Modifier.pointerInput(sleepPress) {
                                                detectTapGestures(
                                                    onPress = {
                                                        focusDock(index)
                                                        sleepPress.begin()
                                                        val start = android.os.SystemClock.uptimeMillis()
                                                        if (tryAwaitRelease()) {
                                                            delay((80L - (android.os.SystemClock.uptimeMillis() - start)).coerceAtLeast(0))
                                                            sleepPress.end()
                                                        }
                                                        else sleepPress.cancel()
                                                    }
                                                )
                                            }
                                            .focusable()
                                    else
                                        Modifier.pointerInput(index) {
                                            awaitEachGesture {
                                                awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                                touchStart[0] = android.os.SystemClock.uptimeMillis()
                                                focusDock(index)
                                            }
                                        }.launcherClickable(
                                            interactionSource =
                                                remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            val remaining = 80L - (android.os.SystemClock.uptimeMillis() - touchStart[0])
                                            if (remaining > 0) scope.launch { delay(remaining); openDockItem(index) }
                                            else openDockItem(index)
                                        }
                                )
                                .semantics {
                                    contentDescription = item.name
                                    stateDescription =
                                        if (item.active) {
                                            "Disponible"
                                        } else {
                                            "Inactivo"
                                        }
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        DockGlyph(
                            icon = item.icon,
                            modifier = Modifier.size((60 * designScale).dp),
                        )
                        if (item.icon == DockIcon.STORE && storeNotice || item.icon == DockIcon.APPLICATIONS && appNotice)
                            LauncherNoticeDot(Modifier.align(Alignment.TopEnd))
                    }
                }
            }
        }
    }

    if (
        currentSection == HomeSection.HOME &&
            selectedHomePage == 0 &&
            focusZone == FocusZone.DOCK &&
            selectedDock in dockItems.indices
    ) {
        val selectedItem = dockItems[selectedDock]
        dockCenters[selectedDock]?.let { center ->
            Box(
                Modifier.fillMaxWidth().offset(y = (904 * designScale).dp).graphicsLayer {
                    alpha = opacity()
                    compositingStrategy =
                        androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                }
            ) {
                Text(
                    selectedItem.name,
                    color = selectedItem.color,
                    fontSize = (28 * designScale).designSp(),
                    modifier =
                        Modifier.offset { IntOffset(center.toInt(), 0) }
                            .graphicsLayer { translationX = -size.width / 2f },
                )
            }
        }
    }
}

@Composable
private fun DockGlyph(icon: DockIcon, modifier: Modifier = Modifier) {
    val resource =
        when (icon) {
            DockIcon.NEWS -> R.drawable.dock_news
            DockIcon.STORE -> R.drawable.dock_store
            DockIcon.ALBUM -> R.drawable.dock_album
            DockIcon.FRIENDS -> R.drawable.dock_friends
            DockIcon.APPLICATIONS -> R.drawable.dock_applications
            DockIcon.CONTROLS -> R.drawable.dock_controls
            DockIcon.SETTINGS -> R.drawable.dock_settings
            DockIcon.SLEEP -> R.drawable.dock_sleep
        }
    Image(
        painter = androidx.compose.ui.res.painterResource(resource),
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

// BLOQUE: PERFIL EN INICIO — INTERACCIÓN, MEDIDAS, CONTORNO E ICONO
@Composable
private fun HomeProfileButton(
    profileImage: ImageBitmap?,
    outlineColor: Color,
    designScale: Float,
    onOpen: () -> Unit,
) {
    val profileInteraction = remember { MutableInteractionSource() }
    val profilePressed by profileInteraction.collectIsPressedAsState()

    Box(Modifier.size((134 * designScale).dp)) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .launcherAvatarShadow()
                    .drawWithContent {
                        drawContent()
                        if (profilePressed) drawDockOutline(outlineColor)
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .launcherClickable(
                        interactionSource = profileInteraction,
                        indication = null,
                        onClick = onOpen,
                    )
                    .semantics { contentDescription = "Abrir perfil" },
            contentAlignment = Alignment.Center,
        ) {
            val portrait = profileImage
            if (portrait != null) {
                Image(
                    bitmap = portrait,
                    contentDescription = "Foto de perfil",
                    modifier = Modifier.size((110 * designScale).dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            } else {
                ProfileGlyph(
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size((76 * designScale).dp),
                )
            }
        }
        // Start: tamaño y posición propios, junto a la esquina inferior derecha.
        val startSize = (40 * designScale).dp
        val startX = (4 * designScale).dp
        val startY = (4 * designScale).dp
        ControllerButtonGlyph(
            "START",
            Modifier.align(Alignment.BottomEnd).offset(x = startX, y = startY).size(startSize),
        )
    }
}

@Composable
internal fun ProfileGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(24.dp)) {
        val centerX = size.width / 2f
        drawCircle(
            color = tint,
            radius = size.width * 0.15f,
            center = Offset(centerX, size.height * 0.31f),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.18f, size.height * 0.55f),
            size = Size(size.width * 0.64f, size.height * 0.34f),
            cornerRadius = CornerRadius(size.width * 0.22f),
        )
    }
}

// BLOQUE: ESTADOS EN INICIO — POSICIÓN Y MOVIMIENTO DEL CONJUNTO
@Composable
private fun HomeStatusBar(
    currentSection: HomeSection,
    selectedHomePage: Int,
    gamePageOpen: Boolean,
    hasBackdrop: Boolean,
    designScale: Float,
    modifier: Modifier,
) {
    val statusBarOffset = ((if (currentSection == HomeSection.HOME) 0f else -38f) * designScale).dp

    if (!gamePageOpen && currentSection !in setOf(HomeSection.APPLICATIONS, HomeSection.SETTINGS)) {
        DesignStatusBar(
            modifier
                .offset { androidx.compose.ui.unit.IntOffset(0, statusBarOffset.roundToPx()) }
                .zIndex(4f),
            lightForeground =
                selectedHomePage == 0 && currentSection == HomeSection.HOME && hasBackdrop,
        )
    }
}

// BLOQUE: INDICADOR DE PÁGINAS: CÁPSULAS, TEXTOS E ICONOS
@Composable
private fun HomePageSelector(page: Int, scale: Float, onSelect: (Int) -> Unit) {
    // Medidas del selector en la referencia de 2400 × 1080.
    val capsuleX = (8 * scale).dp
    val capsuleY = (1 * scale).dp
    val whiteWidth = 460
    val whiteHeight = 78
    val inset = (8 * scale).dp
    val homeTabWidth = 202
    val capsuleRadius = (whiteHeight * scale / 2).dp
    val tabHeight = (whiteHeight * scale).dp - inset * 2
    val selectionColor = Color(0xFFE60012)
    val badgeGap = (6 * scale).dp
    val badgeOffset = Modifier.offset(y = (2 * scale).dp)
    val badgeWidth = (57 * scale).dp
    val badgeHeight = (32 * scale).dp
    // El crecimiento se reparte hacia fuera para conservar la posición de la cápsula.
    val badgeExtraWidth = badgeWidth - (44 * scale).dp
    val tabWidths = listOf((homeTabWidth * scale).dp, (whiteWidth * scale).dp - inset * 2 - (homeTabWidth * scale).dp)
    val position by androidx.compose.animation.core.animateFloatAsState(
        if (page == 0) 0f else 1f,
        tween(280, easing = FastOutSlowInEasing),
        label = "page-indicator-position",
    )

    Row(
        modifier = Modifier.offset(x = -badgeExtraWidth),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(badgeGap),
    ) {
        ShoulderBadge("L", badgeOffset.size(badgeWidth, badgeHeight))
        Surface(
            modifier = Modifier.offset(x = capsuleX, y = capsuleY),
            shape = RoundedCornerShape(capsuleRadius),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Row(
                Modifier.drawBehind {
                    val height = (58 * scale).dp.toPx()
                    val margin = (size.height - height) / 2f
                    // Punto medio del espacio visible entre «Inicio» y el icono de Biblioteca.
                    val divider = size.width * (190f / whiteWidth)
                    val left = margin + (divider - margin) * position
                    val right = divider + (size.width - margin - divider) * position
                    val width = right - left
                    drawRoundRect(
                        Brush.horizontalGradient(launcherAccentColors(selectionColor), left, left + width),
                        topLeft = Offset(left, margin),
                        size = Size(width, height),
                        cornerRadius = CornerRadius(height / 2),
                    )
                }.padding(inset)
            ) {
                listOf("Inicio", "Biblioteca").forEachIndexed { index, label ->
                    val selected = page == index
                    val tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                    Box(
                        Modifier.size(tabWidths[index], tabHeight)
                            .controllerState("home-tab-$index", selected)
                            .focusProperties { canFocus = false }
                            .launcherClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                onSelect(index)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // Medidas y estilo del icono y del texto de la pestaña.
                        val homeTextSize = 37
                        val homeTextX = -11
                        val homeTextY = 0
                        val libraryTextSize = 37
                        val libraryTextX = -11
                        val libraryTextY = 0
                        val homeIconWidth = 34
                        val homeIconHeight = 31
                        val homeIconX = -8
                        val homeIconY = 0
                        val libraryIconSize = 31
                        val libraryIconX = -8
                        val libraryIconY = 0
                        val iconTextGap = (12 * scale).dp
                        val labelStyle =
                            MaterialTheme.typography.titleMedium.copy(
                                lineHeight = (44 * scale).designSp(),
                                fontWeight = FontWeight.Bold,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(iconTextGap),
                        ) {
                            if (index == 1) {
                                Image(
                                    painter = painterResource(R.drawable.dock_library),
                                    contentDescription = null,
                                    modifier = Modifier.offset(
                                        x =
                                            (libraryIconX * scale).dp,
                                        y =
                                            (libraryIconY * scale).dp,
                                    )
                                    .size((libraryIconSize * scale).dp)
                                    .graphicsLayer {
                                        scaleX = 1.12f
                                        scaleY = 1.12f
                                    },
                                    colorFilter = if (selected)
                                        androidx.compose.ui.graphics.ColorFilter.tint(Color.White)
                                    else null,
                                )
                            } else {
                                PageTabGlyph(
                                    0,
                                    tint,
                                    selectionColor,
                                    Modifier.offset(
                                        x = (homeIconX * scale).dp,
                                        y = (homeIconY * scale).dp,
                                    ).size((homeIconWidth * scale).dp, (homeIconHeight * scale).dp),
                                )
                            }
                            Text(
                                label,
                                modifier =
                                    Modifier.offset(
                                        x =
                                            ((if (index == 0) homeTextX else libraryTextX) * scale)
                                                .dp,
                                        y =
                                            ((if (index == 0) homeTextY else libraryTextY) * scale)
                                                .dp,
                                    ),
                                style = labelStyle,
                                fontSize =
                                    ((if (index == 0) homeTextSize else libraryTextSize) * scale)
                                        .designSp(),
                                color = tint,
                            )
                        }
                    }
                }
            }
        }
        ShoulderBadge("R", badgeOffset.offset(x = capsuleX * 2).size(badgeWidth, badgeHeight))
    }
}

@Composable
private fun PageTabGlyph(page: Int, tint: Color, red: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (page == 0) {
            drawRoundRect(
                tint,
                size = Size(w * .4f, h),
                cornerRadius = CornerRadius(w * .12f),
                style = Stroke(w * .1f),
            )
            drawCircle(tint, w * .095f, Offset(w * .2f, h * .28f))
            drawRoundRect(tint, Offset(w * .58f, 0f), Size(w * .4f, h), CornerRadius(w * .12f))
            drawCircle(red, w * .095f, Offset(w * .78f, h * .68f))
        }
    }
}

private const val TILE = 384f
private const val PITCH = 406f
private const val FIRST_X = 159f
private const val TOP = 326f

// BLOQUE: CARRUSEL: TARJETAS, NOMBRE E ICONO
@Composable
private fun OriginalHomeCarousel(
    profileImage: ImageBitmap?,
    tiles: List<HomeRecentTile>,
    selected: Int,
    showSelection: Boolean,
    importingId: String?,
    progress: Float,
    reloadToken: Int,
    railState: MutableFloatState,
    bounce: TileBounce<Int>,
    modifier: Modifier = Modifier,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    resetToken: Int = 0,
    onSelect: (Int) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val unit = designUnit() * density.density
    val virtualWidth = LocalWindowInfo.current.containerSize.width / unit
    var railOffset by railState
    var previous by remember { mutableIntStateOf(selected) }
    var lastStepAt by remember(resetToken) { androidx.compose.runtime.mutableLongStateOf(0L) }
    var firstLayout by remember { mutableStateOf(true) }
    var lastResetToken by remember { mutableIntStateOf(resetToken) }
    val maxOffset = homeCarouselMaxOffset(virtualWidth)
    val railScroll = rememberScrollableState { delta ->
        val before = railOffset
        railOffset = (before - delta / unit).coerceIn(0f, maxOffset)
        (before - railOffset) * unit
    }
    LaunchedEffect(resetToken) {
        if (resetToken != lastResetToken) {
            lastResetToken = resetToken
            railScroll.scroll {
                railOffset = 0f
                previous = selected
            }
        }
    }
    LaunchedEffect(selected, virtualWidth) {
        if (firstLayout) {
            firstLayout = false
            previous = selected
            return@LaunchedEffect
        }
        val current = railOffset
        val left = FIRST_X + selected * PITCH - current
        val target =
            when {
                selected == 11 -> maxOffset
                selected > previous -> current + max(0f, left - 1445f)
                selected <= 1 -> 0f
                selected < previous -> current - max(0f, 535f - left)
                else -> current
            }.coerceIn(0f, maxOffset)
        val now = android.os.SystemClock.uptimeMillis()
        val rapid = selected != previous && lastStepAt != 0L && now - lastStepAt <= 140L
        if (selected != previous) lastStepAt = now
        previous = selected
        if (target == current) return@LaunchedEffect
        railScroll.scroll {
            animate(
                current,
                target,
                animationSpec = if (rapid) {
                    val duration = (64f * abs(target - current) / PITCH).toInt().coerceAtLeast(1)
                    tween(duration, easing = androidx.compose.animation.core.LinearEasing)
                } else tween(140, easing = CubicBezierEasing(0.22f, 0.62f, 0.5f, 1f)),
            ) { value, _ ->
                scrollBy((railOffset - value) * unit)
            }
        }
    }
    val outline = LocalLauncherOutlineColor.current
    val accent = outline.toArgb()
    val surface = MaterialTheme.colorScheme.surface.toArgb()
    val foreground = titleColor.toArgb()
    val backdropInk = LocalLauncherBackdropInk.current
    var canvasOrigin by remember { mutableStateOf(Offset.Zero) }
    val label = remember(context) { HomeCarouselLabel(context) }
    val artworkVersion = LauncherItemMetadata.artworkVersion
    val covers =
        remember(tiles, reloadToken, artworkVersion) {
            tiles.map {
                val uri = LauncherItemMetadata.artworkUri(context, it.item.id)
                if (uri == null) it.icon
                else
                    LauncherItemMetadata.cachedArtwork(uri)
                        ?: cachedLibraryArtwork(it.item.id, uri)
                        ?: cachedApplicationArtwork(it.item.id, uri)
                        ?: it.icon.takeIf { _ -> it.artworkUri == uri }
            }
        }
    val coverShaders =
        remember(covers, surface) {
            covers.map { cover ->
                cover
                    ?.asAndroidBitmap()
                    ?.takeUnless { it.isRecycled }
                    ?.let { carouselCoverShader(it, surface) }
            }
        }
    // BLOQUE: ENTRADA DE AGREGADOS — PROFUNDIDAD, FUNDIDO Y ESPACIO EN EL CARRUSEL
    val arrivalDurationMs = 520
    val arrivalInitialScale = 0.78f
    val arrivalDepthY = 26f
    val arrivalProgress = remember { Animatable(1f) }
    val tileIds = tiles.map { it.item.id }
    var previousTileIds by remember { mutableStateOf(tileIds) }
    var previousImportId by remember { mutableStateOf(importingId) }
    var arrivingIds by remember { mutableStateOf(emptySet<String>()) }
    var previousPositions by remember { mutableStateOf(emptyMap<String, Int>()) }
    var emptySlotShift by remember { mutableIntStateOf(0) }
    LaunchedEffect(tileIds, importingId) {
        val arrivals = (tileIds - previousTileIds.toSet()).toMutableSet()
        if (importingId != null && importingId != previousImportId) arrivals += importingId
        val oldPositions = previousTileIds.withIndex().associate { it.value to it.index }
        if (arrivals.isNotEmpty()) arrivalProgress.snapTo(0f)
        previousTileIds = tileIds
        previousImportId = importingId
        if (arrivals.isNotEmpty()) {
            previousPositions = oldPositions
            emptySlotShift = arrivals.count { it !in oldPositions }
            arrivingIds = arrivals
            arrivalProgress.animateTo(1f, tween(arrivalDurationMs, easing = FastOutSlowInEasing))
        } else {
            arrivalProgress.snapTo(1f)
        }
    }
    val pendingArrivals = (tileIds - previousTileIds.toSet()).toMutableSet().apply {
        if (importingId != null && importingId != previousImportId) add(importingId)
    }
    val awaitingArrival = pendingArrivals.isNotEmpty()
    val visibleArrivals = if (awaitingArrival) pendingArrivals else arrivingIds
    val visiblePositions = if (awaitingArrival) previousTileIds.withIndex().associate { it.value to it.index } else previousPositions
    val visibleEmptyShift = if (awaitingArrival) pendingArrivals.count { it !in previousTileIds } else emptySlotShift
    val tileBounds = remember { RectF(0f, TOP, TILE, TOP + TILE) }
    Canvas(
        modifier
            .onGloballyPositioned { canvasOrigin = it.positionInRoot() }
            .pointerInput(unit, tiles) {
                detectTapGestures { tap ->
                    val y = tap.y / unit
                    if (y in TOP..TOP + TILE) {
                        val index = floor((tap.x / unit + railOffset - FIRST_X) / PITCH).toInt()
                        if (index in 0..11) onSelect(index)
                    }
                }
            }
            .scrollable(state = railScroll, orientation = Orientation.Horizontal)
    ) {
        val c = drawContext.canvas.nativeCanvas
        c.withScale(unit, unit) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            repeat(12) { index ->
                val entryId = tiles.getOrNull(index)?.item?.id
                val arriving = entryId != null && entryId in visibleArrivals
                val arrival = if (awaitingArrival) 0f else arrivalProgress.value
                val oldIndex = visiblePositions[entryId]
                val placement =
                    if (entryId == null) -visibleEmptyShift * PITCH * (1f - arrival)
                    else if (!arriving && oldIndex != null) (oldIndex - index) * PITCH * (1f - arrival)
                    else 0f
                val left = FIRST_X + index * PITCH - railOffset + placement
                val dst = RectF(left, TOP, left + TILE, TOP + TILE)
                val radius = 25f
                val artwork = coverShaders.getOrNull(index)
                val tileScale =
                    bounce.scaleFor(index) *
                        if (arriving) arrivalInitialScale + (1f - arrivalInitialScale) * arrival
                        else 1f
                val arrivalLayer =
                    c.saveLayerAlpha(null, if (arriving) (255 * arrival).toInt() else 255)
                c.withTranslation(0f, if (arriving) arrivalDepthY * (1f - arrival) else 0f) {
                    c.withScale(tileScale, tileScale, dst.centerX(), dst.centerY()) {
                        c.withTranslation(left, 0f) {
                            drawLauncherCardShadow(
                                c,
                                tileBounds,
                                radius,
                                1f,
                                surface,
                                artwork = artwork,
                            )
                        }
                        if (artwork == null && tiles.getOrNull(index) != null) {
                            label.drawPlaceholder(c, left, foreground)
                        }
                        val entry = tiles.getOrNull(index)
                        if (entry != null && importingId != null && entry.item.id == importingId) {
                            c.withClip(
                                Path().apply {
                                    addRoundRect(dst, radius, radius, Path.Direction.CW)
                                }
                            ) {
                                fill.color = android.graphics.Color.BLACK
                                c.drawRect(left, TOP + TILE - 58f, left + TILE, TOP + TILE, fill)
                                fill.color = accent
                                c.drawRoundRect(
                                    RectF(
                                        left + 42f,
                                        TOP + TILE - 34f,
                                        left + 42f + (TILE - 84f) * progress.coerceIn(0f, 1f),
                                        TOP + TILE - 24f,
                                    ),
                                    3.5f,
                                    3.5f,
                                    fill,
                                )
                            }
                        }
                        if (entryId != null && entryId == PanelGameSession.item?.id) {
                            val badge = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            val cy = TOP + TILE * .84f
                            val radius = TILE * .102f
                            val cx = left + TILE * .165f
                            val start = cx + radius + TILE * .009f
                            val end = left + TILE * .94f
                            val edge = TILE * .009f
                            badge.color = android.graphics.Color.WHITE
                            c.drawCircle(cx, cy, radius, badge)
                            c.drawRoundRect(start, cy-radius, end, cy+radius, radius, radius, badge)
                            badge.color = android.graphics.Color.BLACK
                            val inner = radius - edge
                            c.drawRoundRect(start+edge, cy-inner, end-edge, cy+inner, inner, inner, badge)
                            val avatar = profileImage?.asAndroidBitmap()
                            if (avatar != null) {
                                val scale = 2 * inner / minOf(avatar.width, avatar.height)
                                badge.shader = android.graphics.BitmapShader(avatar, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply {
                                    setLocalMatrix(android.graphics.Matrix().apply {
                                        setScale(scale, scale)
                                        postTranslate(cx-avatar.width*scale/2, cy-avatar.height*scale/2)
                                    })
                                }
                            } else badge.color = android.graphics.Color.rgb(46, 66, 114)
                            c.drawCircle(cx, cy, inner, badge)
                            badge.shader = null
                            badge.color = android.graphics.Color.WHITE
                            if (avatar == null) {
                                c.drawCircle(cx, cy-inner*.32f, inner*.28f, badge)
                                c.drawRoundRect(cx-inner*.57f, cy+inner*.08f, cx+inner*.57f, cy+inner*.61f, inner*.25f, inner*.25f, badge)
                            }
                            badge.textSize = TILE * .084f
                            badge.textAlign = Paint.Align.CENTER
                            c.drawText("En juego", (start+end)/2, cy-(badge.ascent()+badge.descent())/2, badge)
                        }
                        if (showSelection && index == selected) {
                            fill.style = Paint.Style.STROKE
                            val stroke = LauncherFocusStroke.toPx() / unit
                            val outset = LauncherFocusGap.toPx() / unit + stroke / 2
                            val frame = RectF(left - outset, TOP - outset, left + TILE + outset, TOP + TILE + outset)
                            fill.color = outline.toArgb()
                            fill.strokeWidth = stroke
                            val shaderPaint = androidx.compose.ui.graphics.Paint()
                            movingOutlineBrush(outline, Offset(frame.left, frame.top), Size(frame.width(), frame.height()))
                                .applyTo(Size(frame.width(), frame.height()), shaderPaint, 1f)
                            fill.shader = shaderPaint.asFrameworkPaint().shader
                            if (fill.shader != null) fill.color = android.graphics.Color.WHITE
                            c.drawRoundRect(frame, radius + outset, radius + outset, fill)
                            fill.shader = null
                            fill.style = Paint.Style.FILL
                        }
                    }
                }
                c.restoreToCount(arrivalLayer)
            }
            val entry = tiles.getOrNull(selected)
            val selectedLeft = FIRST_X + selected * PITCH - railOffset
            if (
                showSelection &&
                    entry != null &&
                    selectedLeft + TILE > 0f &&
                    selectedLeft < virtualWidth
            ) {
                val title = LauncherItemMetadata.title(context, entry.item.id, entry.item.title)
                label.draw(
                    c,
                    title,
                    selected,
                    virtualWidth,
                    railOffset,
                    maxOffset,
                    unit,
                    canvasOrigin,
                    backdropInk,
                    foreground,
                )
            }
        }
    }
}

// BLOQUE: NOMBRE E ICONO DEL CARRUSEL — MEDIDAS Y DIBUJO
private class HomeCarouselLabel(context: Context) {
    private val titleSize = 35f
    private val titleX = 37f
    private val titleBaselineY = 291f
    private val cardWidth = 29f
    private val cardHeight = 36f
    private val cardCenterX = 10.4f
    private val cardCenterY = 278f
    private val titleGroupLeadingWidth = 28f
    private val cardDrawable =
        androidx.core.content.ContextCompat.getDrawable(context, R.drawable.game_card)!!
    private val text =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ResourcesCompat.getFont(context, R.font.dm_sans_regular)
            textSize = titleSize
        }

    fun drawPlaceholder(canvas: AndroidCanvas, left: Float, foreground: Int) {
        text.color = foreground
        canvas.drawText("ROM", left + TILE / 2 - text.measureText("ROM") / 2, TOP + TILE / 2, text)
    }

    fun draw(
        canvas: AndroidCanvas,
        title: String,
        selected: Int,
        virtualWidth: Float,
        railOffset: Float,
        maxOffset: Float,
        unit: Float,
        canvasOrigin: Offset,
        backdropInk: ((androidx.compose.ui.geometry.Rect) -> Color)?,
        foreground: Int,
    ) {
        val groupW = titleGroupLeadingWidth + text.measureText(title)
        val scrollingLeft =
            homeCarouselTitleLeft(selected, virtualWidth, groupW, railOffset, maxOffset)
        // Keep the text and vector on the same pixel grid as the carousel moves.
        val groupLeft =
            (kotlin.math.round(canvasOrigin.x + scrollingLeft * unit) - canvasOrigin.x) / unit
        fun inkAt(leftPx: Float, topPx: Float, widthPx: Float, heightPx: Float): Int =
            backdropInk
                ?.invoke(
                    androidx.compose.ui.geometry.Rect(
                        canvasOrigin.x + leftPx * unit,
                        canvasOrigin.y + topPx * unit,
                        canvasOrigin.x + (leftPx + widthPx) * unit,
                        canvasOrigin.y + (topPx + heightPx) * unit,
                    )
                )
                ?.toArgb() ?: foreground
        val titleLeft = groupLeft + titleX
        drawGameCardVector(
            canvas,
            groupLeft + cardCenterX,
            cardCenterY,
            cardWidth,
            cardHeight,
            cardDrawable,
        )
        text.color = inkAt(titleLeft, titleBaselineY - 37f, text.measureText(title), 46f)
        canvas.drawText(title, titleLeft, titleBaselineY, text)
    }
}

private fun carouselCoverShader(bitmap: android.graphics.Bitmap, surface: Int): Shader {
    val scale = min(TILE / bitmap.width, TILE / bitmap.height)
    val left = (TILE - bitmap.width * scale) / 2f
    val top = (TILE - bitmap.height * scale) / 2f
    val needsPadding = bitmap.width != bitmap.height
    val decalSupported = android.os.Build.VERSION.SDK_INT >= 31
    if (needsPadding && !decalSupported) {
        val padded = createBitmap(TILE.toInt(), TILE.toInt())
        AndroidCanvas(padded).apply {
            drawColor(surface)
            drawBitmap(
                bitmap,
                null,
                RectF(left, top, TILE - left, TILE - top),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
        }
        return BitmapShader(padded, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setTranslate(0f, TOP) })
        }
    }
    val mode = if (needsPadding && decalSupported) Shader.TileMode.DECAL else Shader.TileMode.CLAMP
    val art =
        BitmapShader(bitmap, mode, mode).apply {
            setLocalMatrix(
                Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(left, TOP + top)
                }
            )
        }
    if (!needsPadding && !bitmap.hasAlpha()) return art
    val base = LinearGradient(0f, 0f, 0f, 1f, surface, surface, Shader.TileMode.CLAMP)
    return ComposeShader(base, art, PorterDuff.Mode.SRC_OVER)
}

internal fun homeCarouselMaxOffset(viewportWidth: Float): Float =
    max(0f, 2 * FIRST_X + 11 * PITCH + TILE - viewportWidth)

internal fun homeCarouselTitleLeft(
    selected: Int,
    viewportWidth: Float,
    groupWidth: Float,
    offset: Float,
    maxOffset: Float,
): Float {
    val firstTitleLeft = max(65f, FIRST_X + TILE / 2 - groupWidth / 2)
    return when (selected) {
        0 -> firstTitleLeft - offset
        11 -> viewportWidth - firstTitleLeft - groupWidth + (maxOffset - offset)
        else -> FIRST_X + selected * PITCH - offset + TILE / 2 - groupWidth / 2
    }
}

// BLOQUE: FONDO DE INICIO — MEDIDAS, VÍDEO, IMAGEN Y FUNDIDO
// Manual wallpaper controls in the 2400 x 1080 design coordinate space.
// CENTER moves the blend vertically; HALF_WIDTH changes its softness/height.
// The upper image area ends exactly where the launcher background becomes fully opaque.
private const val HOME_WALLPAPER_FADE_CENTER = (TOP + TILE / 2f + 14f) / 1080f
private const val HOME_WALLPAPER_FADE_HALF_WIDTH = 248f / 1080f
private const val HOME_WALLPAPER_FADE_START =
    HOME_WALLPAPER_FADE_CENTER - HOME_WALLPAPER_FADE_HALF_WIDTH
private const val HOME_WALLPAPER_FADE_END =
    HOME_WALLPAPER_FADE_CENTER + HOME_WALLPAPER_FADE_HALF_WIDTH

@Composable
private fun HomeWallpaper(
    wallpaperBitmap: ImageBitmap?,
    wallpaperVideo: String?,
    temporaryOpacity: Float,
    scale: Float,
    currentSection: HomeSection,
    selectedHomePage: Int,
    hasBackdrop: Boolean,
) {
    val opacity by
        androidx.compose.animation.core.animateFloatAsState(
            if (
                temporaryOpacity < 1f ||
                    (currentSection == HomeSection.HOME && selectedHomePage == 0)
            )
                1f
            else 0f,
            tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            label = "section-backdrop",
        )
    val showVideo = opacity > 0f || currentSection == HomeSection.HOME && selectedHomePage == 0
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            alpha = opacity
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
        }
    ) {
        val wallpaperHeight = (HOME_WALLPAPER_FADE_END * 1080f * scale).dp
        if (wallpaperVideo != null && showVideo) {
            val transparent = temporaryOpacity < 1f
            VideoWallpaper(
                wallpaperVideo,
                alignTop = !transparent,
                modifier =
                    if (transparent) Modifier.fillMaxSize()
                    else Modifier.fillMaxWidth().height(wallpaperHeight),
            )
        }
        wallpaperBitmap?.let { bitmap ->
            if (temporaryOpacity < 1f) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                // Scale to the available width: wide wallpapers retain their framing, while taller
                // images enlarge and crop below the upper area instead of stretching their side
                // pixels.
                val fittedPaint =
                    remember(bitmap) {
                        Paint(
                                Paint.ANTI_ALIAS_FLAG or
                                    Paint.FILTER_BITMAP_FLAG or
                                    Paint.DITHER_FLAG
                            )
                            .apply {
                                shader =
                                    BitmapShader(
                                        bitmap.asAndroidBitmap(),
                                        Shader.TileMode.CLAMP,
                                        Shader.TileMode.CLAMP,
                                    )
                            }
                    }
                val imageMatrix = remember { Matrix() }
                Canvas(Modifier.fillMaxWidth().height(wallpaperHeight)) {
                    val scale = size.width / bitmap.width
                    imageMatrix.setScale(scale, scale)
                    imageMatrix.postTranslate((size.width - bitmap.width * scale) / 2f, 0f)
                    fittedPaint.shader.setLocalMatrix(imageMatrix)
                    drawContext.canvas.nativeCanvas.drawRect(
                        0f,
                        0f,
                        size.width,
                        size.height,
                        fittedPaint,
                    )
                }
            }
        }
        if (hasBackdrop && temporaryOpacity == 1f) {
            val fadeColor = MaterialTheme.colorScheme.background
            val fadeStops =
                remember(fadeColor) {
                    Array(129) { index ->
                        val fraction = index / 128f
                        fraction to fadeColor.copy(alpha = homeWallpaperFadeAlpha(fraction))
                    }
                }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(*fadeStops)))
        }
    }
}

internal fun homeWallpaperFadeAlpha(fraction: Float): Float {
    val t =
        ((fraction - HOME_WALLPAPER_FADE_START) /
                (HOME_WALLPAPER_FADE_END - HOME_WALLPAPER_FADE_START))
            .coerceIn(0f, 1f)
    // Quintic smootherstep has zero first and second derivatives at both ends:
    // the photograph and the solid launcher color meet without a slope discontinuity.
    return (t * t * t * (t * (t * 6f - 15f) + 10f)).coerceIn(0f, 1f)
}

// BLOQUE: CONTRASTE Y DESVANECIMIENTO DEL FONDO
internal data class WallpaperContrastMap(val pixels: IntArray, val width: Int, val height: Int)

/**
 * Sample the same upper-area width fill (or temporary full-screen crop) and blend that Home draws.
 */
internal fun wallpaperForeground(
    image: WallpaperContrastMap,
    viewportWidth: Int,
    viewportHeight: Int,
    bounds: androidx.compose.ui.geometry.Rect,
    background: Color,
    gradient: Boolean,
): Color {
    if (viewportWidth <= 0 || viewportHeight <= 0 || bounds.width <= 0f || bounds.height <= 0f) {
        return blackOrWhiteInk(background)
    }
    val imageAreaHeight =
        if (gradient) viewportHeight * HOME_WALLPAPER_FADE_END else viewportHeight.toFloat()
    val scale =
        if (gradient) viewportWidth.toFloat() / image.width
        else maxOf(viewportWidth.toFloat() / image.width, imageAreaHeight / image.height)
    val cropX = (image.width * scale - viewportWidth) / 2f
    val cropY = if (gradient) 0f else (image.height * scale - viewportHeight) / 2f
    val luminances = FloatArray(72)
    for (row in 0 until 6) for (column in 0 until 12) {
        val x = bounds.left + bounds.width * (column + 0.5f) / 12f
        val y = bounds.top + bounds.height * (row + 0.5f) / 6f
        val sx = ((x + cropX) / scale).toInt().coerceIn(0, image.width - 1)
        val sy = ((y + cropY) / scale).toInt().coerceIn(0, image.height - 1)
        val wallpaper = Color(image.pixels[sy * image.width + sx]).compositeOver(background)
        val fraction = y / viewportHeight
        val overlayAlpha = if (gradient) homeWallpaperFadeAlpha(fraction) else 0f
        luminances[row * 12 + column] =
            background.copy(alpha = overlayAlpha).compositeOver(wallpaper).luminance()
    }
    // A narrow bright/dark stripe must not recolor the entire label.
    luminances.sort()
    val representative = (luminances[35] + luminances[36]) / 2f
    return if (representative > 0.179f) Color.Black else Color.White
}

// BLOQUE: CARGA Y APERTURA DE ELEMENTOS RECIENTES
private fun loadHomeRecentTiles(context: Context): List<HomeRecentTile> {
    val pendingRomIds = RecentLibraryItems.pendingRomIds(context)
    val active = PanelGameSession.item
    return (listOfNotNull(active) + RecentLibraryItems.read(context)).distinctBy { it.id }
        .mapNotNull { item ->
            if (LauncherItemMetadata.isHidden(context, item.id) || (item.id != active?.id && !isRecentGame(context, item)))
                return@mapNotNull null
            if (item.id in pendingRomIds) return@mapNotNull null
            val shortcut = item.shortcutId?.let { shortcutId ->
                item.packageName?.let { findPinnedLauncherShortcut(context, it, shortcutId) }
            }
            if (item.shortcutId != null && shortcut == null) return@mapNotNull null
            if (
                item.shortcutId == null && item.id != active?.id && item.packageName != null &&
                    context.packageManager.getLaunchIntentForPackage(item.packageName) == null
            ) {
                return@mapNotNull null
            }
            val artUri = LauncherItemMetadata.artworkUri(context, item.id)
            val icon =
                if (artUri != null) LauncherItemMetadata.loadArtworkUri(context, artUri)
                else if (shortcut != null)
                    renderShortcutIcon(context, shortcut, 192, roundCorners = false)
                else
                    item.packageName?.let { packageName ->
                        renderExpandedLauncherIcon(context, packageName, 192, roundCorners = false)
                    }
            HomeRecentTile(item, icon, artUri)
        }
        .take(SLOT_COUNT)
        .also { cachedHomeRecentTiles = it }
}

private fun findLifecycleOwner(context: Context): LifecycleOwner? {
    var current: Context? = context
    while (current != null) {
        if (current is LifecycleOwner) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

private fun launchRecentTile(
    context: Context,
    tile: HomeRecentTile,
    onTargetChosen: ((String) -> Unit)?,
): Boolean {
    val item = currentRomEmulator(tile.item)
    if (item.shortcutId != null) {
        val packageName = item.packageName ?: return false
        return launchPinnedLauncherShortcut(context, packageName, item.shortcutId)
    }
    if (item.packageName != null) {
        return launchInstalledApp(context, item.packageName, game = true)
    }
    val uri = item.romUri ?: return false
    if (item.vitaTitleId != null && !item.emulatorPackage.isNullOrBlank()) {
        return launchVitaGameExternally(context, item.emulatorPackage, item.vitaTitleId)
    }
    return launchRomInExternalEmulator(context, uri, item.emulatorPackage, onTargetChosen)
}

// BLOQUE: REGISTRO DE RECIENTES E IMPORTACIONES
internal object RomImportPresentation {
    var activeId by mutableStateOf<String?>(null)
    var progress by mutableFloatStateOf(0f)
    var revision by mutableIntStateOf(0)
}

internal object PanelGameSession {
    var item by mutableStateOf<RecentLibraryItem?>(null)
}

internal data class RecentLibraryItem(
    val id: String,
    val title: String,
    val packageName: String? = null,
    val romUri: Uri? = null,
    val emulatorPackage: String? = null,
    val vitaTitleId: String? = null,
    val shortcutId: String? = null,
)

internal object RecentLibraryItems {
    private const val PREFS = "recent_library_items"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 12
    private const val IMPORT_PREFS = "library_import_progress"
    private const val KEY_IMPORTED_ROMS = "imported_rom_ids"
    private const val KEY_PENDING_ROMS = "pending_rom_ids"

    fun importedRomIds(context: Context): Set<String> =
        context
            .getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_IMPORTED_ROMS, emptySet())
            .orEmpty()

    fun pendingRomIds(context: Context): Set<String> =
        context
            .getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_PENDING_ROMS, emptySet())
            .orEmpty()

    fun markRomImportsPending(context: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        val preferences = context.getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)
        val pending =
            preferences.getStringSet(KEY_PENDING_ROMS, emptySet()).orEmpty().toMutableSet()
        pending += ids
        val imported =
            preferences.getStringSet(KEY_IMPORTED_ROMS, emptySet()).orEmpty().toMutableSet()
        imported.removeAll(ids)
        preferences.edit {
            putStringSet(KEY_PENDING_ROMS, pending).putStringSet(KEY_IMPORTED_ROMS, imported)
        }
        RomImportPresentation.revision++
    }

    fun markRomImported(context: Context, id: String) {
        val preferences = context.getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)
        val imported =
            preferences.getStringSet(KEY_IMPORTED_ROMS, emptySet()).orEmpty().toMutableSet()
        imported += id
        val pending =
            preferences.getStringSet(KEY_PENDING_ROMS, emptySet()).orEmpty().toMutableSet()
        pending -= id
        preferences.edit {
            putStringSet(KEY_IMPORTED_ROMS, imported).putStringSet(KEY_PENDING_ROMS, pending)
        }
        RomImportPresentation.revision++
    }

    fun clearPendingRomImport(context: Context, id: String) {
        val preferences = context.getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)
        val pending =
            preferences.getStringSet(KEY_PENDING_ROMS, emptySet()).orEmpty().toMutableSet()
        if (id !in pending) return
        pending -= id
        preferences.edit { putStringSet(KEY_PENDING_ROMS, pending) }
        RomImportPresentation.revision++
    }

    fun read(context: Context): List<RecentLibraryItem> {
        val rawItems =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ITEMS, "[]")
                ?: "[]"
        return runCatching {
                val json = JSONArray(rawItems)
                (0 until json.length()).mapNotNull { index ->
                    val item = json.optJSONObject(index) ?: return@mapNotNull null
                    val id =
                        item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    val title = item.optString("title").ifBlank { "Juego" }
                    val packageName = item.optString("package").takeIf(String::isNotBlank)
                    val uri = item.optString("uri").takeIf(String::isNotBlank)?.let(Uri::parse)
                    val emulatorPackage = item.optString("emulator").takeIf(String::isNotBlank)
                    val vitaTitleId = item.optString("vita_title_id").takeIf(String::isNotBlank)
                    val shortcutId = item.optString("shortcut_id").takeIf(String::isNotBlank)
                    RecentLibraryItem(id, title, packageName, uri, emulatorPackage, vitaTitleId, shortcutId)
                }
            }
            .getOrDefault(emptyList())
    }

    fun record(context: Context, item: RecentLibraryItem) {
        if (!isRecentGame(context, item)) return
        write(
            context,
            (listOf(item) + read(context).filterNot { it.id == item.id }).take(MAX_ITEMS),
        )
    }

    fun remove(context: Context, id: String) {
        write(context, read(context).filterNot { it.id == id })
        cachedHomeRecentTiles = cachedHomeRecentTiles.filterNot { it.item.id == id }
        val preferences = context.getSharedPreferences(IMPORT_PREFS, Context.MODE_PRIVATE)
        preferences.edit {
            putStringSet(KEY_PENDING_ROMS, pendingRomIds(context) - id)
            putStringSet(KEY_IMPORTED_ROMS, importedRomIds(context) - id)
        }
        RomImportPresentation.revision++
    }

    private fun write(context: Context, items: List<RecentLibraryItem>) {
        val json = JSONArray()
        items.forEach { recent ->
            json.put(
                JSONObject()
                    .put("id", recent.id)
                    .put("title", recent.title)
                    .put("package", recent.packageName)
                    .put("uri", recent.romUri?.toString())
                    .put("emulator", recent.emulatorPackage)
                    .put("vita_title_id", recent.vitaTitleId)
                    .put("shortcut_id", recent.shortcutId)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY_ITEMS, json.toString())
        }
    }
}

private val gamePackageSnapshotMutex = Mutex()

/** Package versions let every store use the same arrival flow and avoid duplicate broadcasts. */
internal suspend fun discoverGamePackageArrivals(context: Context): List<HomeRecentTile> =
    gamePackageSnapshotMutex.withLock {
        withContext(Dispatchers.IO) {
            val preferences =
                context.getSharedPreferences("game_package_versions", Context.MODE_PRIVATE)
            val initialized = preferences.getBoolean("initialized", false)
            val pending = RecentLibraryItems.pendingRomIds(context)
            val manager = context.packageManager
            @Suppress("DEPRECATION")
            val apps =
                manager
                    .queryIntentActivities(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                        0,
                    )
                    .distinctBy { it.activityInfo.packageName }
            val changes = mutableListOf<HomeRecentTile>()
            preferences.edit {
                apps.forEach { app ->
                    val pkg = app.activityInfo.packageName
                    val id = "app:$pkg"
                    if (pkg == context.packageName || LauncherItemMetadata.isHidden(context, id))
                        return@forEach
                    if (
                        !LauncherItemMetadata.isGame(
                            context,
                            id,
                            app.activityInfo.applicationInfo.category ==
                                ApplicationInfo.CATEGORY_GAME,
                        )
                    )
                        return@forEach
                    @Suppress("DEPRECATION")
                    val info =
                        runCatching { manager.getPackageInfo(pkg, 0) }.getOrNull() ?: return@forEach
                    val version = info.longVersionCode
                    val stamp = "$version:${info.lastUpdateTime}"
                    if (
                        (initialized && preferences.getString(pkg, null) != stamp) || id in pending
                    ) {
                        val artUri = LauncherItemMetadata.artworkUri(context, id)
                        val icon =
                            if (artUri != null) LauncherItemMetadata.loadArtworkUri(context, artUri)
                            else
                                renderExpandedLauncherIcon(context, pkg, 192, roundCorners = false)
                        changes +=
                            HomeRecentTile(
                                RecentLibraryItem(
                                    id,
                                    LauncherItemMetadata.title(
                                        context,
                                        id,
                                        app.loadLabel(manager).toString(),
                                    ),
                                    packageName = pkg,
                                ),
                                icon,
                                artUri,
                            )
                    }
                    putString(pkg, stamp)
                }
                putBoolean("initialized", true)
            }
            changes
        }
    }

internal fun isRecentGame(context: Context, item: RecentLibraryItem): Boolean =
    item.packageName?.let { packageName ->
        LauncherItemMetadata.isGame(
            context,
            item.id,
            LauncherItemMetadata.isSystemGame(context, packageName),
        )
    } ?: true
