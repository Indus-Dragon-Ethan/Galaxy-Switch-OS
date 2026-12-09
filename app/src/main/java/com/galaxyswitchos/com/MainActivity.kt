package com.galaxyswitchos.com

import android.app.ActivityOptions
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.galaxyswitchos.com.ui.theme.GalaxySwitchOSTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// region ARRANQUE Y CICLO DE VIDA DEL LAUNCHER
// Android creates this activity through the manifest entry point.
@androidx.annotation.Keep
class MainActivity : ComponentActivity() {
    companion object {
        internal var visibleLauncher = java.lang.ref.WeakReference<MainActivity>(null)
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        // Native dialogs and their Compose roots should use the same scale as the launcher.
        val base = newBase.resources.configuration
        val density = android.util.DisplayMetrics.DENSITY_DEVICE_STABLE
        val ratio = base.densityDpi.toFloat() / density
        applyOverrideConfiguration(android.content.res.Configuration().apply {
            densityDpi = density
            fontScale = 1f
            screenWidthDp = (base.screenWidthDp * ratio).toInt()
            screenHeightDp = (base.screenHeightDp * ratio).toInt()
            smallestScreenWidthDp = (base.smallestScreenWidthDp * ratio).toInt()
        })
    }

    private var controlPanelOpen by mutableStateOf(false)
    private var pendingShortcutPinRequest by mutableStateOf<LauncherApps.PinItemRequest?>(null)
    private val controlPanelShortcut = ControlPanelShortcut {
        if (!GlobalControlPanelService.open()) controlPanelOpen = true
    }
    internal var controllerNavigation: ControllerWindowCallback? = null
        private set
    private var homeIntentVersion by mutableIntStateOf(0)
    private var returningFromBackground = false
    private var foregroundReturnVersion by mutableIntStateOf(0)
    private var profileRequestVersion by mutableIntStateOf(0)
    private var returnContentReady = true

    override fun onResume() {
        super.onResume()
        visibleLauncher = java.lang.ref.WeakReference(this)
        LauncherAudio.resume(this)
        val returningFromLaunch = getSharedPreferences("launcher_preferences", MODE_PRIVATE)
            .getBoolean("return_home_after_external", false)
        if (returningFromLaunch) GlobalControlPanelService.rememberGame(this, overlay = false)
        // Solo el regreso de una apertura iniciada por el launcher espera a Inicio.
        // El desbloqueo y los selectores de archivos conservan su pantalla y flujo.
        returnContentReady = !returningFromLaunch
        if (returningFromBackground || returningFromLaunch) foregroundReturnVersion++
        returningFromBackground = false
    }

    override fun onStop() {
        visibleLauncher.clear()
        returningFromBackground = true
        super.onStop()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveShortcutPinRequest(intent)
        if (
            intent.action == android.content.Intent.ACTION_MAIN &&
                intent.hasCategory(android.content.Intent.CATEGORY_HOME)
        ) {
            returnContentReady = !getSharedPreferences("launcher_preferences", MODE_PRIVATE)
                .getBoolean("return_home_after_external", false)
            homeIntentVersion++
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus)
            WindowInsetsControllerCompat(window, window.decorView)
                .hide(WindowInsetsCompat.Type.systemBars())
    }

    private var homeRoleResolved by mutableStateOf(false)
    private val homeRoleRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { homeRoleResolved = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        receiveShortcutPinRequest(intent)
        controllerNavigation = attachControllerNavigation(window)
        controlPanelShortcut.attach(window, onClose = { controlPanelOpen = false }) { if (!controlPanelOpen) profileRequestVersion++ }

        // Permitir que el contenido ocupe toda la pantalla
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Permitir dibujar en el espacio del notch
        window.attributes =
            window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }

        // Ocultar las barras de estado y navegación del launcher.
        // El gesto/borde del sistema puede revelarlas temporalmente y Android
        // volverá a ocultarlas al recuperar el foco.
        WindowInsetsControllerCompat(
                window,
                window.decorView,
            )
            .apply {
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

                hide(WindowInsetsCompat.Type.systemBars())
            }

        // Pantalla que cambia con el tema del sistema
        var contentReady = false
        val preDraw =
            object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    return contentReady && returnContentReady
                }
            }
        window.decorView.viewTreeObserver.addOnPreDrawListener(preDraw)
        lifecycleScope.launch {
            val initialWallpaper = prepareHomeBackground(this@MainActivity)
            setContent {
                val preferences = remember {
                    getSharedPreferences("launcher_preferences", MODE_PRIVATE)
                }
                var themeMode by remember {
                    mutableStateOf(preferences.getString("theme_mode", "system") ?: "system")
                }
                androidx.compose.runtime.DisposableEffect(preferences) {
                    val listener =
                        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key
                            ->
                            if (key == "theme_mode")
                                themeMode =
                                    preferences.getString("theme_mode", "system") ?: "system"
                        }
                    preferences.registerOnSharedPreferenceChangeListener(listener)
                    onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
                }
                var outlineColorArgb by remember {
                    mutableIntStateOf(preferences.getInt("outline_color_argb", 0))
                }
                val darkTheme =
                    when (themeMode) {
                        "dark" -> true
                        "light" -> false
                        else -> isSystemInDarkTheme()
                    }

                GalaxySwitchOSTheme(darkTheme = darkTheme) {
                    var noticeSeen by remember { mutableStateOf(preferences.getBoolean("independent_notice_seen", false)) }
                    val outlineColor = resolveLauncherAccent(outlineColorArgb, darkTheme)
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalOpenControlPanel provides
                            {
                                if (!GlobalControlPanelService.open()) controlPanelOpen = true
                            }
                    ) {
                        GalaxySwitchHome(
                            setupReady = homeRoleResolved && noticeSeen && !controlPanelOpen,
                            homeIntentVersion = homeIntentVersion,
                            foregroundReturnVersion = foregroundReturnVersion,
                            onReturnPrepared = { home, foreground ->
                                if (home == homeIntentVersion && foreground == foregroundReturnVersion) {
                                    returnContentReady = true
                                }
                            },
                            profileRequestVersion = profileRequestVersion,
                            initialWallpaperUri = initialWallpaper.uri,
                            initialWallpaperBitmap = initialWallpaper.bitmap,
                            initialHeroId = initialWallpaper.heroId,
                            initialHeroBitmap = initialWallpaper.hero,
                            themeMode = themeMode,
                            outlineColor = outlineColor,
                            onThemeModeChange = { mode ->
                                themeMode = mode
                                preferences.edit { putString("theme_mode", mode) }
                            },
                            onOutlineColorChange = { selected ->
                                outlineColorArgb = selected?.toArgb() ?: 0
                                if (outlineColorArgb == 0) {
                                    preferences.edit { remove("outline_color_argb") }
                                } else {
                                    preferences.edit {
                                        putInt("outline_color_argb", outlineColorArgb)
                                    }
                                }
                            },
                        )
                    }
                    if (homeRoleResolved && !noticeSeen) {
                        LoadingNoticeWindow(LoadingNotice("Acerca de Galaxy Switch OS", INDEPENDENCE_NOTICE),
                            onConfirm = {
                                preferences.edit { putBoolean("independent_notice_seen", true) }
                                noticeSeen = true
                            }, confirmText = "Entendido")
                    }
                    if (controlPanelOpen) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            LocalLauncherOutlineColor provides outlineColor
                        ) {
                            ControlPanelWindow(
                                darkTheme,
                                { enabled ->
                                    themeMode = if (enabled) "dark" else "light"
                                    preferences.edit { putString("theme_mode", themeMode) }
                                },
                                { controlPanelOpen = false },
                            )
                        }
                    }
                    if (homeRoleResolved && noticeSeen && !controlPanelOpen) {
                        pendingShortcutPinRequest?.let { request ->
                            LoadingNoticeWindow(
                                notice = shortcutPinRequestNotice(request),
                                onConfirm = { acceptShortcutPinRequest(request) },
                                onDismiss = { pendingShortcutPinRequest = null },
                                confirmText = "Agregar",
                                dismissText = "Cancelar",
                            )
                        }
                    }
                }
            }
            contentReady = true
            window.decorView.invalidate()
        }
        window.decorView.post(::requestHomeRoleIfNeeded)
    }

    override fun onPause() {
        LauncherAudio.pause()
        controllerNavigation?.stop()
        super.onPause()
    }

    override fun onDestroy() {
        LauncherAudio.clearEffects()
        controlPanelShortcut.detach()
        controllerNavigation?.detach()
        super.onDestroy()
    }

    private fun requestHomeRoleIfNeeded() {
        val roleManager = getSystemService(RoleManager::class.java)
        val preferences = getSharedPreferences("launcher_preferences", MODE_PRIVATE)
        if (roleManager == null || !roleManager.isRoleAvailable(RoleManager.ROLE_HOME) ||
            roleManager.isRoleHeld(RoleManager.ROLE_HOME) || preferences.getBoolean("home_role_prompted", false)) {
            homeRoleResolved = true
            return
        }
        preferences.edit { putBoolean("home_role_prompted", true) }
        homeRoleRequest.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
    }

    private fun receiveShortcutPinRequest(intent: Intent?) {
        if (intent?.action != LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT) return
        val launcherApps = getSystemService(LauncherApps::class.java) ?: return
        val request = runCatching { launcherApps.getPinItemRequest(intent) }.getOrNull() ?: return
        if (request.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT && request.isValid) {
            pendingShortcutPinRequest = request
        }
    }

    private fun acceptShortcutPinRequest(request: LauncherApps.PinItemRequest) {
        val accepted = runCatching { request.isValid && request.accept() }.getOrDefault(false)
        if (pendingShortcutPinRequest === request) pendingShortcutPinRequest = null
        if (accepted) {
            request.shortcutInfo?.let {
                LauncherCreatedShortcutRegistry.remember(this, it.`package`, it.id)
            }
            invalidateLauncherCatalogCaches()
        } else {
            Toast.makeText(this, "La solicitud de acceso directo ya no está disponible.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shortcutPinRequestNotice(request: LauncherApps.PinItemRequest): LoadingNotice {
        val shortcut = request.shortcutInfo
            ?: return LoadingNotice(
                title = "Agregar acceso directo",
                message = "¿Quieres agregar este acceso directo a Aplicaciones de Galaxy Switch OS?",
            )
        val title = shortcut.shortLabel?.toString()?.takeIf(String::isNotBlank)
            ?: shortcut.longLabel?.toString()?.takeIf(String::isNotBlank)
            ?: "Acceso directo"
        val appName = runCatching {
            val appInfo = packageManager.getApplicationInfo(shortcut.`package`, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrNull()
        val source = appName?.let { " de $it" }.orEmpty()
        return LoadingNotice(
            title = "Agregar acceso directo",
            message = "¿Quieres agregar «$title»$source a Aplicaciones de Galaxy Switch OS?",
        )
    }
}

// endregion

// region PREPARACIÓN DE JUEGOS NATIVOS ANDROID
// BLOQUE: ETAPAS Y DETECCIÓN DE JUEGOS NATIVOS
internal enum class NativeGameSetupStage {
    WAITING,
    QUESTION,
    REVIEW,
    SCRAPING,
    ICONS,
    FINISHING,
    ERROR,
    DONE,
}

internal fun nativeGameIsEligible(context: Context, item: LauncherItemDetails): Boolean {
    val pkg = item.packageName ?: return false
    if (LauncherItemMetadata.isHidden(context, item.id)) return false
    if (item.id.startsWith("shortcut:")) {
        val shortcutId = item.id.removePrefix("shortcut:$pkg:").takeIf(String::isNotBlank)
            ?: return false
        return findPinnedLauncherShortcut(context, pkg, shortcutId) != null &&
            LauncherItemMetadata.isGame(context, item.id, false)
    }
    return LauncherItemMetadata.isGame(
        context,
        item.id,
        LauncherItemMetadata.isSystemGame(context, pkg),
    ) && context.packageManager.getLaunchIntentForPackage(pkg) != null
}

@Suppress("DEPRECATION")
internal suspend fun nativeGameSetupCandidates(context: Context): List<LauncherItemDetails> =
    withContext(Dispatchers.IO) {
        val manager = context.packageManager
        val androidGames = manager
            .queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                0,
            )
            .distinctBy { it.activityInfo.packageName }
            .mapNotNull { app ->
                val pkg = app.activityInfo.packageName
                val id = "app:" + pkg
                if (
                    pkg == context.packageName ||
                        LauncherItemMetadata.isHidden(context, id) ||
                        !LauncherItemMetadata.isGame(
                            context,
                            id,
                            app.activityInfo.applicationInfo.category ==
                                ApplicationInfo.CATEGORY_GAME,
                        )
                )
                    null
                else
                    LauncherItemDetails(
                        id,
                        LauncherItemMetadata.title(context, id, app.loadLabel(manager).toString()),
                        packageName = pkg,
                        icon = runCatching {
                                manager.getApplicationIcon(pkg).toBitmap(192, 192).asImageBitmap()
                            }
                                .getOrNull(),
                    )
            }
        val shortcutGames = queryPinnedLauncherShortcuts(context)
            .mapNotNull { shortcut ->
                val pkg = shortcut.`package`
                val id = "shortcut:$pkg:${shortcut.id}"
                if (pkg == context.packageName ||
                    LauncherItemMetadata.isHidden(context, id) ||
                    !LauncherItemMetadata.isGame(context, id, false)
                ) return@mapNotNull null
                LauncherItemDetails(
                    id = id,
                    title = LauncherItemMetadata.title(
                        context,
                        id,
                        shortcut.shortLabel?.toString()?.takeIf(String::isNotBlank)
                            ?: shortcut.longLabel?.toString()?.takeIf(String::isNotBlank)
                            ?: shortcut.id,
                    ),
                    packageName = pkg,
                    icon = renderShortcutIcon(context, shortcut, 192, roundCorners = false),
                )
            }
        (androidGames + shortcutGames)
            .distinctBy { it.id }
            .sortedBy { it.title.lowercase() }
    }

internal suspend fun nativeGameArrivalTiles(
    context: Context,
    items: List<LauncherItemDetails>,
): List<HomeRecentTile> =
    withContext(Dispatchers.IO) {
        items
            .filter { nativeGameIsEligible(context, it) }
            .map { item ->
                val uri = LauncherItemMetadata.artworkUri(context, item.id)
                val shortcutId = item.packageName
                    ?.takeIf { item.id.startsWith("shortcut:") }
                    ?.let { item.id.removePrefix("shortcut:$it:") }
                    ?.takeIf(String::isNotBlank)
                val shortcut = shortcutId?.let { id ->
                    item.packageName?.let { findPinnedLauncherShortcut(context, it, id) }
                }
                HomeRecentTile(
                    RecentLibraryItem(
                        item.id,
                        LauncherItemMetadata.title(context, item.id, item.title),
                        packageName = item.packageName,
                        shortcutId = shortcutId,
                    ),
                    uri?.let { LauncherItemMetadata.loadArtworkUri(context, it) }
                        ?: shortcut?.let { renderShortcutIcon(context, it, 192, roundCorners = false) }
                        ?: item.packageName?.let { renderExpandedLauncherIcon(context, it, 192, roundCorners = false) }
                        ?: item.icon,
                    uri,
                )
            }
    }

internal suspend fun discoverGameShortcutArrivals(context: Context): List<HomeRecentTile> =
    withContext(Dispatchers.IO) {
        val pendingIds = RecentLibraryItems.pendingRomIds(context)
        val candidates = queryPinnedLauncherShortcuts(context)
            .mapNotNull { shortcut ->
                val pkg = shortcut.`package`
                val id = "shortcut:$pkg:${shortcut.id}"
                if (id !in pendingIds ||
                    LauncherItemMetadata.isHidden(context, id) ||
                    !LauncherItemMetadata.isGame(context, id, false)
                ) return@mapNotNull null
                LauncherItemDetails(
                    id = id,
                    title = LauncherItemMetadata.title(
                        context,
                        id,
                        shortcut.shortLabel?.toString()?.takeIf(String::isNotBlank)
                            ?: shortcut.longLabel?.toString()?.takeIf(String::isNotBlank)
                            ?: shortcut.id,
                    ),
                    packageName = pkg,
                    icon = renderShortcutIcon(context, shortcut, 192, roundCorners = false),
                )
            }
        nativeGameArrivalTiles(context, candidates)
    }

/**
 * Review and scraping share one queue; only its final result is handed to the existing arrival
 * animation.
 */
// BLOQUE: PREPARACIÓN Y EXTRACCIÓN DE LOS JUEGOS
internal const val INDEPENDENCE_NOTICE = "Galaxy Switch OS es un launcher independiente para Android. Nintendo no participa en su desarrollo ni lo patrocina."

internal class NativeGameSetupFlow(
    private val context: Context,
    private val loadCandidates: suspend () -> List<LauncherItemDetails> = {
        nativeGameSetupCandidates(context)
    },
    private val sources: () -> Set<String> = { AutomaticConsoleScraper.providers(context) },
    private val scrape:
        suspend (List<AutomaticScrapeTarget>, Set<String>, (LoadingNotice) -> Unit) -> String =
        { targets, providers, progress ->
            AutomaticConsoleScraper.run(context, targets, providers, onProgress = progress)
        },
) {
    private val preferences =
        context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
    var stage by
        mutableStateOf(NativeGameSetupStage.WAITING)
        private set

    var candidates by mutableStateOf<List<LauncherItemDetails>>(emptyList())
        private set

    var reviewed by mutableStateOf<List<LauncherItemDetails>>(emptyList())
        private set

    var reviewIndex by mutableIntStateOf(0)
        private set

    var iconIndex by mutableIntStateOf(0)
        private set

    var scrapeHidden by mutableStateOf(false)

    var manualIcons by mutableStateOf(false)
        private set

    var notice by
        mutableStateOf(LoadingNotice("Agregando Android", "Preparando los juegos revisados…", 0f))
        private set

    var error by mutableStateOf("")
        private set

    var iconSaved = false
    private var waitingForAccount by mutableStateOf(false)
    val holdsNativeArrivals
        get() = !waitingForAccount && stage != NativeGameSetupStage.DONE

    val currentReview
        get() = candidates.getOrNull(reviewIndex)

    val currentIcon
        get() = reviewed.getOrNull(iconIndex)

    suspend fun offer() {
        if (stage != NativeGameSetupStage.WAITING && stage != NativeGameSetupStage.DONE) return
        stage = NativeGameSetupStage.WAITING
        waitingForAccount = false
        try {
            waitingForAccount = withContext(Dispatchers.IO) { sources().none { it == "IGDB" || it == "SteamGridDB" } }
            if (waitingForAccount) return
            val eligible = loadCandidates().filter { nativeGameIsEligible(context, it) }
            val handled = preferences.getStringSet(HANDLED_IDS, emptySet()).orEmpty()
            val retained = handled.intersect(eligible.map { it.id }.toSet())
            if (retained != handled) preferences.edit { putStringSet(HANDLED_IDS, retained) }
            candidates = eligible.filterNot { it.id in retained }
            stage = if (candidates.isEmpty()) NativeGameSetupStage.DONE else NativeGameSetupStage.QUESTION
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: "No se pudo leer la lista de juegos."
            stage = NativeGameSetupStage.ERROR
        }
    }

    fun dismiss() {
        val handled = preferences.getStringSet(HANDLED_IDS, emptySet()).orEmpty()
        preferences.edit { putStringSet(HANDLED_IDS, handled + candidates.map { it.id }) }
        stage = NativeGameSetupStage.DONE
    }

    fun start(manual: Boolean) {
        scrapeHidden = false
        manualIcons = manual
        candidates = candidates.filter { nativeGameIsEligible(context, it) }
        reviewed = emptyList()
        reviewIndex = 0
        iconIndex = 0
        stage =
            if (candidates.isEmpty()) NativeGameSetupStage.FINISHING
            else NativeGameSetupStage.REVIEW
    }

    fun nextReview() {
        val item = currentReview ?: return
        if (nativeGameIsEligible(context, item))
            reviewed =
                reviewed +
                    item.copy(title = LauncherItemMetadata.title(context, item.id, item.title))
        reviewIndex++
        if (reviewIndex >= candidates.size)
            stage =
                if (reviewed.isEmpty()) NativeGameSetupStage.FINISHING
                else NativeGameSetupStage.SCRAPING
    }

    fun cancelReview() {
        stage = NativeGameSetupStage.QUESTION
    }

    suspend fun scrapeReviewed() {
        if (stage != NativeGameSetupStage.SCRAPING) return
        reviewed = reviewed.filter { nativeGameIsEligible(context, it) }
        if (reviewed.isEmpty()) {
            stage = NativeGameSetupStage.FINISHING
            return
        }
        try {
            val providers = sources()
            if (providers.isEmpty())
                throw IllegalStateException(
                    "Configura SteamGridDB o IGDB en Cuentas para usar el scrapeo automático."
                )
            if (providers.isNotEmpty())
                scrape(
                    reviewed.map {
                        AutomaticScrapeTarget(
                            it.id,
                            LauncherItemMetadata.title(context, it.id, it.title),
                            "Android",
                        )
                    },
                    providers,
                ) {
                    notice = it.copy(title = "Agregando Android")
                }
            stage = if (manualIcons) NativeGameSetupStage.ICONS else NativeGameSetupStage.FINISHING
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: "No se pudo completar el scrapeo."
            stage = NativeGameSetupStage.ERROR
        }
    }

    fun nextIcon() {
        if (iconSaved) iconIndex++ else iconIndex = reviewed.size
        iconSaved = false
        if (iconIndex >= reviewed.size) stage = NativeGameSetupStage.FINISHING
    }

    suspend fun finish(onCompleted: (List<HomeRecentTile>) -> Unit) {
        if (stage != NativeGameSetupStage.FINISHING) return
        try {
            val arrivals = nativeGameArrivalTiles(context, reviewed)
            onCompleted(arrivals)
            dismiss()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: "No se pudieron incorporar los juegos."
            stage = NativeGameSetupStage.ERROR
        }
    }

    fun closeError() {
        stage = NativeGameSetupStage.DONE
    }

    companion object {
        const val HANDLED_IDS = "native_game_setup_handled_ids_v2"
    }
}

// BLOQUE: VENTANA DE PREPARACIÓN
@Composable
internal fun NativeGameSetupWindow(
    flow: NativeGameSetupFlow,
    ready: Boolean,
    onCompleted: (List<HomeRecentTile>) -> Unit,
    onCatalogChanged: () -> Unit,
    catalogRevision: Int = 0,
    onInventoryReady: suspend () -> Unit = {},
) {
    val owner = LocalLifecycleOwner.current
    var resumed by
        remember(owner) {
            mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val focused = LocalWindowInfo.current.isWindowFocused
    val complete by rememberUpdatedState(onCompleted)
    val hideScrape = rememberBackgroundScrape(2002, {
        if (flow.scrapeHidden && flow.stage == NativeGameSetupStage.SCRAPING) flow.notice else null
    }) { flow.scrapeHidden = true }
    val inventoryReady by rememberUpdatedState(onInventoryReady)
    LaunchedEffect(flow, ready, resumed, focused, catalogRevision) {
        if (ready && resumed && focused) flow.offer()
    }
    LaunchedEffect(flow, ready, resumed, focused, catalogRevision, flow.holdsNativeArrivals) {
        if (ready && resumed && focused && !flow.holdsNativeArrivals) inventoryReady()
    }
    LaunchedEffect(flow, flow.stage) {
        when (flow.stage) {
            NativeGameSetupStage.SCRAPING -> flow.scrapeReviewed()
            NativeGameSetupStage.FINISHING -> flow.finish(complete)
            else -> Unit
        }
    }
    when (flow.stage) {
        NativeGameSetupStage.QUESTION ->
            LoadingNoticeWindow(
                LoadingNotice(
                    "¿Scrapear juegos nativos?",
                    "Se encontraron " +
                        flow.candidates.size +
                        " juegos de Android. Primero revisarás el nombre y si realmente es un juego en los detalles de cada uno. Después se aplicarán los datos; en modo manual también podrás elegir sus iconos uno por uno.",
                ),
                onConfirm = { flow.start(false) },
                onDismiss = { flow.dismiss() },
                confirmText = "Scrapear automáticamente",
                secondaryText = "Elegir iconos manualmente",
                onSecondary = { flow.start(true) },
            )
        NativeGameSetupStage.REVIEW ->
            flow.currentReview?.let { item ->
                key(item.id) {
                    LauncherItemDetailsWindow(
                        item,
                        onDismiss = { flow.cancelReview() },
                        onMetadataChanged = onCatalogChanged,
                        onCatalogChanged = onCatalogChanged,
                        reviewProgress =
                            "Revisar juego " +
                                (flow.reviewIndex + 1) +
                                " de " +
                                flow.candidates.size,
                        onReviewNext = { flow.nextReview() },
                        reviewNextLabel =
                            if (flow.reviewIndex == flow.candidates.lastIndex) "Iniciar scrapeo"
                            else "Siguiente",
                    )
                }
            }
        NativeGameSetupStage.SCRAPING ->
            if (!flow.scrapeHidden)
                LoadingNoticeWindow(flow.notice, onHide = hideScrape)
        NativeGameSetupStage.ICONS ->
            flow.currentIcon?.let { item ->
                key(item.id) {
                    GameArtworkWindow(
                        item,
                        onSaved = { flow.iconSaved = true },
                        onDismiss = { flow.nextIcon() },
                        iconOnly = true,
                        selectionProgress =
                            "Juego nativo " + (flow.iconIndex + 1) + " de " + flow.reviewed.size,
                    )
                }
            }
        NativeGameSetupStage.FINISHING ->
            LoadingNoticeWindow(
                LoadingNotice(
                    "Preparando incorporación",
                    "Aplicando los elementos de los juegos revisados…",
                )
            )
        NativeGameSetupStage.ERROR ->
            LoadingNoticeWindow(
                LoadingNotice("No se pudo completar", flow.error),
                onConfirm = { flow.closeError() },
                confirmText = "Aceptar",
            )
        else -> Unit
    }
}

// endregion

// region APERTURA DE APLICACIONES Y EMULADORES

/** Starts a separately installed Android app in its own task. */
// BLOQUE: APERTURA DE APLICACIONES Y ROMS
internal fun launchInstalledApp(
    context: Context,
    packageName: String,
    game: Boolean = false,
): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return markForHomeOnSuccessfulLaunch(context) {
        context.startGameActivity(intent, hideIcon = game)
    }
}

/** Hands a ROM file to Android so the configured external emulator opens it. */
internal fun launchRomInExternalEmulator(
    context: Context,
    uri: Uri,
    emulatorPackage: String?,
    onTargetChosen: ((String) -> Unit)? = null,
): Boolean {
    val flags =
        Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
    fun candidate(
        action: String = Intent.ACTION_VIEW,
        activity: String? = null,
        mime: String? = null,
    ): Intent =
        Intent(action).apply {
            if (mime == null) data = uri else setDataAndType(uri, mime)
            addFlags(flags)
            clipData = android.content.ClipData.newRawUri("ROM", uri)
            if (!emulatorPackage.isNullOrBlank()) {
                setPackage(emulatorPackage)
                if (activity != null) setClassName(emulatorPackage, activity)
            }
        }
    val candidates = mutableListOf<Intent>()
    val pkg = emulatorPackage.orEmpty()
    val rom = uri.toString()
    val storagePath = runCatching {
        val id = android.provider.DocumentsContract.getDocumentId(uri)
        val volume = id.substringBefore(':')
        val relative = id.substringAfter(':', "")
        if (volume.equals("primary", ignoreCase = true)) "/storage/emulated/0/$relative"
        else "/storage/$volume/$relative"
    }
        .getOrNull()
    if (pkg.startsWith("com.retroarch")) {
        val settings = context.getSharedPreferences("library_preferences", Context.MODE_PRIVATE)
        val documentId = runCatching {
            android.provider.DocumentsContract.getDocumentId(uri)
        }
            .getOrNull()
        val console =
            settings.getStringSet("consoles", emptySet()).orEmpty().firstOrNull { name ->
                settings.getStringSet("rom_dirs_$name", emptySet()).orEmpty().any { tree ->
                    val root = runCatching {
                        android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(tree))
                    }
                        .getOrNull()
                    root != null &&
                        documentId != null &&
                        (documentId == root || documentId.startsWith("$root/"))
                }
            }
        val cores =
            mapOf(
                "Nintendo Entertainment System" to "fceumm",
                "Super Nintendo" to "snes9x",
                "Nintendo 64" to "mupen64plus_next_gles3",
                "Game Boy" to "gambatte",
                "Game Boy Color" to "gambatte",
                "Game Boy Advance" to "mgba",
                "Nintendo DS" to "melondsds",
                "Nintendo 3DS" to "citra",
                "GameCube" to "dolphin",
                "Wii" to "dolphin",
                "PlayStation" to "pcsx_rearmed",
                "PlayStation Portable" to "ppsspp",
                "Dreamcast" to "flycast",
                "Sega Saturn" to "yabasanshiro",
                "Sega SG-1000" to "genesis_plus_gx",
                "Sega Master System" to "genesis_plus_gx",
                "Sega Game Gear" to "genesis_plus_gx",
                "Sega Genesis / Mega Drive" to "genesis_plus_gx",
                "Sega CD / Mega-CD" to "genesis_plus_gx",
                "Sega 32X" to "picodrive",
                "Atari 2600" to "stella2014",
                "Atari 5200" to "atari800",
                "Atari 7800" to "prosystem",
                "Atari Lynx" to "mednafen_lynx",
                "Atari Jaguar" to "virtualjaguar",
                "Arcade / MAME" to "fbneo",
                "Neo Geo" to "fbneo",
                "Neo Geo Pocket" to "mednafen_ngp",
                "Neo Geo Pocket Color" to "mednafen_ngp",
                "PC Engine / TurboGrafx-16" to "mednafen_pce_fast",
                "PC Engine CD" to "mednafen_pce_fast",
                "WonderSwan" to "mednafen_wswan",
                "WonderSwan Color" to "mednafen_wswan",
                "MSX" to "bluemsx",
                "MSX2" to "bluemsx",
                "Commodore 64" to "vice_x64",
                "Amiga" to "puae",
                "DOS / MS-DOS" to "dosbox_pure",
                "Virtual Boy" to "mednafen_vb",
                "ColecoVision" to "bluemsx",
                "Intellivision" to "freeintv",
                "Vectrex" to "vecx",
                "Pokémon mini" to "pokemini",
                "Sharp X68000" to "px68k",
                "ScummVM" to "scummvm",
                "Fairchild Channel F" to "freechaf",
                "Odyssey² / Videopac" to "o2em",
            )
        val emulatorDataDir = runCatching {
            context.packageManager.getApplicationInfo(pkg, 0).dataDir
        }
            .getOrNull()
        cores[console]
            ?.takeIf { emulatorDataDir != null }
            ?.let { core ->
                candidates +=
                    candidate(
                            Intent.ACTION_MAIN,
                            "com.retroarch.browser.retroactivity.RetroActivityFuture",
                        )
                        .putExtra("ROM", storagePath ?: rom)
                        .putExtra(
                            "LIBRETRO",
                            "${emulatorDataDir}/cores/${core}_libretro_android.so",
                        )
                        .putExtra("CONFIGFILE", "${emulatorDataDir}/retroarch.cfg")
            }
    }
    if (pkg == "org.citra.emu" || pkg == "com.antutu.ABenchMark") {
        candidates +=
            candidate(activity = "org.citra.emu.ui.main.MainActivity")
                .putExtra("GamePath", storagePath ?: rom)
                .putExtra("SelectedGame", rom)
    }
    if (pkg.contains("dolphin") || pkg in setOf("org.mm.j", "org.mm.jr")) {
        candidates +=
            candidate(Intent.ACTION_MAIN, "org.dolphinemu.dolphinemu.ui.main.MainActivity")
                .putExtra("AutoStartFile", rom)
    }
    if (pkg.contains("aethersx2") || pkg.contains("nethersx2")) {
        candidates +=
            candidate(Intent.ACTION_MAIN, "xyz.aethersx2.android.EmulationActivity")
                .putExtra("bootPath", rom)
    }
    candidates += candidate().putExtra("GamePath", rom).putExtra("SelectedGame", rom)
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    if (!mime.isNullOrBlank()) candidates += candidate(mime = mime)
    candidates += candidate(mime = "application/octet-stream")
    if (
        pkg.contains("citra") ||
            pkg.contains("lime3ds") ||
            pkg.contains("azahar") ||
            pkg == "com.antutu.ABenchMark"
    ) {
        val activities =
            listOf(
                "org.citra.emu.ui.main.MainActivity",
                "org.citra.emu.ui.EmulationActivity",
                "org.citra.citra_emu.activities.EmulationActivity",
                "io.github.lime3ds.android.activities.EmulationActivity",
                "org.azahar.emu.activities.EmulationActivity",
            )
        activities.forEach { name ->
            candidates +=
                candidate(activity = name).putExtra("GamePath", rom).putExtra("SelectedGame", rom)
        }
    }
    if (
        pkg.contains("eden") ||
            pkg.contains("yuzu") ||
            pkg.contains("sudachi") ||
            pkg.contains("suyu")
    ) {
        context.packageManager.getLaunchIntentForPackage(pkg)?.let { main ->
            candidates +=
                main.addFlags(flags).apply {
                    data = uri
                    clipData = android.content.ClipData.newRawUri("ROM", uri)
                    putExtra("GamePath", rom)
                    putExtra("SelectedGame", rom)
                }
        }
    }
    if (pkg.isNotBlank()) {
        runCatching { context.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        for (intent in candidates) {
            if (markForHomeOnSuccessfulLaunch(context) { context.startGameActivity(intent) })
                return true
        }
        Toast.makeText(
                context,
                "El emulador seleccionado no acepta esta ROM desde un acceso directo. Revisa su compatibilidad con el formato y la carpeta.",
                Toast.LENGTH_LONG,
            )
            .show()
        return false
    }
    return markForHomeOnSuccessfulLaunch(context) {
        context.startRomChooser(candidate(), onTargetChosen)
    }
}

// BLOQUE: APERTURA DE JUEGOS VITA
internal fun launchVitaGameExternally(
    context: Context,
    packageName: String,
    titleId: String,
): Boolean {
    val intent =
        Intent().apply {
            component = android.content.ComponentName(packageName, "org.vita3k.emulator.Emulator")
            action = "LAUNCH_$titleId"
            putExtra("AppStartParameters", arrayOf("-r", titleId))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    val launched = markForHomeOnSuccessfulLaunch(context) { context.startGameActivity(intent) }
    if (!launched) {
        Toast.makeText(
                context,
                "El emulador de Vita no pudo abrir el juego seleccionado.",
                Toast.LENGTH_LONG,
            )
            .show()
    }
    return launched
}

// BLOQUE: ARRANQUE EXTERNO Y REGRESO A INICIO
private fun Context.startGameActivity(intent: Intent, hideIcon: Boolean = true) {
    val options =
        ActivityOptions.makeCustomAnimation(this, R.anim.game_launch_enter, R.anim.game_launch_hold)
    if (hideIcon && Build.VERSION.SDK_INT >= 33) {
        options.setSplashScreenStyle(android.window.SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
    }
    startActivity(intent, options.toBundle())
}

private fun markForHomeOnSuccessfulLaunch(context: Context, launch: () -> Unit): Boolean {
    val launched = runCatching(launch).isSuccess
    if (launched) {
        context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE).edit {
            putBoolean("return_home_after_external", true)
        }
    }
    return launched
}
// endregion
