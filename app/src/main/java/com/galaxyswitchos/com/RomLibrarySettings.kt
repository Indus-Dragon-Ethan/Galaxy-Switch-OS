package com.galaxyswitchos.com

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// BLOQUE: DATOS, CONSOLAS Y FORMATOS
internal class RomLibrarySettings(
    val consoles: List<String>,
    val openSetup: (String?) -> Unit,
    val scrapePending: () -> Unit,
    val holdsArrivals: Boolean,
    val dialogs: @Composable () -> Unit,
)

private val availableRomConsoles =
    listOf(
        "Magnavox Odyssey",
        "Atari 2600",
        "Atari 5200",
        "Atari 7800",
        "Atari Lynx",
        "Atari Jaguar",
        "Intellivision",
        "ColecoVision",
        "Vectrex",
        "Arcade / MAME",
        "Nintendo Entertainment System",
        "Super Nintendo",
        "Nintendo 64",
        "Game Boy",
        "Game Boy Color",
        "Game Boy Advance",
        "Virtual Boy",
        "Nintendo DS",
        "Nintendo 3DS",
        "GameCube",
        "Wii",
        "Wii U",
        "Nintendo Switch",
        "Sega SG-1000",
        "Sega Master System",
        "Sega Game Gear",
        "Sega Genesis / Mega Drive",
        "Sega CD / Mega-CD",
        "Sega 32X",
        "Sega Saturn",
        "Dreamcast",
        "PlayStation",
        "PlayStation 2",
        "PlayStation Portable",
        "PlayStation Vita",
        "PC Engine / TurboGrafx-16",
        "PC Engine CD",
        "Neo Geo",
        "Neo Geo Pocket",
        "Neo Geo Pocket Color",
        "WonderSwan",
        "WonderSwan Color",
        "MSX",
        "MSX2",
        "Commodore 64",
        "Amiga",
        "DOS / MS-DOS",
        "ScummVM",
        "Sharp X68000",
        "Pokémon mini",
        "Fairchild Channel F",
        "Odyssey² / Videopac",
    )

private fun romFormatsForConsole(console: String): List<String> =
    when {
        console.contains("Entertainment System") -> listOf(".nes", ".fds", ".unf", ".unif", ".zip")
        console.contains("Super Nintendo") -> listOf(".sfc", ".smc", ".fig", ".swc", ".zip")
        console.contains("Game Boy Advance") -> listOf(".gba", ".zip")
        console.contains("Game Boy Color") -> listOf(".gbc", ".gb", ".zip")
        console == "Game Boy" -> listOf(".gb", ".zip")
        console.contains("Nintendo DS") -> listOf(".nds", ".zip")
        console.contains("Nintendo 3DS") -> listOf(".3ds", ".cia", ".cxi")
        console.contains("Nintendo 64") -> listOf(".z64", ".n64", ".v64", ".zip")
        console.contains("GameCube") -> listOf(".iso", ".gcm", ".rvz", ".wbfs")
        console == "Wii" -> listOf(".iso", ".wbfs", ".rvz", ".wia")
        console.contains("Switch") -> listOf(".nsp", ".xci")
        console.contains("PlayStation 2") -> listOf(".iso", ".chd", ".cso", ".bin")
        console.contains("PlayStation Portable") -> listOf(".iso", ".cso", ".pbp")
        console.contains("PlayStation Vita") ->
            listOf(".psvita", ".dpt", ".vpk", ".pkg", ".mai", ".psv", ".vita", ".zip")
        console == "PlayStation" -> listOf(".cue", ".bin", ".chd", ".pbp", ".iso")
        console.contains("Dreamcast") -> listOf(".chd", ".cdi", ".gdi", ".cue", ".zip")
        console.contains("Saturn") -> listOf(".cue", ".bin", ".chd", ".iso")
        console.contains("Sega CD") -> listOf(".cue", ".bin", ".chd", ".iso")
        console.contains("Arcade") || console.contains("Neo Geo") -> listOf(".zip", ".7z", ".chd")
        console.contains("Atari") -> listOf(".a26", ".a52", ".a78", ".lnx", ".j64", ".zip")
        console.contains("Genesis") || console.contains("Mega Drive") ->
            listOf(".md", ".gen", ".smd", ".bin", ".zip")
        console.contains("Master System") || console.contains("Game Gear") ->
            listOf(".sms", ".gg", ".zip")
        console.contains("PC Engine") -> listOf(".pce", ".cue", ".chd", ".zip")
        console.contains("Commodore 64") -> listOf(".d64", ".t64", ".tap", ".crt", ".prg")
        console.contains("Amiga") -> listOf(".adf", ".adz", ".hdf", ".lha")
        console.contains("DOS") -> listOf(".zip", ".7z", ".cue", ".iso", ".img")
        else -> listOf(".rom", ".bin", ".zip", ".7z")
    }

private fun emulatorMatchesConsole(
    console: String,
    appLabel: String,
    packageName: String,
): Boolean {
    val app = "$appLabel $packageName".lowercase()
    val candidates =
        when {
            console.contains("GameCube") || console == "Wii" -> listOf("dolphin")
            console.contains("PlayStation 2") -> listOf("nethersx2", "aethersx2", "play!")
            console.contains("PlayStation Portable") -> listOf("ppsspp")
            console.contains("PlayStation Vita") -> listOf("vita3k")
            console.contains("Nintendo 3DS") -> listOf("azahar", "citra", "lime3ds")
            console.contains("Nintendo DS") -> listOf("drastic", "melonds")
            console.contains("Nintendo 64") -> listOf("m64plus", "mupen", "retroarch", "lemuroid")
            console.contains("PlayStation") ->
                listOf("duckstation", "epsxe", "retroarch", "lemuroid")
            console.contains("Dreamcast") -> listOf("redream", "flycast", "retroarch", "lemuroid")
            console.contains("Switch") -> listOf("eden", "yuzu", "sudachi", "suyu", "skyline")
            console.contains("Arcade") || console.contains("Neo Geo") ->
                listOf("mame", "fbneo", "retroarch", "lemuroid")
            else ->
                listOf(
                    "retroarch",
                    "lemuroid",
                    "nostalgia",
                    "nes.emu",
                    "snes9x",
                    "myboy",
                    "pizza boy",
                )
        }
    return candidates.any(app::contains)
}

// BLOQUE: ESTADO, GUARDADO Y EDICIÓN DE LA BIBLIOTECA ROM
@Composable
internal fun rememberRomLibrarySettings(onSaved: () -> Unit): RomLibrarySettings {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onRomsSaved by rememberUpdatedState(onSaved)
    val romPreferences = remember {
        context.getSharedPreferences("library_preferences", android.content.Context.MODE_PRIVATE)
    }
    var romConsoles by remember {
        mutableStateOf(romPreferences.getStringSet("consoles", emptySet()).orEmpty().toList())
    }
    var scrapeHidden by remember { mutableStateOf(false) }
    var scrapeRunning by remember { mutableStateOf(false) }
    var consoleNotice by remember { mutableStateOf<LoadingNotice?>(null) }
    var scrapeTargets by remember { mutableStateOf<List<AutomaticScrapeTarget>>(emptyList()) }
    var preparingScrape by remember { mutableStateOf(false) }
    var scrapeQuestion by remember { mutableStateOf(false) }
    var scrapeResult by remember { mutableStateOf<String?>(null) }
    var scrapeForce by remember { mutableStateOf(false) }
    var manualIconsAfterScrape by remember { mutableStateOf(false) }
    var manualIconTargets by remember { mutableStateOf<List<AutomaticScrapeTarget>>(emptyList()) }
    var manualIconTotal by remember { mutableIntStateOf(0) }
    var manualIconSaved by remember { mutableStateOf(false) }
    var consolesForArtwork by remember { mutableStateOf<List<String>>(emptyList()) }
    var consoleArtworkTargets by remember { mutableStateOf<List<String>>(emptyList()) }
    var consoleArtworkQuestion by remember { mutableStateOf(false) }
    var editingConsoleArtwork by remember { mutableStateOf(false) }
    fun offerConsoleArtwork() {
        consoleArtworkTargets = consolesForArtwork.filter {
            LauncherItemMetadata.artworkUri(context, "console:" + it) == null
        }
        consoleArtworkQuestion = consoleArtworkTargets.isNotEmpty()
    }
    fun nextConsoleArtwork() {
        editingConsoleArtwork = false
        consoleArtworkTargets = consoleArtworkTargets.drop(1)
        consoleArtworkQuestion = consoleArtworkTargets.isNotEmpty()
    }
    fun startManualIcons() {
        manualIconTargets = scrapeTargets
        manualIconTotal = scrapeTargets.size
        manualIconSaved = false
    }
    fun offerScrape(
        console: String? = null,
        reportEmpty: Boolean = true,
        newConsole: String? = null,
    ) {
        if (scrapeRunning) {
            scrapeHidden = false
            return
        }
        preparingScrape = true
        scope.launch {
            try {
                val targets =
                    configuredScrapeTargets(context).filter { console == null || it.console == console }
                consolesForArtwork =
                    (targets.map { it.console } + listOfNotNull(console, newConsole))
                        .distinct()
                        .filter { it.isNotBlank() }
                scrapeForce = console != null
                scrapeTargets =
                    if (scrapeForce) targets
                    else
                        AutomaticConsoleScraper.pending(
                            context,
                            targets,
                            AutomaticConsoleScraper.providers(context),
                        )
                if (scrapeTargets.isEmpty()) {
                    if (reportEmpty)
                        scrapeResult =
                            if (console != null) "No se encontraron ROMs en esta consola."
                            else "No hay ROMs pendientes de scrapeo."
                    else if (newConsole != null) offerConsoleArtwork()
                } else scrapeQuestion = true
            } finally {
                preparingScrape = false
            }
        }
    }
    fun offerAutomaticScrape() {
        LauncherAudio.claimAction()
        offerScrape()
    }
    fun startAutomaticScrape() {
        if (scrapeRunning) return
        LauncherAudio.claimAction()
        scrapeQuestion = false
        if (manualIconsAfterScrape && AutomaticConsoleScraper.providers(context).isEmpty()) {
            scrapeResult =
                "Selección de iconos terminada. Las fuentes automáticas se pueden configurar en Cuentas."
            startManualIcons()
            return
        }
        scrapeHidden = false
        scrapeRunning = true
        consoleNotice =
            LoadingNotice(
                "Agregando " + scrapeTargets.map { it.console }.distinct().joinToString(", "),
                "Preparando las fuentes configuradas…",
                0f,
            )
        scope.launch {
            try {
                scrapeResult =
                    AutomaticConsoleScraper.run(
                        context,
                        scrapeTargets,
                        AutomaticConsoleScraper.providers(context),
                        force = scrapeForce,
                    ) {
                        consoleNotice = it
                    }
                onRomsSaved()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                scrapeResult = e.message ?: "No se pudo completar el scrapeo."
            } finally {
                scrapeRunning = false
                consoleNotice = null
            }
            if (manualIconsAfterScrape) startManualIcons()
        }
    }
    var showRomSetup by remember { mutableStateOf(false) }
    var setupConsole by remember { mutableStateOf<String?>(null) }
    var romDirectories by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedEmulator by remember { mutableStateOf("") }
    var emulatorOptions by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    fun refreshEmulators() {
        val manager = context.packageManager
        emulatorOptions = manager
            .queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                0,
            )
            .map { info ->
                info.activityInfo.packageName to info.loadLabel(manager).toString()
            }
            .distinctBy { it.first }
            .filter { it.first != context.packageName }
            .sortedBy { it.second.lowercase() }
    }
    val compatibleEmulators =
        remember(setupConsole, emulatorOptions) {
            setupConsole
                ?.let { console ->
                    emulatorOptions.filter { (packageName, label) ->
                        emulatorMatchesConsole(console, label, packageName)
                    }
                }
                .orEmpty()
        }
    fun openRomSetup(console: String? = null) {
        LauncherAudio.play(context, LauncherSound.WINDOW, fallback = LauncherSound.CONFIRM)
        refreshEmulators()
        setupConsole = console
        romDirectories =
            console
                ?.let {
                    romPreferences.getStringSet("rom_dirs_$it", emptySet()).orEmpty().toList()
                }
                .orEmpty()
        selectedEmulator =
            console
                ?.let {
                    romPreferences.getString("emulator_$it", "")
                }
                .orEmpty().takeIf { saved -> emulatorOptions.any { it.first == saved } }.orEmpty()
        showRomSetup = true
    }
    fun selectSetupConsole(console: String) {
        setupConsole = console
        romDirectories =
            romPreferences.getStringSet("rom_dirs_$console", emptySet()).orEmpty().toList()
        selectedEmulator = romPreferences.getString("emulator_$console", "").orEmpty()
            .takeIf { saved -> emulatorOptions.any { it.first == saved } }.orEmpty()
    }
    // Check the synchronous commit result on an IO thread before reporting the save as complete.
    @android.annotation.SuppressLint("UseKtx")
    fun saveRomSetup() {
        val console = setupConsole ?: return
        if (consoleNotice != null) return
        if (LauncherAudio.track(context, LauncherSound.LOADING) != null) LauncherAudio.claimAction()
        val nextConsoles = (romConsoles + console).distinct()
        val directories = romDirectories.toSet()
        val emulator = selectedEmulator
        consoleNotice =
            LoadingNotice(
                if (console in romConsoles) "Guardando consola" else "Agregando consola",
                "Guardando la configuración de " + console + "…",
                0f,
            )
        scope.launch {
            var written = false
            try {
                withContext(Dispatchers.IO) {
                    val editor = romPreferences.edit()
                    editor.putStringSet("consoles", nextConsoles.toSet())
                    editor.putStringSet("rom_dirs_" + console, directories)
                    editor.putString("emulator_" + console, emulator)
                    check(editor.commit()) { "No se pudo guardar la configuración de la consola." }
                }
                written = true
                consoleNotice =
                    LoadingNotice(
                        "Cargando biblioteca",
                        "Buscando los juegos de las consolas configuradas…",
                    )
                invalidateLibraryEntries()
                preloadLibraryEntries(context)
                consoleNotice =
                    LoadingNotice(
                        "Consola preparada",
                        "Aplicando los cambios de la biblioteca…",
                        1f,
                    )
                LauncherAudio.play(context, LauncherSound.SAVE)
                onRomsSaved()
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                    romConsoles = nextConsoles
                    showRomSetup = false
                }
                offerScrape(reportEmpty = false, newConsole = console)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (written) {
                    romConsoles = nextConsoles
                    showRomSetup = false
                    onRomsSaved()
                }
                android.widget.Toast.makeText(
                        context,
                        if (written)
                            "La consola se guardó, pero no se pudo completar la lectura de la biblioteca."
                        else e.message ?: "No se pudo guardar la consola.",
                        android.widget.Toast.LENGTH_LONG,
                    )
                    .show()
            } finally {
                consoleNotice = null
            }
        }
    }
    var consoleToDelete by remember { mutableStateOf<String?>(null) }
    fun deleteSetupConsole(console: String) {
        if (consoleNotice != null) return
        if (LauncherAudio.track(context, LauncherSound.LOADING) != null) LauncherAudio.claimAction()
        scope.launch {
            consoleNotice =
                LoadingNotice(
                    "Eliminando consola",
                    "Eliminando la configuración, las ROMs del catálogo y sus elementos extraídos…",
                )
            try {
                removeConsoleFromLauncher(context, console)
                romConsoles = romConsoles - console
                showRomSetup = false
                onRomsSaved()
            } finally {
                consoleNotice = null
            }
        }
    }
    val directoryPicker =
        rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocumentTree()) {
            uri ->
            if (uri != null && uri.toString() !in romDirectories) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
                romDirectories = romDirectories + uri.toString()
            }
        }

    val hideScrape = rememberBackgroundScrape(2001, { if (scrapeRunning && scrapeHidden) consoleNotice else null }) {
        scrapeHidden = true
    }
    val holdsArrivals = preparingScrape || consoleNotice != null || scrapeQuestion || scrapeRunning ||
        manualIconTargets.isNotEmpty() || scrapeResult != null || consoleArtworkQuestion || editingConsoleArtwork
    return RomLibrarySettings(romConsoles, ::openRomSetup, ::offerAutomaticScrape, holdsArrivals) {
        if (showRomSetup && manualIconTargets.isEmpty() && !editingConsoleArtwork) {
            ConsoleSetupWindow(
                console = setupConsole,
                consoles = availableRomConsoles,
                formats = setupConsole?.let { romFormatsForConsole(it).joinToString() }.orEmpty(),
                emulators = compatibleEmulators,
                emulator = selectedEmulator,
                directories = romDirectories,
                editing = setupConsole in romConsoles,
                onConsole = ::selectSetupConsole,
                onEmulator = { selectedEmulator = it },
                onAddDirectory = { directoryPicker.launch(null) },
                onScrape = { console -> offerScrape(console) },
                onRemoveDirectory = { directory -> romDirectories = romDirectories - directory },
                onSave = ::saveRomSetup,
                onDelete = { consoleToDelete = setupConsole },
                onDismiss = { showRomSetup = false },
            )
        }
        val pendingDeletion = consoleToDelete
        if (pendingDeletion != null) {
            LoadingNoticeWindow(
                notice = LoadingNotice("¿Quieres eliminar la consola $pendingDeletion?", ""),
                dismissText = "Cancelar",
                confirmText = "Aceptar",
                onDismiss = { consoleToDelete = null },
                onConfirm = {
                    if (consoleToDelete == pendingDeletion) {
                        consoleToDelete = null
                        deleteSetupConsole(pendingDeletion)
                    }
                },
            )
        } else if (consoleNotice != null) {
            if (!scrapeHidden || !scrapeRunning)
                LoadingNoticeWindow(
                    consoleNotice!!,
                    onHide = if (scrapeRunning) hideScrape else null,
                )
        } else if (scrapeQuestion) {
            val consoles = scrapeTargets.map { it.console }.distinct().size
            LoadingNoticeWindow(
                LoadingNotice(
                    "¿Cómo quieres scrapear?",
                    "Hay " +
                        scrapeTargets.size +
                        " ROMs pendientes de " +
                        consoles +
                        " consola(s). El modo manual completa los datos con las fuentes configuradas y después permite elegir el icono o grid de cada ROM, una por una.",
                ),
                onConfirm = {
                    manualIconsAfterScrape = false
                    startAutomaticScrape()
                },
                onDismiss = { scrapeQuestion = false },
                confirmText = "Scrapear automáticamente",
                secondaryText = "Elegir iconos manualmente",
                onSecondary = {
                    manualIconsAfterScrape = true
                    startAutomaticScrape()
                },
            )
        } else if (manualIconTargets.isNotEmpty()) {
            val target = manualIconTargets.first()
            key(target.id) {
                GameArtworkWindow(
                    LauncherItemDetails(
                        target.id,
                        LauncherItemMetadata.title(context, target.id, target.title),
                        console = target.console,
                    ),
                    onSaved = { manualIconSaved = true },
                    onDismiss = {
                        manualIconTargets =
                            if (manualIconSaved) manualIconTargets.drop(1) else emptyList()
                        manualIconSaved = false
                        if (manualIconTargets.isEmpty()) onRomsSaved()
                    },
                    iconOnly = true,
                    selectionProgress =
                        "ROM " +
                            (manualIconTotal - manualIconTargets.size + 1) +
                            " de " +
                            manualIconTotal +
                            " · " +
                            target.console,
                )
            }
        } else if (scrapeResult != null) {
            LoadingNoticeWindow(
                LoadingNotice("Scrapeo finalizado", scrapeResult!!),
                onConfirm = {
                    scrapeResult = null
                    offerConsoleArtwork()
                },
                confirmText = "Aceptar",
            )
        } else if (consoleArtworkQuestion && consoleArtworkTargets.isNotEmpty()) {
            val console = consoleArtworkTargets.first()
            LoadingNoticeWindow(
                LoadingNotice(
                    "¿Elegir imagen de consola?",
                    "Elige manualmente un icono o grid para " +
                        console +
                        ". Se mostrará en su casilla de Biblioteca de ROMs. Puedes usar el scrapeo o una imagen del dispositivo.",
                ),
                onConfirm = {
                    consoleArtworkQuestion = false
                    editingConsoleArtwork = true
                },
                onDismiss = { nextConsoleArtwork() },
                confirmText = "Elegir imagen",
            )
        } else if (editingConsoleArtwork && consoleArtworkTargets.isNotEmpty()) {
            val console = consoleArtworkTargets.first()
            key("console:" + console) {
                GameArtworkWindow(
                    LauncherItemDetails("console:" + console, console),
                    onSaved = {},
                    onDismiss = { nextConsoleArtwork() },
                    iconOnly = true,
                )
            }
        }
    }
}

// BLOQUE: CONTROLES VISUALES DE LA BIBLIOTECA ROM
@Composable
internal fun RomLibraryControls(
    romSettings: RomLibrarySettings,
    outlineColor: Color,
    consoleRows: List<String>,
    consoleColumns: Int,
    romGridState: LazyGridState,
    settingsContentFocused: Boolean,
    focusedScrapePending: Boolean,
    focusedRomConsole: String?,
    focusedAddConsole: Boolean,
    scrapePendingFocusRequester: FocusRequester,
    romConsoleFocusRequesters: List<FocusRequester>,
    addConsoleFocusRequester: FocusRequester,
    settleConsoleViewport: suspend (Int) -> Unit,
    onScrapeFocused: () -> Unit,
    onConsoleFocused: (String) -> Unit,
    onConsoleClicked: (String) -> Unit,
    onAddFocused: () -> Unit,
    onAddClicked: () -> Unit,
) {
    val u = designUnit()
    val consoleTileShape =
        androidx.compose.foundation.shape.GenericShape { size, _ ->
            val radius = size.minDimension * 25f / 384f
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    androidx.compose.ui.geometry.Rect(
                        androidx.compose.ui.geometry.Offset.Zero,
                        size,
                    ),
                    androidx.compose.ui.geometry.CornerRadius(radius),
                )
            )
        }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        SettingsSectionText("Consolas agregadas", Modifier.weight(1f))
        val scrapeFocused = focusedScrapePending && settingsContentFocused
        val scrapeInk = readableAccent(outlineColor, MaterialTheme.colorScheme.surface)
        Row(
            modifier =
                Modifier.height((72 * u).dp)
                    .focusRequester(scrapePendingFocusRequester)
                    .controllerState("settings-scrape-pending", scrapeFocused)
                    .onFocusChanged {
                        if (it.isFocused) {
                            onScrapeFocused()
                        }
                    }
                    .launcherFocusBorder(scrapeFocused, outlineColor, (10*u).dp)
                    .background(outlineColor.copy(alpha = .09f), launcherActionShape())
                    .launcherClickable(onClick = romSettings.scrapePending)
                    .padding(horizontal = (20 * u).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((12 * u).dp),
        ) {
            androidx.compose.foundation.Canvas(Modifier.size((28 * u).dp)) {
                val stroke = size.width * .085f
                val inset = size.width * .18f
                drawArc(
                    scrapeInk,
                    40f,
                    240f,
                    false,
                    androidx.compose.ui.geometry.Offset(inset, inset),
                    androidx.compose.ui.geometry.Size(
                        size.width - 2 * inset,
                        size.height - 2 * inset,
                    ),
                    style =
                        androidx.compose.ui.graphics.drawscope.Stroke(
                            stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        ),
                )
                val arrow =
                    androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width * .54f, size.height * .04f)
                        lineTo(size.width * .65f, size.height * .23f)
                        lineTo(size.width * .43f, size.height * .27f)
                    }
                drawPath(
                    arrow,
                    scrapeInk,
                    style =
                        androidx.compose.ui.graphics.drawscope.Stroke(
                            stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            join = androidx.compose.ui.graphics.StrokeJoin.Round,
                        ),
                )
            }
            Text(
                "Scrapear ROMs pendientes",
                fontSize = (28 * u).designSp(),
                lineHeight = (34 * u).designSp(),
                maxLines = 1,
                color = scrapeInk,
            )
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val rows = consoleRows.size / consoleColumns + 1
        val ringSpace = LauncherFocusGap + LauncherFocusStroke
        val tile = (maxWidth - ringSpace*2 - 8.dp * (consoleColumns - 1)) / consoleColumns
        LazyVerticalGrid(
        columns = GridCells.Fixed(consoleColumns),
        state = romGridState,
        modifier = Modifier.fillMaxWidth().height((tile * rows + 8.dp * (rows - 1) + ringSpace*2).coerceAtMost(240.dp)),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(ringSpace),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        gridItems(consoleRows, key = { it }) { console ->
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .aspectRatio(1f)
                        .background(
                            androidx.compose.ui.graphics.lerp(
                                MaterialTheme.colorScheme.surface,
                                MaterialTheme.colorScheme.onSurface,
                                .065f,
                            ),
                            consoleTileShape,
                        )
                        .drawWithContent {
                            drawContent()
                            if (settingsContentFocused && focusedRomConsole == console) drawNavigationRing(outlineColor, size.minDimension * 25f / 384f)
                        }
                        .clip(consoleTileShape)
                        .controllerState(
                            "settings-console-" + consoleRows.indexOf(console),
                            focusedRomConsole == console && settingsContentFocused,
                        )
                        .revealOnFocus { settleConsoleViewport(consoleRows.indexOf(console)) }
                        .focusRequester(romConsoleFocusRequesters[consoleRows.indexOf(console)])
                        .onFocusChanged {
                            if (it.isFocused) {
                                onConsoleFocused(console)
                            }
                        }
                        .launcherClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            onConsoleClicked(console)
                        },
                contentAlignment = Alignment.Center,
            ) {
                val consoleImage = rememberLauncherArtwork("console:" + console, null)
                if (consoleImage != null) {
                    Image(
                        consoleImage,
                        "Imagen de " + console,
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Text(
                        console,
                        modifier = Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
        item(key = "add-console") {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .aspectRatio(1f)
                        .background(
                            androidx.compose.ui.graphics.lerp(
                                MaterialTheme.colorScheme.surface,
                                MaterialTheme.colorScheme.onSurface,
                                .065f,
                            ),
                            consoleTileShape,
                        )
                        .drawWithContent {
                            drawContent()
                            if (settingsContentFocused && focusedAddConsole) drawNavigationRing(outlineColor, size.minDimension * 25f / 384f)
                        }
                        .clip(consoleTileShape)
                        .controllerState(
                            "settings-add-console",
                            focusedAddConsole && settingsContentFocused,
                        )
                        .revealOnFocus { settleConsoleViewport(consoleRows.size) }
                        .focusRequester(addConsoleFocusRequester)
                        .onFocusChanged {
                            if (it.isFocused) {
                                onAddFocused()
                            }
                        }
                        .launcherClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            onAddClicked()
                        },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "+",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    }
}
