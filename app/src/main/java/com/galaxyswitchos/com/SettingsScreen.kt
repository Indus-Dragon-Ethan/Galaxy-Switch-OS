package com.galaxyswitchos.com

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// BLOQUE: CONFIGURACIÓN PARTE 1: CATEGORÍAS Y OPCIONES
private val settingsCategories =
    listOf(
        "Conectividad",
        "Cuentas",
        "Apariencia",
        "Biblioteca de ROMs",
        "Mis temas",
        "Fuentes RSS",
        "Pantalla de bloqueo",
        "Memoria",
        "Sonido",
        "Actualizaciones",
    )
private val themeOptions =
    listOf(
        "light" to "Claro",
        "dark" to "Oscuro",
        "system" to "Sistema",
    )

// BLOQUE: PANTALLA DE CONFIGURACIÓN Y NAVEGACIÓN
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    outlineColor: Color,
    onOutlineColorChange: (Color?) -> Unit,
    hasWallpaper: Boolean,
    onPickWallpaper: () -> Unit,
    onRemoveWallpaper: () -> Unit,
    onBack: () -> Unit,
    onRomsSaved: () -> Unit,
    sharedRomSettings: RomLibrarySettings? = null,
    temporaryTransparencyEnabled: Boolean = false,
    onTemporaryTransparencyChange: (Boolean) -> Unit = {},
    useGameHeroes: Boolean = false,
    onUseGameHeroesChange: (Boolean) -> Unit = {},
    showChrome: Boolean = true,
    hasProfileImage: Boolean = false,
    onPickProfileImage: () -> Unit = {},
    onRemoveProfileImage: () -> Unit = {},
) {
    val u = designUnit()
    val settingsScroll = rememberScrollState()
    val context = LocalContext.current
    val panelPrefs = remember(context) { context.getSharedPreferences("launcher_preferences", android.content.Context.MODE_PRIVATE) }
    var storePicker by remember { mutableStateOf(false) }
    var storeName by remember { mutableStateOf(panelPrefs.getString("store_package", null)?.let { pkg ->
        runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg,0)).toString() }.getOrNull()
    }) }
    var dynamicCards by remember { mutableStateOf(panelPrefs.getBoolean("dynamic_notice_cards", true)) }
    val storeFocus = remember { FocusRequester() }
    val cardsFocus = remember { FocusRequester() }
    fun toggleCards() {
        dynamicCards = !dynamicCards
        panelPrefs.edit().putBoolean("dynamic_notice_cards",dynamicCards).apply()
    }

    val scope = rememberCoroutineScope()
    val romSettings = sharedRomSettings ?: rememberRomLibrarySettings(onRomsSaved)
    val romConsoles = romSettings.consoles
    // BLOQUE PROVISIONAL: MUESTRAS PERSISTENTES DE LAS VENTANAS DE AVISO.
    val currentThemeLabel =
        when (themeMode) {
            "dark" -> "Modo oscuro"
            "light" -> "Modo claro"
            else -> "Sincronizado con Android"
        }
    var accountPage by remember { mutableStateOf<String?>(null) }
    var updatesDetails by remember { mutableStateOf(false) }
    val accountsFocus = remember { FocusRequester() }
    val permissionFocus = remember { FocusRequester() }
    val updatesDetailsFocus = remember { FocusRequester() }
    var permissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val soundFocus = remember { FocusRequester() }
    var focusedSoundAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val accountNavigation = remember { AccountControllerNavigation() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (!imeVisible && imeWasVisible) accountNavigation.finishEditing()
        imeWasVisible = imeVisible
    }
    var selectedCategory by remember { mutableIntStateOf(0) }
    var selectedThemeOption by remember {
        mutableIntStateOf(themeOptions.indexOfFirst { it.first == themeMode }.coerceAtLeast(0))
    }
    var settingsContentFocused by remember { mutableStateOf(false) }
    var focusedAppearanceControl by remember { mutableStateOf<String?>(null) }
    var focusedRomConsole by remember { mutableStateOf<String?>(null) }
    var focusedAddConsole by remember { mutableStateOf(false) }
    val categoriesListState = rememberLazyListState()
    val categoryFocusers = remember { List(settingsCategories.size) { FocusRequester() } }
    val themeFocusRequesters = remember { themeOptions.map { FocusRequester() } }
    val wallpaperFocusRequester = remember { FocusRequester() }
    val removeWallpaperFocusRequester = remember { FocusRequester() }
    val transparencyFocusRequester = remember { FocusRequester() }
    val heroWallpaperFocusRequester = remember { FocusRequester() }
    val profileFocusRequesters = remember { List(2) { FocusRequester() } }
    val consoleColumns = 5
    val consoleRows = romConsoles.toList()
    val romConsoleFocusRequesters =
        remember(consoleRows) { List(consoleRows.size) { FocusRequester() } }
    val addConsoleFocusRequester = remember { FocusRequester() }
    val scrapePendingFocusRequester = remember { FocusRequester() }
    var focusedScrapePending by remember { mutableStateOf(false) }
    val romGridState = rememberLazyGridState()
    var romNavigationJob by remember { mutableStateOf<Job?>(null) }
    var categoryNavigationJob by remember { mutableStateOf<Job?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            romNavigationJob?.cancel()
            categoryNavigationJob?.cancel()
        }
    }
    val nameFocus = remember { FocusRequester() }
    var profileName by remember { mutableStateOf(panelPrefs.getString(PANEL_PROFILE_NAME, "Jugador").orEmpty()) }
    var editName by remember { mutableStateOf(false) }
    if (editName) {
        var draft by remember { mutableStateOf(profileName) }
        LauncherPrompt({ editName = false }, title = { Text("Nombre de usuario") }, text = {
            androidx.compose.material3.OutlinedTextField(draft, { draft = it.take(40) }, singleLine = true, label = { Text("Nombre") })
        }, confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy((12*u).dp)) {
                androidx.compose.material3.TextButton(onClick = { editName = false }) { Text("Atrás") }
                androidx.compose.material3.TextButton(enabled = draft.isNotBlank(), onClick = {
                    profileName = draft.trim()
                    panelPrefs.edit().putString(PANEL_PROFILE_NAME, profileName).apply()
                    editName = false
                }) { Text("Guardar") }
            }
        })
    }
    var customEditor by remember { mutableStateOf(false) }
    var customColor by remember { mutableStateOf(Color(panelPrefs.getInt("custom_outline_sample", 0xFFE96D43.toInt()))) }
    fun chooseOutline(label: String, color: Color?) {
        if (label == "Personalizado") customEditor = true else onOutlineColorChange(color)
    }
    if (customEditor) {
        var hex by remember { mutableStateOf("%06X".format(customColor.toArgb() and 0xFFFFFF)) }
        val parsed = hex.takeIf { it.length == 6 }?.toIntOrNull(16)
        androidx.compose.ui.window.Dialog(onDismissRequest = { customEditor = false }) {
            Column(Modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Color personalizado", style = MaterialTheme.typography.titleMedium)
                androidx.compose.material3.OutlinedTextField(hex, { value ->
                    hex = value.removePrefix("#").filter { it in "0123456789abcdefABCDEF" }.take(6)
                }, singleLine = true, label = { Text("Código hexadecimal") },
                    trailingIcon = { if (parsed != null) Box(Modifier.size(24.dp).background(Color(parsed or 0xFF000000.toInt()), CircleShape)) })
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.TextButton(onClick = { customEditor = false }) { Text("Atrás") }
                    androidx.compose.material3.Button(enabled = parsed != null, onClick = {
                        parsed?.let {
                            customColor = Color(it or 0xFF000000.toInt())
                            panelPrefs.edit().putInt("custom_outline_sample", customColor.toArgb()).apply()
                            onOutlineColorChange(customColor)
                        }
                        customEditor = false
                    }) { Text("Aplicar") }
                }
            }
        }
    }
    val outlineColorOptions =
        listOf(
            "Azul" to null,
            "Rojo" to Color(0xFFE53935),
            "Verde" to Color(0xFF2EAD54),
            "Amarillo" to Color(0xFFFFC107),
            "Cian" to Color(0xFF00ACC1),
            "Morado" to Color(0xFF8B5CF6),
            "Monocromo" to (if (MaterialTheme.colorScheme.surface.luminance() < .5f) Color.White else Color.Black),
            "Multicolor" to PanelSpectrumAccent,
            "Personalizado" to customColor,
        )
    val outlineFocusRequesters = remember { List(outlineColorOptions.size) { FocusRequester() } }

    suspend fun settleConsoleViewport(index: Int) {
        if (index !in 0..romConsoles.size) return
        val lastRow = romConsoles.size / consoleColumns
        val first = index == 0 || (lastRow > 0 && index / consoleColumns == 0)
        val last = index == romConsoles.size || (lastRow > 0 && index / consoleColumns == lastRow)
        when {
            first -> {
                romGridState.revealGridItem(0, consoleColumns)
                settingsScroll.animateScrollTo(0)
            }
            last -> {
                romGridState.revealGridItem(romConsoles.size, consoleColumns)
                settingsScroll.animateScrollTo(settingsScroll.maxValue)
            }
        }
    }

    fun focusRomConsoleAt(index: Int) {
        if (index !in 0..romConsoles.size) return
        settingsContentFocused = true
        focusedScrapePending = false
        focusedRomConsole = romConsoles.getOrNull(index)
        focusedAddConsole = index == romConsoles.size
        romNavigationJob?.cancel()
        romNavigationJob = scope.launch {
            val visible = romGridState.layoutInfo.visibleItemsInfo.any { it.index == index }
            if (!visible) romGridState.scrollToItem(index)
            withFrameNanos {}
            if (index == romConsoles.size) addConsoleFocusRequester.requestFocus()
            else romConsoleFocusRequesters[index].requestFocus()
        }
    }

    fun focusAppearanceControl(id: String) {
        settingsContentFocused = true
        focusedAppearanceControl = id
        when {
            id.startsWith("theme:") ->
                themeFocusRequesters[
                        themeOptions.indexOfFirst { "theme:" + it.first == id }.coerceAtLeast(0)]
                    .requestFocus()
            id.startsWith("outline:") ->
                outlineFocusRequesters[
                        outlineColorOptions
                            .indexOfFirst { "outline:" + it.first == id }
                            .coerceAtLeast(0)]
                    .requestFocus()
            id == "store" -> storeFocus.requestFocus()
            id == "notice-colors" -> cardsFocus.requestFocus()
            id == "hero-wallpaper" -> heroWallpaperFocusRequester.requestFocus()
            id == "wallpaper" -> wallpaperFocusRequester.requestFocus()
            id == "remove-wallpaper" -> removeWallpaperFocusRequester.requestFocus()
            id == "temporary-transparency" -> transparencyFocusRequester.requestFocus()
            id == "profile-name" -> nameFocus.requestFocus()
            id == "profile-image" -> profileFocusRequesters[0].requestFocus()
            id == "remove-profile-image" -> profileFocusRequesters[1].requestFocus()
        }
    }

    @Composable
    fun AppearanceAction(label: String, id: String, requester: FocusRequester, action: () -> Unit) {
        val focused = settingsContentFocused && focusedAppearanceControl == id
        androidx.compose.material3.TextButton(
            onClick = { settingsContentFocused = true; focusedAppearanceControl = id; action() },
            modifier = Modifier.height((72*u).dp).focusRequester(requester).revealOnFocus()
                .controllerState("settings-$id", focused)
                .onFocusChanged { if (it.isFocused) { settingsContentFocused = true; focusedAppearanceControl = id } }
                .launcherFocusBorder(focused, outlineColor, (10*u).dp),
            shape = launcherActionShape(), colors = launcherActionColors(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = (28*u).dp),
        ) { Text(label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
    }


    fun focusSelectedSettingsControl(): Boolean {
        categoryNavigationJob?.cancel()
        when (settingsCategories[selectedCategory]) {
            "Cuentas" -> {
                settingsContentFocused = true
                accountsFocus.requestFocus()
            }
            "Actualizaciones" -> {
                settingsContentFocused = true
                if (updatesDetails) updatesDetailsFocus.requestFocus() else permissionFocus.requestFocus()
            }
            "Sonido" -> {
                settingsContentFocused = true
                soundFocus.requestFocus()
            }
            "Apariencia" ->
                focusAppearanceControl("wallpaper")
            "Biblioteca de ROMs" -> focusRomConsoleAt(0)
        }
        return true
    }

    fun activateSettingsControl(): Boolean {
        if (!settingsContentFocused) return focusSelectedSettingsControl()
        categoryNavigationJob?.cancel()
        romNavigationJob?.cancel()
        when (settingsCategories[selectedCategory]) {
            "Cuentas" -> accountNavigation.activate()
            "Actualizaciones" -> permissionAction?.invoke()
            "Sonido" -> focusedSoundAction?.invoke()
            "Apariencia" ->
                when {
                    focusedAppearanceControl?.startsWith("theme:") == true ->
                        onThemeModeChange(focusedAppearanceControl!!.substringAfter(':'))
                    focusedAppearanceControl?.startsWith("outline:") == true ->
                        outlineColorOptions
                            .firstOrNull { "outline:" + it.first == focusedAppearanceControl }
                            ?.let { chooseOutline(it.first, it.second) }
                    focusedAppearanceControl == "hero-wallpaper" ->
                        onUseGameHeroesChange(!useGameHeroes)
                    focusedAppearanceControl == "store" -> storePicker = true
                    focusedAppearanceControl == "notice-colors" -> toggleCards()
                    focusedAppearanceControl == "wallpaper" -> onPickWallpaper()
                    focusedAppearanceControl == "remove-wallpaper" -> onRemoveWallpaper()
                    focusedAppearanceControl == "temporary-transparency" ->
                        onTemporaryTransparencyChange(!temporaryTransparencyEnabled)
                    focusedAppearanceControl == "profile-name" -> editName = true
                    focusedAppearanceControl == "profile-image" -> onPickProfileImage()
                    focusedAppearanceControl == "remove-profile-image" -> {
                        onRemoveProfileImage()
                        focusAppearanceControl("profile-image")
                    }
                }
            "Biblioteca de ROMs" ->
                if (focusedScrapePending) romSettings.scrapePending()
                else romSettings.openSetup(focusedRomConsole)
        }
        return true
    }

    LaunchedEffect(selectedCategory) {
        settingsScroll.scrollTo(0)
        if (settingsCategories[selectedCategory] == "Biblioteca de ROMs")
            romGridState.scrollToItem(0)
    }
    LaunchedEffect(themeMode) {
        selectedThemeOption = themeOptions.indexOfFirst { it.first == themeMode }.coerceAtLeast(0)
    }
    LaunchedEffect(Unit) {
        categoryFocusers.first().requestFocus()
    }

    val controllerKeys = Modifier.controllerKeyInput { event ->
        if (accountNavigation.isEditing) {
            if (event.key in setOf(Key.ButtonB, Key.Back, Key.Escape)) {
                if (event.type == KeyEventType.KeyDown) {
                    accountNavigation.finishEditing()
                    keyboard?.hide()
                }
                true
            } else false
        } else if (event.type != KeyEventType.KeyDown) {
            false
        } else if (event.key in setOf(Key.ButtonB, Key.Back, Key.Escape)) {
            if (settingsCategories[selectedCategory] == "Cuentas" && accountPage != null) {
                accountPage = null
                scope.launch {
                    withFrameNanos {}
                    accountsFocus.requestFocus()
                }
            } else if (settingsCategories[selectedCategory] == "Actualizaciones" && updatesDetails) {
                updatesDetails = false
                scope.launch {
                    withFrameNanos {}
                    updatesDetailsFocus.requestFocus()
                }
            } else if (settingsContentFocused) {
                settingsContentFocused = false
                focusedAppearanceControl = null
                focusedRomConsole = null
                focusedAddConsole = false
                categoryFocusers[selectedCategory].requestFocus()
            } else onBack()
            true
        } else if (settingsContentFocused && settingsCategories[selectedCategory] == "Sonido") {
            false
        } else if (settingsContentFocused && settingsCategories[selectedCategory] == "Cuentas") {
            when (event.key) {
                Key.DirectionLeft,
                Key.DirectionRight,
                Key.DirectionUp,
                Key.DirectionDown -> {
                    val direction =
                        when (event.key) {
                            Key.DirectionLeft -> ControllerDirection.LEFT
                            Key.DirectionRight -> ControllerDirection.RIGHT
                            Key.DirectionUp -> ControllerDirection.UP
                            else -> ControllerDirection.DOWN
                        }
                    if (!accountNavigation.move(direction)) {
                        settingsContentFocused = false
                        categoryFocusers[selectedCategory].requestFocus()
                    }
                    true
                }
                Key.ButtonA,
                Key.Enter,
                Key.DirectionCenter -> accountNavigation.activate()
                else -> false
            }
        } else if (
            settingsContentFocused &&
                settingsCategories[selectedCategory] == "Apariencia" &&
                event.key in
                    setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
        ) {
            val direction =
                when (event.key) {
                    Key.DirectionLeft -> ControllerDirection.LEFT
                    Key.DirectionRight -> ControllerDirection.RIGHT
                    Key.DirectionUp -> ControllerDirection.UP
                    else -> ControllerDirection.DOWN
                }
            val rows = buildList<List<String>> {
                add(if (hasWallpaper) listOf("wallpaper","remove-wallpaper") else listOf("wallpaper"))
                add(listOf("hero-wallpaper"))
                add(themeOptions.map { "theme:" + it.first })
                add(outlineColorOptions.map { "outline:" + it.first })
                add(listOf("temporary-transparency"))
                add(listOf("profile-name"))
                add(if (hasProfileImage) listOf("profile-image","remove-profile-image") else listOf("profile-image"))
                add(listOf("store"))
                add(listOf("notice-colors"))
            }
            val row = rows.indexOfFirst { focusedAppearanceControl in it }.coerceAtLeast(0)
            val col = rows[row].indexOf(focusedAppearanceControl).coerceAtLeast(0)
            val target = when (direction) {
                ControllerDirection.LEFT -> rows[row].getOrNull(col-1)
                ControllerDirection.RIGHT -> rows[row].getOrNull(col+1)
                ControllerDirection.UP -> rows.getOrNull(row-1)?.let { it[col.coerceAtMost(it.lastIndex)] }
                ControllerDirection.DOWN -> rows.getOrNull(row+1)?.let { it[col.coerceAtMost(it.lastIndex)] }
            }
            if (target != null) focusAppearanceControl(target)
            else if (direction == ControllerDirection.LEFT) {
                settingsContentFocused = false
                focusedAppearanceControl = null
                categoryFocusers[selectedCategory].requestFocus()
            }
            true
        } else if (
            settingsContentFocused &&
                settingsCategories[selectedCategory] == "Biblioteca de ROMs" &&
                event.key in
                    setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
        ) {
            if (focusedScrapePending) {
                when (event.key) {
                    Key.DirectionDown -> focusRomConsoleAt(0)
                    Key.DirectionLeft -> {
                        settingsContentFocused = false
                        focusedScrapePending = false
                        categoryFocusers[selectedCategory].requestFocus()
                    }
                }
                return@controllerKeyInput true
            }
            val current =
                if (focusedAddConsole) romConsoles.size
                else romConsoles.indexOf(focusedRomConsole).coerceAtLeast(0)
            val column = current % consoleColumns
            val target =
                when (event.key) {
                    Key.DirectionLeft -> if (column > 0) current - 1 else current
                    Key.DirectionRight ->
                        if (column < consoleColumns - 1 && current < romConsoles.size) current + 1
                        else current
                    Key.DirectionUp ->
                        if (current >= consoleColumns) current - consoleColumns else current
                    Key.DirectionDown ->
                        if (current / consoleColumns < romConsoles.size / consoleColumns)
                            (current + consoleColumns).coerceAtMost(romConsoles.size)
                        else current
                    else -> current
                }
            if (event.key == Key.DirectionUp && current < consoleColumns) {
                focusedScrapePending = true
                focusedRomConsole = null
                focusedAddConsole = false
                scrapePendingFocusRequester.requestFocus()
            } else if (event.key == Key.DirectionLeft && column == 0) {
                settingsContentFocused = false
                focusedRomConsole = null
                focusedAddConsole = false
                categoryFocusers[selectedCategory].requestFocus()
            } else if (target != current) focusRomConsoleAt(target)
            true
        } else if (
            settingsContentFocused &&
                event.key in
                    setOf(
                        Key.DirectionUp,
                        Key.DirectionDown,
                        Key.DirectionRight,
                    )
        ) {
            false
        } else if (settingsContentFocused && event.key == Key.DirectionLeft) {
            settingsContentFocused = false
            focusedAppearanceControl = null
            focusedRomConsole = null
            focusedAddConsole = false
            categoryFocusers[selectedCategory].requestFocus()
            true
        } else if (event.key in setOf(Key.ButtonA, Key.Enter, Key.DirectionCenter)) {
            activateSettingsControl()
        } else if (event.key == Key.DirectionRight && !settingsContentFocused) {
            focusSelectedSettingsControl()
        } else {
            val next =
                when (event.key) {
                    Key.DirectionUp -> (selectedCategory - 1).coerceAtLeast(0)
                    Key.DirectionDown ->
                        (selectedCategory + 1).coerceAtMost(settingsCategories.lastIndex)
                    Key.DirectionLeft -> selectedCategory
                    else -> return@controllerKeyInput false
                }
            val movingUp = event.key == Key.DirectionUp
            categoryNavigationJob?.cancel()
            categoryNavigationJob = scope.launch {
                val layout = categoriesListState.layoutInfo
                val row = layout.visibleItemsInfo.firstOrNull { it.index == next }
                if (movingUp) {
                    if (row == null || row.offset < layout.viewportStartOffset + layout.beforeContentPadding)
                        categoriesListState.scrollToItem(next)
                } else if (event.key == Key.DirectionDown) {
                    val bottom = layout.viewportEndOffset - layout.afterContentPadding
                    if (row == null) {
                        val height = layout.visibleItemsInfo.lastOrNull()?.size ?: 0
                        categoriesListState.scrollToItem(next, (height - bottom).coerceAtMost(0))
                    }
                    val visibleRow = categoriesListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == next }
                    if (visibleRow != null && visibleRow.offset + visibleRow.size > bottom)
                        categoriesListState.scrollBy((visibleRow.offset + visibleRow.size - bottom).toFloat())
                }
                selectedCategory = next
                categoryFocusers[next].requestFocus()
            }
            true
        }
    }
    // Medidas compartidas de los paneles de categorías y contenido.
    val panelShape = RoundedCornerShape((24 * u).dp)
    val panelOuterMargin = (42 * u).dp
    val contentMargin = (46 * u).dp
    val railInset = (26 * u).dp
    val railWidth = (16 * u).dp
    Box(Modifier.fillMaxSize().then(controllerKeys).controllerEntryFocus()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(bottom = (132 * u).dp),
            verticalArrangement = Arrangement.spacedBy((33 * u).dp),
        ) {
            LauncherSectionHeader("Configuración Consola", R.drawable.dock_settings)

            Row(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = panelOuterMargin),
                horizontalArrangement = Arrangement.spacedBy((36 * u).dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxHeight().weight(0.216f),
                    shape = panelShape,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    LazyColumn(
                        state = categoriesListState,
                        modifier = Modifier.fillMaxSize().testTag("settings-categories-viewport"),
                        contentPadding = PaddingValues((24 * u).dp),
                        verticalArrangement = Arrangement.spacedBy((16 * u).dp),
                    ) {
                        itemsIndexed(settingsCategories) { index, category ->
                            val selected = selectedCategory == index
                            Box(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .controllerState(
                                            "settings-category-$index",
                                            selectedCategory == index && !settingsContentFocused,
                                        )
                                        .focusRequester(categoryFocusers[index])
                                        .onFocusChanged {
                                            if (it.isFocused) {
                                                selectedCategory = index
                                                settingsContentFocused = false
                                            }
                                        }
                                        .designCategorySelection(
                                            selected,
                                            outlineColor,
                                            focused = selected && !settingsContentFocused,
                                            constrainToRow = false,
                                        )
                                        .launcherClickable(
                                            interactionSource =
                                                remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            if (selectedCategory != index)
                                                LauncherAudio.play(
                                                    context,
                                                    LauncherSound.NAVIGATION,
                                                )
                                            selectedCategory = index
                                            settingsContentFocused = false
                                            focusedAppearanceControl = null
                                            focusedRomConsole = null
                                            focusedAddConsole = false
                                        }
                                        .focusable(),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = category,
                                    modifier =
                                        Modifier.offset(x = (3 * u).dp, y = (-2 * u).dp)
                                            .padding(
                                                horizontal = (40 * u).dp,
                                                vertical = (24 * u).dp,
                                            ),
                                    fontSize = (32 * u).designSp(),
                                    lineHeight = (48 * u).designSp(),
                                    fontWeight =
                                        if (selected) FontWeight.Medium else FontWeight.Normal,
                                    style = MaterialTheme.typography.titleMedium,
                                    color =
                                        if (selected) {
                                            selectedAccentInk(outlineColor)
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                )
                            }
                        }
                    }
                }

                Surface(
                    modifier =
                        Modifier.fillMaxHeight().weight(0.787f).focusGroup().onFocusChanged {
                            if (it.hasFocus) settingsContentFocused = true
                        },
                    shape = panelShape,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    SettingsContentTheme {
                    Column(
                        modifier =
                            Modifier.fillMaxSize()
                                .testTag("settings-content-scroll")
                                .verticalScroll(settingsScroll)
                                .padding(start = contentMargin, end = contentMargin + railInset + railWidth,
                                    top = (40 * u).dp, bottom = (40 * u).dp),
                        verticalArrangement = Arrangement.spacedBy((34 * u).dp),
                    ) {
                        LauncherTransition(selectedCategory, Modifier.fillMaxWidth()) { category ->
                            Column(
                                Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy((34 * u).dp),
                            ) {
                                when (settingsCategories[category]) {
                                    "Apariencia" -> {
                                        SettingsOptionHeading("Fondo de pantalla") {
                                            Row(horizontalArrangement = Arrangement.spacedBy((14*u).dp)) {
                                                AppearanceAction(if (hasWallpaper) "Cambiar fondo" else "Elegir imagen o video", "wallpaper", wallpaperFocusRequester, onPickWallpaper)
                                                if (hasWallpaper) AppearanceAction("Quitar", "remove-wallpaper", removeWallpaperFocusRequester) {
                                                    onRemoveWallpaper()
                                                    focusAppearanceControl("wallpaper")
                                                }
                                            }
                                        }
                                        Row(
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    
                                                    .controllerState(
                                                        "settings-hero-wallpaper",
                                                        focusedAppearanceControl ==
                                                            "hero-wallpaper" &&
                                                            settingsContentFocused,
                                                    )
                                                    .revealOnFocus()
                                                    .focusRequester(heroWallpaperFocusRequester)
                                                    .onFocusChanged {
                                                        if (it.isFocused) {
                                                            focusedAppearanceControl =
                                                                "hero-wallpaper"
                                                            settingsContentFocused = true
                                                        } else if (
                                                            focusedAppearanceControl ==
                                                                "hero-wallpaper"
                                                        ) {
                                                            focusedAppearanceControl = null
                                                        }
                                                    }
                                                    .launcherClickable(
                                                        interactionSource =
                                                            remember { MutableInteractionSource() },
                                                        indication = null,
                                                    ) {
                                                        settingsContentFocused = true
                                                        focusedAppearanceControl = "hero-wallpaper"
                                                        onUseGameHeroesChange(!useGameHeroes)
                                                    }
                                                    .focusable()
                                                    .onPreviewKeyEvent { event ->
                                                        if (
                                                            event.type == KeyEventType.KeyDown &&
                                                                event.key in
                                                                    setOf(
                                                                        Key.ButtonA,
                                                                        Key.Enter,
                                                                        Key.DirectionCenter,
                                                                    )
                                                        ) {
                                                            onUseGameHeroesChange(!useGameHeroes)
                                                            true
                                                        } else false
                                                    }
                                                    .padding(horizontal = (28 * u).dp, vertical = (26 * u).dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    "Usar héroes de los juegos",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                                Text(
                                                    "El fondo del Inicio cambia con el juego seleccionado en el carrusel. Si no tiene hero, se usa tu fondo habitual.",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                            }
                                            SettingsToggleVisual(useGameHeroes, focusedAppearanceControl == "hero-wallpaper" && settingsContentFocused)
                                        }
                                        SettingsOptionHeading("Modo día y noche", currentThemeLabel)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy((20 * u).dp),
                                        ) {
                                            themeOptions.forEach { (mode, label) ->
                                                val selected = themeMode == mode
                                                val focused =
                                                    focusedAppearanceControl == "theme:$mode"
                                                Row(
                                                    modifier =
                                                        Modifier.weight(1f)
                                                            .clip(RoundedCornerShape((16 * u).dp))
                                                            .launcherClickable(
                                                                interactionSource =
                                                                    remember {
                                                                        MutableInteractionSource()
                                                                    },
                                                                indication = null,
                                                            ) {
                                                                settingsContentFocused = true
                                                                focusedAppearanceControl =
                                                                    "theme:$mode"
                                                                onThemeModeChange(mode)
                                                            }
                                                            .controllerState(
                                                                "settings-theme-$mode",
                                                                focused && settingsContentFocused,
                                                            )
                                                            .revealOnFocus()
                                                            .focusRequester(
                                                                themeFocusRequesters[
                                                                    themeOptions.indexOfFirst {
                                                                        it.first == mode
                                                                    }]
                                                            )
                                                            .onFocusChanged {
                                                                if (it.isFocused) {
                                                                    focusedAppearanceControl =
                                                                        "theme:$mode"
                                                                    settingsContentFocused = true
                                                                } else if (
                                                                    focusedAppearanceControl ==
                                                                        "theme:$mode"
                                                                )
                                                                    focusedAppearanceControl = null
                                                            }
                                                            .focusable()
                                                            .onPreviewKeyEvent { event ->
                                                                if (
                                                                    event.type ==
                                                                        KeyEventType.KeyDown &&
                                                                        event.key in
                                                                            setOf(
                                                                                Key.ButtonA,
                                                                                Key.Enter,
                                                                                Key.DirectionCenter,
                                                                            )
                                                                ) {
                                                                    onThemeModeChange(mode)
                                                                    true
                                                                } else false
                                                            }
                                                            .padding(
                                                                horizontal = 12.dp,
                                                                vertical = (22 * u).dp,
                                                            ),
                                                    horizontalArrangement =
                                                        Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    SettingsThemePreview(mode)
                                                    Text(
                                                        text = label,
                                                        modifier = Modifier.weight(1f),
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                    LauncherRadioMark(selected, focused && settingsContentFocused)

                                                }
                                            }
                                        }
                                        SettingsOptionHeading("Colores")
                                        Row(
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            outlineColorOptions.forEach { (label, color) ->
                                                val sample = color ?: DefaultLauncherAccent
                                                Column(
                                                    modifier =
                                                        Modifier.clip(RoundedCornerShape(12.dp))
                                                            .launcherClickable(
                                                                interactionSource =
                                                                    remember {
                                                                        MutableInteractionSource()
                                                                    },
                                                                indication = null,
                                                            ) {
                                                                settingsContentFocused = true
                                                                focusedAppearanceControl =
                                                                    "outline:$label"
                                                                chooseOutline(label, color)
                                                            }
                                                            .controllerState(
                                                                "settings-color-$label",
                                                                focusedAppearanceControl ==
                                                                    "outline:$label" &&
                                                                    settingsContentFocused,
                                                            )
                                                            .revealOnFocus()
                                                            .focusRequester(
                                                                outlineFocusRequesters[
                                                                    outlineColorOptions
                                                                        .indexOfFirst {
                                                                            it.first == label
                                                                        }]
                                                            )
                                                            .onFocusChanged {
                                                                if (it.isFocused) {
                                                                    focusedAppearanceControl =
                                                                        "outline:$label"
                                                                    settingsContentFocused = true
                                                                } else if (
                                                                    focusedAppearanceControl ==
                                                                        "outline:$label"
                                                                )
                                                                    focusedAppearanceControl = null
                                                            }
                                                            .focusable()
                                                            .onPreviewKeyEvent { event ->
                                                                if (
                                                                    event.type ==
                                                                        KeyEventType.KeyDown &&
                                                                        event.key in
                                                                            setOf(
                                                                                Key.ButtonA,
                                                                                Key.Enter,
                                                                                Key.DirectionCenter,
                                                                            )
                                                                ) {
                                                                    chooseOutline(label, color)
                                                                    true
                                                                } else false
                                                            }
                                                            .padding(
                                                                horizontal = 7.dp,
                                                                vertical = 6.dp,
                                                            ),
                                                    horizontalAlignment =
                                                        Alignment.CenterHorizontally,
                                                    verticalArrangement =
                                                        Arrangement.spacedBy(5.dp),
                                                ) {
                                                    Box(
                                                        modifier =
                                                            Modifier.size((64*u).dp)
                                                                .padding(4.dp)
                                                                .then(if (settingsContentFocused && focusedAppearanceControl == "outline:$label")
                                                                    Modifier.launcherCircleOutline(outlineColor) else Modifier)
                                                                
                                                                .background(
                                                                    Brush.horizontalGradient(
                                                                        launcherAccentColors(sample)
                                                                    ),
                                                                    CircleShape,
                                                                ), contentAlignment = Alignment.Center
                                                    ) {
                                                        if (label == outlineColorOptions.firstOrNull { (it.second ?: DefaultLauncherAccent) == outlineColor }?.first)
                                                            Box(Modifier.size((20*u).dp).background(Color.White, CircleShape).border((1*u).dp, Color.DarkGray, CircleShape))
                                                    }
                                                    Text(
                                                        label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                }
                                            }
                                        }
                                        SettingsOptionHeading("Formato de ícono")
                                        SettingsOptionHeading("Superficie")
                                        Row(
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    
                                                    .controllerState(
                                                        "settings-temporary-transparency",
                                                        focusedAppearanceControl ==
                                                            "temporary-transparency" &&
                                                            settingsContentFocused,
                                                    )
                                                    .revealOnFocus()
                                                    .focusRequester(transparencyFocusRequester)
                                                    .onFocusChanged {
                                                        if (it.isFocused) {
                                                            focusedAppearanceControl =
                                                                "temporary-transparency"
                                                            settingsContentFocused = true
                                                        } else if (
                                                            focusedAppearanceControl ==
                                                                "temporary-transparency"
                                                        ) {
                                                            focusedAppearanceControl = null
                                                        }
                                                    }
                                                    .launcherClickable(
                                                        interactionSource =
                                                            remember { MutableInteractionSource() },
                                                        indication = null,
                                                    ) {
                                                        settingsContentFocused = true
                                                        focusedAppearanceControl =
                                                            "temporary-transparency"
                                                        onTemporaryTransparencyChange(
                                                            !temporaryTransparencyEnabled
                                                        )
                                                    }
                                                    .focusable()
                                                    .onPreviewKeyEvent { event ->
                                                        if (
                                                            event.type == KeyEventType.KeyDown &&
                                                                event.key in
                                                                    setOf(
                                                                        Key.ButtonA,
                                                                        Key.Enter,
                                                                        Key.DirectionCenter,
                                                                    )
                                                        ) {
                                                            onTemporaryTransparencyChange(
                                                                !temporaryTransparencyEnabled
                                                            )
                                                            true
                                                        } else false
                                                    }
                                                    .padding(horizontal = (28 * u).dp, vertical = (26 * u).dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    "Semitransparencia temporal",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                                Text(
                                                    "Con un fondo aplicado, permite verlo detrás de todos los elementos del launcher.",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                            }
                                            SettingsToggleVisual(temporaryTransparencyEnabled, focusedAppearanceControl == "temporary-transparency" && settingsContentFocused)
                                        }
                                        SettingsOptionHeading("Animaciones")
                                        SettingsOptionHeading("Nombre de usuario") {
                                            AppearanceAction(profileName, "profile-name", nameFocus) { editName = true }
                                        }
                                        SettingsOptionHeading("Foto de perfil") {
                                            Row(horizontalArrangement = Arrangement.spacedBy((14*u).dp)) {
                                                AppearanceAction(if (hasProfileImage) "Cambiar foto" else "Elegir foto", "profile-image", profileFocusRequesters[0], onPickProfileImage)
                                                if (hasProfileImage) AppearanceAction("Quitar foto", "remove-profile-image", profileFocusRequesters[1]) {
                                                    onRemoveProfileImage()
                                                    focusAppearanceControl("profile-image")
                                                }
                                            }
                                        }
                                        SettingsOptionHeading("Elegir tienda") {
                                            AppearanceAction(storeName ?: "Elegir aplicación", "store", storeFocus) { storePicker = true }
                                        }
                                        SettingsOptionHeading("Tarjetas de notificación") {
                                            Box(Modifier.focusRequester(cardsFocus).revealOnFocus()
                                                .onFocusChanged { if (it.isFocused) { settingsContentFocused = true; focusedAppearanceControl = "notice-colors" } }
                                                .launcherClickable { toggleCards() }.padding((12*u).dp)) {
                                                SettingsToggleVisual(dynamicCards, settingsContentFocused && focusedAppearanceControl == "notice-colors")
                                            }
                                        }

                                    }

                                    "Biblioteca de ROMs" -> {
                                        RomLibraryControls(
                                            romSettings = romSettings,
                                            outlineColor = outlineColor,
                                            consoleRows = consoleRows,
                                            consoleColumns = consoleColumns,
                                            romGridState = romGridState,
                                            settingsContentFocused = settingsContentFocused,
                                            focusedScrapePending = focusedScrapePending,
                                            focusedRomConsole = focusedRomConsole,
                                            focusedAddConsole = focusedAddConsole,
                                            scrapePendingFocusRequester =
                                                scrapePendingFocusRequester,
                                            romConsoleFocusRequesters = romConsoleFocusRequesters,
                                            addConsoleFocusRequester = addConsoleFocusRequester,
                                            settleConsoleViewport = { settleConsoleViewport(it) },
                                            onScrapeFocused = {
                                                focusedScrapePending = true
                                                settingsContentFocused = true
                                                focusedRomConsole = null
                                                focusedAddConsole = false
                                            },
                                            onConsoleFocused = { console ->
                                                focusedScrapePending = false
                                                focusedRomConsole = console
                                                focusedAddConsole = false
                                                settingsContentFocused = true
                                            },
                                            onConsoleClicked = { console ->
                                                settingsContentFocused = true
                                                focusedRomConsole = console
                                                focusedAddConsole = false
                                                romSettings.openSetup(console)
                                            },
                                            onAddFocused = {
                                                focusedAddConsole = true
                                                focusedRomConsole = null
                                                settingsContentFocused = true
                                            },
                                            onAddClicked = {
                                                settingsContentFocused = true
                                                focusedAddConsole = true
                                                focusedRomConsole = null
                                                romSettings.openSetup(null)
                                            },
                                        )

                                        SettingsOptionHeading("Idioma y región para extracción")
                                    }
                                    "Sonido" ->
                                        SoundSettings(soundFocus) { focusedSoundAction = it }
                                    "Memoria" -> {
                                        StorageOverview()
                                        listOf("Gestión de juegos", "Capturas", "Grabaciones", "Papelera").forEach { SettingsOptionHeading(it) }
                                    }
                                    "Cuentas" -> {
                                        if (accountPage == null) SettingsOptionHeading("Cuentas conectadas")
                                        GameSourceAccounts(
                                            accountPage,
                                            { accountPage = it },
                                            accountsFocus,
                                            accountNavigation,
                                            settingsContentFocused,
                                        )
                                    }
                                    "Conectividad" -> listOf("Conexión WiFi", "Bluetooth", "Modo no molestar").forEach { SettingsOptionHeading(it) }
                                    "Mis temas" -> SettingsOptionHeading("Personaliza a tu gusto")
                                    "Fuentes RSS" -> listOf("Noticias", "Canales de YouTube").forEach { SettingsOptionHeading(it) }
                                    "Pantalla de bloqueo" -> listOf("Fondo de bloqueo", "Tipo de bloqueo", "Widgets").forEach { SettingsOptionHeading(it) }
                                    "Actualizaciones" -> {
                                        if (!updatesDetails) {
                                        SettingsOptionHeading("Versión de la consola", remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName })
                                        SettingsOptionHeading("Actualizaciones", actions = {
                                            androidx.compose.material3.TextButton(
                                                onClick = { updatesDetails = true; settingsContentFocused = true },
                                                modifier = Modifier
                                                    .focusRequester(updatesDetailsFocus)
                                                    .revealOnFocus()
                                                    .onFocusChanged { if (it.isFocused) { settingsContentFocused = true; permissionAction = { updatesDetails = true } } }
                                                    .launcherFocusBorder(settingsContentFocused && permissionAction != null, outlineColor, (10 * designUnit()).dp),
                                                shape = launcherActionShape(), colors = launcherActionColors(),
                                            ) { Text("Ver detalles") }
                                        })
                                        SettingsOptionHeading("Permisos necesarios")
                                        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                                        var refresh by remember { mutableIntStateOf(0) }
                                        androidx.compose.runtime.DisposableEffect(lifecycle) {
                                            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                                                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh++
                                            }
                                            lifecycle.addObserver(observer)
                                            onDispose { lifecycle.removeObserver(observer) }
                                        }
                                        val locationRequest = androidx.activity.compose.rememberLauncherForActivityResult(
                                            androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { result ->
                                            refresh++
                                            if (result[android.Manifest.permission.ACCESS_FINE_LOCATION] != true)
                                                LauncherPermission.WIFI_NAME.open(context)
                                        }
                                        LauncherPermission.entries.forEachIndexed { index, permission ->
                                            val enabled = remember(permission, refresh) { permission.enabled(context) }
                                            val locationOff = permission == LauncherPermission.WIFI_NAME && enabled &&
                                                !context.getSystemService(android.location.LocationManager::class.java).isLocationEnabled
                                            val open = {
                                                if (locationOff) context.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                                else if (permission == LauncherPermission.WIFI_NAME && !enabled)
                                                    locationRequest.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION))
                                                else permission.open(context)
                                            }
                                            var focused by remember { mutableStateOf(false) }
                                            Row(Modifier.fillMaxWidth()
                                                .then(if (index == 0) Modifier.focusRequester(permissionFocus) else Modifier)
                                                .revealOnFocus()
                                                .onFocusChanged {
                                                    focused = it.isFocused
                                                    if (focused) {
                                                        settingsContentFocused = true
                                                        permissionAction = open
                                                    }
                                                }
                                                .padding(vertical = (5*u).dp)
                                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .045f), RoundedCornerShape((18*u).dp))
                                                .launcherClickable(onClick = open)
                                                .padding(horizontal = (20*u).dp, vertical = (10*u).dp),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(permission.title, style = MaterialTheme.typography.titleMedium)
                                                    Text(permission.purpose, style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Text(if (locationOff) "Activar ubicación" else if (enabled) "Activado" else "Desactivado", Modifier.padding(horizontal = (14*u).dp), style = MaterialTheme.typography.labelMedium)
                                                SettingsToggleVisual(enabled && !locationOff, focused)
                                            }
                                        }
                                        SettingsOptionHeading("Restablecer idioma preferido")
                                        SettingsOptionHeading("Mi agradecimiento", actions = {
                                            Row(horizontalArrangement = Arrangement.spacedBy((12 * u).dp)) {
                                                androidx.compose.material3.TextButton(
                                                    onClick = {
                                                        LauncherAudio.play(context, LauncherSound.CONFIRM)
                                                        context.startActivity(
                                                            android.content.Intent(
                                                                android.content.Intent.ACTION_VIEW,
                                                                android.net.Uri.parse("https://discord.gg/5eU3Uqdp8"),
                                                            )
                                                        )
                                                    },
                                                    shape = launcherActionShape(),
                                                    colors = launcherActionColors(),
                                                ) { Text("Discord") }
                                                androidx.compose.material3.TextButton(
                                                    onClick = {
                                                        LauncherAudio.play(context, LauncherSound.CONFIRM)
                                                        context.startActivity(
                                                            android.content.Intent(
                                                                android.content.Intent.ACTION_VIEW,
                                                                android.net.Uri.parse("https://ko-fi.com/dtrebol9234"),
                                                            )
                                                        )
                                                    },
                                                    shape = launcherActionShape(),
                                                    colors = launcherActionColors(),
                                                ) { Text("Donaciones") }
                                            }
                                        })
                                        val systemSettings = { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) }
                                        SettingsOptionHeading("Ajustes de sistema") {
                                            var focused by remember { mutableStateOf(false) }
                                            androidx.compose.material3.TextButton(
                                                onClick = touchAction(LauncherSound.CONFIRM, systemSettings),
                                                modifier = Modifier.height((72*u).dp).revealOnFocus().onFocusChanged {
                                                    focused = it.isFocused
                                                    if (focused) permissionAction = systemSettings
                                                }.launcherFocusBorder(focused, outlineColor, (10*u).dp),
                                                shape = launcherActionShape(), colors = launcherActionColors(),
                                            ) { Text("Abrir ajustes") }
                                        }
                                        } else {
                                            Column(
                                                Modifier.fillMaxWidth().padding(vertical = (8 * designUnit()).dp),
                                                verticalArrangement = Arrangement.spacedBy((18 * designUnit()).dp),
                                            ) {
                                                Text("Funciones de Galaxy Switch OS", style = MaterialTheme.typography.titleLarge)
                                                listOf(
                                                    "Inicio para juegos y aplicaciones" to "Organiza tus juegos, aplicaciones y ROMs en un carrusel visual. Desde el inicio puedes seleccionar un elemento, abrirlo y acceder a sus detalles.",
                                                    "Biblioteca de ROMs y consolas" to "Añade consolas, carpetas de juegos y emuladores. El launcher agrupa tus ROMs por plataforma para que puedas encontrarlas y ejecutarlas desde un solo lugar.",
                                                    "Metadatos y arte automático" to "Usa IGDB mediante el servicio integrado para buscar nombres, plataformas, descripciones, portadas, logos, capturas y vídeos de los juegos.",
                                                    "Panel de control" to "Abre un panel sobre cualquier pantalla para controlar el brillo, el volumen, el Wi-Fi, volver al inicio y revisar las notificaciones sin salir de la aplicación que estás usando.",
                                                    "Notificaciones interactivas" to "Muestra notificaciones de progreso, descargas, mensajes e imágenes. Puedes abrirlas, responder mensajes compatibles y descartarlas desde el mando o mediante táctil.",
                                                    "Navegación con mando" to "Mueve el contorno de selección con la cruceta o los sticks, confirma con los botones del mando y usa los indicadores para saber qué acción está disponible en cada pantalla.",
                                                    "Navegación táctil" to "Todos los apartados principales del launcher pueden manejarse con toques, desplazamientos y botones en pantalla, manteniendo la misma estructura visual del mando.",
                                                    "Temas y colores" to "Cambia entre modo claro, modo oscuro y los estilos de color del launcher. Los fondos, superficies, contornos y controles se adaptan al tema seleccionado.",
                                                    "Personalización del inicio" to "Elige la tienda que se abre desde el indicador de tienda, configura el fondo, los sonidos, la apariencia, el perfil y la disposición de los elementos del launcher.",
                                                    "Transición al abrir juegos" to "Muestra el arte y el logo del juego durante la transición de apertura para que el cambio entre Galaxy Switch OS y el juego mantenga la identidad visual del launcher.",
                                                    "Controles rápidos del sistema" to "Accede desde el panel a los ajustes rápidos disponibles, como brillo, volumen, Wi-Fi y el regreso directo al inicio del launcher.",
                                                ).forEach { (title, description) ->
                                                    Column(verticalArrangement = Arrangement.spacedBy((4 * designUnit()).dp)) {
                                                        Text("• $title", style = MaterialTheme.typography.bodyLarge)
                                                        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
        if (showChrome) DesignDeviceMark(Modifier.align(Alignment.BottomStart))
        val railMetrics by
            remember(settingsScroll, romGridState, selectedCategory, romConsoles.size) {
                androidx.compose.runtime.derivedStateOf {
                    var innerRange = 0f
                    var innerOffset = 0f
                    if (settingsCategories[selectedCategory] == "Biblioteca de ROMs") {
                        val layout = romGridState.layoutInfo
                        val metrics =
                            gridScrollRailMetrics(
                                romConsoles.size + 1,
                                4,
                                layout.visibleItemsInfo.firstOrNull()?.size?.height ?: 0,
                                layout.mainAxisItemSpacing,
                                layout.viewportSize.height,
                                layout.beforeContentPadding,
                                layout.afterContentPadding,
                                romGridState.firstVisibleItemIndex,
                                romGridState.firstVisibleItemScrollOffset,
                                romGridState.canScrollBackward,
                                romGridState.canScrollForward,
                            )
                        if (metrics.visibleFraction > 0f)
                            innerRange =
                                layout.viewportSize.height * (1f / metrics.visibleFraction - 1f)
                        innerOffset = metrics.position * innerRange
                    }
                    scrollRailMetrics(
                        settingsScroll.value + innerOffset,
                        settingsScroll.maxValue + innerRange,
                        settingsScroll.viewportSize.toFloat(),
                    )
                }
            }
        DesignScrollRail(
            railMetrics.position,
            railMetrics.visibleFraction,
            Modifier.testTag("settings-scroll-rail")
                .align(Alignment.TopEnd)
                .padding(
                    top = ((SECTION_HEADER_HEIGHT + 54) * u).dp,
                    end = panelOuterMargin + railInset,
                    bottom = (158 * u).dp,
                )
                .width(railWidth)
                .fillMaxHeight(),
        )
        PageControllerHints(
            hints = listOf("B" to "Atrás", "A" to "Confirmar"),
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            onHintClick = { button ->
                if (button == "B") {
                    if (settingsCategories[selectedCategory] == "Cuentas" && accountPage != null) {
                        accountPage = null
                        scope.launch {
                            withFrameNanos {}
                            accountsFocus.requestFocus()
                        }
                    } else if (settingsContentFocused) {
                        settingsContentFocused = false
                        focusedAppearanceControl = null
                        focusedRomConsole = null
                        focusedAddConsole = false
                        categoryFocusers[selectedCategory].requestFocus()
                    } else onBack()
                } else if (button == "A") {
                    activateSettingsControl()
                }
            },
        )
    }

    if (storePicker) StorePicker(onDismiss = { storePicker = false }, onPick = { pkg, name ->
        panelPrefs.edit().putString("store_package", pkg).apply()
        storeName = name
        storePicker = false
    })
    if (sharedRomSettings == null) romSettings.dialogs()
}

// BLOQUE: INFORMACIÓN DE ALMACENAMIENTO
@Composable
private fun StorageOverview() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val volumes by
        androidx.compose.runtime.produceState<Pair<Pair<Long, Long>?, Pair<Long, Long>?>>(
            null to null,
            context,
        ) {
            while (true) {
                value =
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        fun usage(path: java.io.File): Pair<Long, Long>? = runCatching {
                            android.os.StatFs(path.absolutePath).let {
                                it.totalBytes to
                                    (it.totalBytes - it.availableBytes).coerceAtLeast(0L)
                            }
                        }
                            .getOrNull()
                        val console = usage(android.os.Environment.getDataDirectory())
                        val sd =
                            context
                                .getExternalFilesDirs(null)
                                .filterNotNull()
                                .firstOrNull {
                                    android.os.Environment.isExternalStorageRemovable(it) &&
                                        android.os.Environment.getExternalStorageState(it) ==
                                            android.os.Environment.MEDIA_MOUNTED
                                }
                                ?.let { usage(it) }
                        console to sd
                    }
                kotlinx.coroutines.delay(5000)
            }
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SettingsSectionText("Almacenamiento")
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        listOf("Consola" to volumes.first, "Tarjeta SD" to volumes.second).forEach { (label, usage)
            ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                val accent = LocalLauncherOutlineColor.current
                val track = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)
                val ratio =
                    usage?.let {
                        if (it.first > 0L)
                            (it.second.toDouble() / it.first).toFloat().coerceIn(0f, 1f)
                        else 0f
                    } ?: 0f
                Box(
                    Modifier.fillMaxWidth()
                        .height(20.dp)
                        .border(1.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(track)
                ) {
                    if (ratio > 0f)
                        Box(
                            Modifier.fillMaxWidth(ratio)
                                .fillMaxHeight()
                                .background(accent, CircleShape)
                        )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(label, style = MaterialTheme.typography.bodySmall)
                    Text(
                        usage?.let {
                            "${android.text.format.Formatter.formatShortFileSize(context,it.first)} | ${android.text.format.Formatter.formatShortFileSize(context,it.second)} usados"
                        } ?: if (label == "Tarjeta SD") "No detectada" else "Cargando…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}


// Typography is scoped to the right pane; the category navigation keeps its own design.
@Composable
private fun SettingsContentTheme(content: @Composable () -> Unit) {
    val u = designUnit()
    val type = MaterialTheme.typography
    MaterialTheme(typography = type.copy(
        headlineSmall = type.headlineSmall.copy(fontSize = (38 * u).designSp(), lineHeight = (48 * u).designSp()),
        titleLarge = type.titleLarge.copy(fontSize = (34 * u).designSp(), lineHeight = (44 * u).designSp()),
        titleMedium = type.titleMedium.copy(fontSize = (31 * u).designSp(), lineHeight = (42 * u).designSp()),
        bodyLarge = type.bodyLarge.copy(fontSize = (30 * u).designSp(), lineHeight = (42 * u).designSp()),
        bodyMedium = type.bodyMedium.copy(fontSize = (25 * u).designSp(), lineHeight = (36 * u).designSp()),
        bodySmall = type.bodySmall.copy(fontSize = (23 * u).designSp(), lineHeight = (32 * u).designSp()),
        labelLarge = type.labelLarge.copy(fontSize = (27 * u).designSp(), lineHeight = (38 * u).designSp()),
        labelMedium = type.labelMedium.copy(fontSize = (24 * u).designSp(), lineHeight = (34 * u).designSp()),
        labelSmall = type.labelSmall.copy(fontSize = (22 * u).designSp(), lineHeight = (30 * u).designSp()),
    )) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalMinimumInteractiveComponentSize provides 0.dp,
            content = content,
        )
    }
}

@Composable
private fun SettingsContentHeading(title: String) {
    val u = designUnit()
    val accent = LocalLauncherOutlineColor.current
    val description = when (title) {
        "Apariencia" -> "Personaliza el aspecto de tu consola."
        "Biblioteca de ROMs" -> "Organiza tus consolas, juegos y carátulas."
        "Cuentas" -> "Arte de juegos, logros y conexiones de tu biblioteca."
        "Sonido" -> "Música y respuesta sonora del launcher."
        else -> "Espacio disponible en tu dispositivo."
    }
    Row(Modifier.fillMaxWidth().padding(bottom = (16 * u).dp),
        horizontalArrangement = Arrangement.spacedBy((22 * u).dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width((6 * u).dp).height((74 * u).dp)
            .background(Brush.verticalGradient(launcherAccentColors(accent)), CircleShape))
        Column(verticalArrangement = Arrangement.spacedBy((6 * u).dp)) {
            Text(if(title == "Cuentas") "Cuentas conectadas" else title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SettingsHeadingMarker(title: String) {
    val u = designUnit()
    val colors = when (title) {
        "Fondo de pantalla" -> listOf(Color(0xFF1378F4), Color(0xFFAA38D2))
        "Modo día y noche" -> listOf(Color(0xFFFFBA38), Color(0xFF3849B2))
        "Colores" -> listOf(Color(0xFFEB258B), Color(0xFFFF9443))
        "Formato de ícono" -> listOf(Color(0xFF2E979B), Color(0xFFB2D735))
        "Superficie" -> listOf(Color(0xFF686AC1), Color(0xFF49CFCC))
        "Animaciones" -> listOf(Color(0xFFF64952), Color(0xFFFFC340))
        "Foto de perfil" -> listOf(Color(0xFFC143A5), Color(0xFF5785FC))
        "Almacenamiento" -> listOf(Color(0xFF174BD0), Color(0xFF31C8CA))
        "Gestión de juegos" -> listOf(Color(0xFF852ECD), Color(0xFFFA6DAF))
        "Capturas" -> listOf(Color(0xFFF58A17), Color(0xFFE73955))
        "Grabaciones" -> listOf(Color(0xFF168547), Color(0xFFBADE39))
        "Papelera" -> listOf(Color(0xFFAB355E), Color(0xFFEEAE62))
        "Fondo de bloqueo" -> listOf(Color(0xFF5630A9), Color(0xFFEF63AE))
        "Tipo de bloqueo" -> listOf(Color(0xFFD24D16), Color(0xFFFFCB38))
        "Widgets" -> listOf(Color(0xFF00887D), Color(0xFF509DFC))
        "Consolas agregadas" -> listOf(Color(0xFF7847DD), Color(0xFFF0854D))
        "Idioma y región para extracción" -> listOf(Color(0xFF039582), Color(0xFF4596FD))
        "Cuentas conectadas" -> listOf(Color(0xFF284CCE), Color(0xFFA768EE))
        "Extracción de datos" -> listOf(Color(0xFF007F83), Color(0xFFE4C839))
        "Conexión WiFi" -> listOf(Color(0xFF008CD9), Color(0xFF4BD4A1))
        "Bluetooth" -> listOf(Color(0xFF4F41BF), Color(0xFFE970B5))
        "Modo no molestar" -> listOf(Color(0xFFBA453D), Color(0xFFFFBB41))
        "Personaliza a tu gusto" -> listOf(Color(0xFFB8399C), Color(0xFFF7A736))
        "Noticias" -> listOf(Color(0xFFDB4741), Color(0xFFFFAC69))
        "Canales de YouTube" -> listOf(Color(0xFF732E9D), Color(0xFF2DBADE))
        "Versión de la consola" -> listOf(Color(0xFF475DC4), Color(0xFF50D2A4))
        "Actualizaciones" -> listOf(Color(0xFF8C43C2), Color(0xFFEC9644))
        "Permisos necesarios" -> listOf(Color(0xFFAB384B), Color(0xFFE798B4))
        "Restablecer idioma preferido" -> listOf(Color(0xFF166D83), Color(0xFF96CF3B))
        "Mi agradecimiento" -> listOf(Color(0xFFDC6849), Color(0xFF9745C8))
        "Música de fondo" -> listOf(Color(0xFF1667CD), Color(0xFF44C99D))
        "Efectos de sonido" -> listOf(Color(0xFFB63284), Color(0xFFF5A253))
        "Silenciar" -> listOf(Color(0xFF7151B8), Color(0xFF69BBE3))
        "Nombre de usuario" -> listOf(Color(0xFF425CAF), Color(0xFFDA8272))
        "Elegir tienda" -> listOf(Color(0xFF955A24), Color(0xFFF1D550))
        "Tarjetas de notificación" -> listOf(Color(0xFF386980), Color(0xFFDE85B2))
        "Ajustes de sistema" -> listOf(Color(0xFF286254), Color(0xFFA7ACF6))
        else -> {
            val hue = Math.floorMod(title.hashCode(), 360).toFloat()
            listOf(Color.hsv(hue, .72f, .72f), Color.hsv((hue + 83f) % 360f, .60f, .95f))
        }
    }
    Box(Modifier.padding(end = (14 * u).dp).width((6 * u).dp).height((38 * u).dp)
        .background(Brush.verticalGradient(colors), CircleShape))
}

@Composable
internal fun SettingsSectionText(title: String, modifier: Modifier = Modifier) {
    val u = designUnit()
    val description = when (title) {
        "Música de fondo" -> "Elige la música del launcher y ajusta su volumen."
        "Efectos de sonido" -> "Personaliza los sonidos de navegación y ajusta su volumen."
        "Fondo de pantalla" -> "Elige una imagen o un video para el inicio."
        "Modo día y noche" -> "Elige el aspecto del launcher o sigue el tema del dispositivo."
        "Colores" -> "Elige el color de los indicadores de selección."
        "Formato de ícono" -> "Aspecto de los íconos de la biblioteca."
        "Superficie" -> "Las superficies son los fondos de los paneles y las ventanas."
        "Animaciones" -> "Transiciones entre las pantallas del launcher."
        "Nombre de usuario" -> "Elige el nombre que aparece en el panel de control."
        "Foto de perfil" -> "Elige la imagen que representa tu perfil."
        "Elegir tienda" -> "Selecciona la aplicación que se abrirá desde el inicio."
        "Tarjetas de notificación" -> "Usa los colores de cada aplicación en sus notificaciones."
        "Consolas agregadas" -> "Administra las consolas de tu biblioteca."
        "Idioma y región para extracción" -> "Idioma y región de los datos de los juegos."
        "Almacenamiento" -> "Consulta el espacio disponible en el dispositivo."
        "Gestión de juegos" -> "Espacio que ocupan los juegos instalados."
        "Capturas" -> "Imágenes guardadas durante el juego."
        "Grabaciones" -> "Videos guardados durante el juego."
        "Papelera" -> "Elementos eliminados de la biblioteca."
        "Cuentas conectadas" -> "Conecta tus cuentas para obtener datos y arte de los juegos."
        "Conexión WiFi" -> "Conexión del dispositivo a redes inalámbricas."
        "Bluetooth" -> "Conexión con mandos y accesorios inalámbricos."
        "Modo no molestar" -> "Interrupciones y avisos durante el juego."
        "Personaliza a tu gusto" -> "Temas para cambiar el aspecto del launcher."
        "Noticias" -> "Fuentes de noticias de tu biblioteca."
        "Canales de YouTube" -> "Canales de video de tus fuentes."
        "Fondo de bloqueo" -> "Imagen de la pantalla de bloqueo."
        "Tipo de bloqueo" -> "Método para desbloquear el launcher."
        "Widgets" -> "Información visible en la pantalla de bloqueo."
        "Versión de la consola" -> "Información de la versión instalada."
        "Actualizaciones" -> "Novedades de Galaxy Switch OS."
        "Mi agradecimiento" -> "Gracias por apoyar el desarrollo de Galaxy Switch OS y ayudar a crear una experiencia de consola que pueda seguir creciendo con futuras actualizaciones."
        "Ajustes de sistema" -> "Abre la configuración de Android de este dispositivo."
        "Permisos necesarios" -> "Revisa los accesos que usan las funciones del launcher."
        "Restablecer idioma preferido" -> "Preferencia de idioma del launcher."
        "Extracción de datos" -> "Importa y exporta tus preferencias y contenido."
        else -> ""
    }
    Row(modifier) {
        SettingsHeadingMarker(title)
        Column(verticalArrangement = Arrangement.spacedBy((9*u).dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            if (description.isNotEmpty()) Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SettingsOptionHeading(title: String, value: String? = null, actions: (@Composable () -> Unit)? = null) {
    val u = designUnit()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy((34*u).dp)) {
        if (title !in setOf("Música de fondo", "Fondo de pantalla", "Cuentas conectadas", "Conexión WiFi", "Personaliza a tu gusto", "Noticias", "Fondo de bloqueo", "Versión de la consola"))
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .10f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((16*u).dp)) {
            SettingsSectionText(title, Modifier.weight(1f))
            if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium)
            actions?.invoke()
        }
    }
}

@Composable
private fun SettingsThemePreview(mode: String) {
    val u = designUnit()
    val dark = mode == "dark"
    val background = if (dark) Color(0xFF0E0F14) else Color(0xFFEBECEE)
    val tile = if (dark) Color(0xFF181B26) else Color.White
    val accent = LocalLauncherOutlineColor.current
    Box(Modifier.padding(end = (18 * u).dp).size((115 * u).dp, (68 * u).dp)
        .clip(RoundedCornerShape((9 * u).dp)).background(background)
        .border((1 * u).dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .18f), RoundedCornerShape((9 * u).dp))) {
        if (mode == "system") Box(Modifier.fillMaxHeight().fillMaxWidth(.5f).align(Alignment.CenterEnd).background(Color(0xFF0E0F14)))
        Row(Modifier.align(Alignment.Center).padding(horizontal = (12 * u).dp), horizontalArrangement = Arrangement.spacedBy((5 * u).dp)) {
            repeat(3) { index -> Box(Modifier.size((31 * u).dp).background(if (index == 0) accent else tile, RoundedCornerShape((4 * u).dp))) }
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = (7 * u).dp).size((44 * u).dp, (5 * u).dp).background(tile, CircleShape))
    }
}

@Composable
internal fun launcherActionRadius() = (10 * designUnit()).dp

@Composable
internal fun launcherActionShape() = RoundedCornerShape(launcherActionRadius())

@Composable
internal fun launcherActionColors(container: Color = LocalLauncherOutlineColor.current.copy(alpha = .09f)) =
    androidx.compose.material3.ButtonDefaults.textButtonColors(
        containerColor = container,
        contentColor = readableAccent(LocalLauncherOutlineColor.current, MaterialTheme.colorScheme.surface),
        disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .05f),
    )

@Composable
internal fun LauncherRadioMark(selected: Boolean, focused: Boolean) {
    val u = designUnit()
    val accent = LocalLauncherOutlineColor.current
    val ink = MaterialTheme.colorScheme.outline
    androidx.compose.foundation.Canvas(Modifier.size((44*u).dp)) {
        val stroke = (3*u).dp.toPx()
        val radius = size.minDimension/2
        if (selected) drawCircle(Color.DarkGray, radius)
        val ring = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
        if (focused) drawNavigationRing(accent, radius)
        else drawCircle(if (selected) Color.White else ink, radius-stroke/2, style = ring)
        if (selected) drawCircle(Color.White, radius*.46f)
    }
}

@Composable
internal fun SettingsToggleVisual(checked: Boolean, focused: Boolean = false) {
    val u = designUnit()
    val accent = LocalLauncherOutlineColor.current
    val colors = launcherAccentColors(accent)
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = .25f)
    androidx.compose.foundation.Canvas(Modifier.size((92*u).dp, (46*u).dp)) {
        val radius = size.height / 2
        val corners = androidx.compose.ui.geometry.CornerRadius(radius)
        if (checked) drawRoundRect(Brush.horizontalGradient(colors), cornerRadius = corners)
        else drawRoundRect(track, cornerRadius = corners)
        if (focused) drawNavigationRing(accent, radius)
        val center = androidx.compose.ui.geometry.Offset(if (checked) size.width-radius else radius, radius)
        drawCircle(Color.Black, radius*.78f, center)
        drawCircle(Color.White, radius*.69f, center)
    }
}
