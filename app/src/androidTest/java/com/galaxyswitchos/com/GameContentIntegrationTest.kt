package com.galaxyswitchos.com

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.asAndroidBitmap
import android.content.Context
import androidx.compose.ui.graphics.asAndroidBitmap
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyswitchos.com.ui.theme.GalaxySwitchOSTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class GameContentIntegrationTest {
    @get:Rule val ui=createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private lateinit var fixture: Context
    private lateinit var folder: File
    private val fixturePreferences=java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Before fun setup() {
        ui.activityRule.scenario.onActivity {it.requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE}
        instrumentation.waitForIdleSync()
        ui.waitUntil(5000) {instrumentation.targetContext.resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE}
        folder=File(instrumentation.targetContext.cacheDir,"game-content-integration-fixture").apply {mkdirs()}
        fixture=object: ContextWrapper(ui.activity) {
            override fun getFilesDir()=File(folder,"files").apply {mkdirs()}
            override fun getNoBackupFilesDir()=File(folder,"no-backup").apply {mkdirs()}
            override fun getSharedPreferences(name: String,mode: Int): SharedPreferences {
                val key="game_content_test_fixture_"+name
                fixturePreferences.add(key)
                return super.getSharedPreferences(key,mode)
            }
        }
    }
    @After fun cleanup() {
        if(::folder.isInitialized) folder.deleteRecursively()
        instrumentation.targetContext.deleteSharedPreferences("game_content_test_fixture")
        synchronized(fixturePreferences) {fixturePreferences.toList()}.forEach {instrumentation.targetContext.deleteSharedPreferences(it)}
        fixturePreferences.clear()
    }
    private fun mediaKey(code: Int) {
        ui.waitForIdle()
        val now=android.os.SystemClock.uptimeMillis()
        for(action in listOf(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.ACTION_UP)) instrumentation.uiAutomation.injectInputEvent(android.view.KeyEvent(now,android.os.SystemClock.uptimeMillis(),action,code,0,0,-1,0,0,android.view.InputDevice.SOURCE_GAMEPAD),true)
        ui.waitForIdle()
    }

    private fun nativeReviewFixture(): List<LauncherItemDetails> {
        fixture.getSharedPreferences("launcher_preferences",0).edit().remove(NativeGameSetupFlow.HANDLED_IDS).commit()
        return listOf(
        LauncherItemDetails("app:native-review-first","Nombre incorrecto",packageName=fixture.packageName),
        LauncherItemDetails("app:native-review-second","Otra aplicación",packageName=fixture.packageName)
    ).also {items->items.forEach {LauncherItemMetadata.setGame(fixture,it.id,false,true)}}
    }


    @Test fun panoramicArtworkOccupiesTwoCellsAndKeepsSelectionAndScrolling() {
        val square=localIconFixture("art-grid-preview.png")
        val selected=mutableStateOf("")
        val images=listOf(GameSourceImage("wide-0",square,1920,1080),GameSourceImage("square-1",square,512,512),GameSourceImage("wide-2",square,1920,1080))+List(24) {GameSourceImage("wide-${it+3}",square,1920,1080)}
        ui.setContent {GalaxySwitchOSTheme {
            CompositionLocalProvider(LocalLauncherOutlineColor provides DefaultLauncherAccent) {
                ArtworkResultsGrid(images,GameMediaKind.HERO,GameMediaKind.HERO,emptyList(),selected.value,
                    androidx.compose.foundation.lazy.grid.rememberLazyGridState(),remember {androidx.compose.ui.focus.FocusRequester()},
                    androidx.compose.ui.Modifier.fillMaxSize()) {selected.value=it}
            }
        }}
        val wide=ui.onNodeWithTag("artwork-result-0",true).fetchSemanticsNode().boundsInRoot
        val narrow=ui.onNodeWithTag("artwork-result-1",true).fetchSemanticsNode().boundsInRoot
        assertTrue(wide.width>narrow.width*1.9f)
        assertTrue(kotlin.math.abs(wide.height-narrow.height)<2f)
        ui.onNodeWithTag("artwork-result-0",true).performClick().assertIsSelected()
        assertEquals("wide-0",selected.value)
        ui.onNodeWithTag("artwork-results-grid",true).performScrollToIndex(images.lastIndex)
        ui.onNodeWithTag("artwork-result-${images.lastIndex}",true).performClick().assertIsSelected()
        assertEquals(images.last().url,selected.value)
        assertEquals(2,artworkImageSpan(GameSourceImage("","",0,0),GameMediaKind.LOGO))
        assertEquals(1,artworkImageSpan(GameSourceImage("","",512,512),GameMediaKind.ICON))
        assertEquals(1,artworkImageSpan(GameSourceImage("","",600,900),GameMediaKind.COVER))
    }

    @Test fun deletingConsoleClearsItsRecordsButPreservesSharedArtworkAndOriginalFiles() = runBlocking<Unit> {
        val tree="content://com.android.externalstorage.documents/tree/primary%3ARoms"
        val rom="rom:"+tree+"/document/primary%3ARoms%2FMario.nes"
        val keep="app:keep-shared-art"
        val original=File(folder,"original-rom.nes").apply {writeText("original")}
        val image=GameContentStore.importImage(fixture,localIconFixture("remove-console-shared.png"))
        val exclusive=GameContentStore.importImage(fixture,localIconFixture("remove-console-exclusive.png"))
        GameContentStore.saveForLauncher(fixture,rom,"Mario",GameSavedContent(description="Stored",icon=image,hero=exclusive))
        GameContentStore.saveForLauncher(fixture,keep,"Keep",GameSavedContent(icon=image))
        GameContentStore.saveForLauncher(fixture,"console:NES","NES",GameSavedContent(icon=exclusive))
        fixture.getSharedPreferences("library_preferences",0).edit().putStringSet("consoles",setOf("NES","SNES"))
            .putStringSet("rom_dirs_NES",setOf(tree)).putString("emulator_NES","emulator").commit()
        fixture.getSharedPreferences("automatic_scrape_v2",0).edit().putStringSet(rom,setOf("IGDB")).commit()
        fixture.getSharedPreferences("game_page_favorites",0).edit().putStringSet("items",setOf(rom,keep)).commit()
        RecentLibraryItems.record(fixture,RecentLibraryItem(rom,"Mario",romUri=android.net.Uri.parse(rom.removePrefix("rom:"))))
        RecentLibraryItems.markRomImportsPending(fixture,setOf(rom))
        invalidateLibraryEntries()
        removeConsoleFromLauncher(fixture,"NES")
        assertEquals(GameSavedContent(),GameContentStore.read(fixture,rom))
        assertEquals(GameSavedContent(),GameContentStore.read(fixture,"console:NES"))
        assertNull(LauncherItemMetadata.artworkUri(fixture,rom))
        assertFalse(fixture.getSharedPreferences("automatic_scrape_v2",0).contains(rom))
        assertFalse(rom in RecentLibraryItems.pendingRomIds(fixture))
        assertFalse(RecentLibraryItems.read(fixture).any {it.id==rom})
        assertEquals(setOf(keep),fixture.getSharedPreferences("game_page_favorites",0).getStringSet("items",emptySet()))
        assertEquals(setOf("SNES"),fixture.getSharedPreferences("library_preferences",0).getStringSet("consoles",emptySet()))
        assertTrue(File(android.net.Uri.parse(image).path!!).exists())
        assertFalse(File(android.net.Uri.parse(exclusive).path!!).exists())
        assertEquals(image,GameContentStore.read(fixture,keep).icon)
        assertTrue(original.exists())
        invalidateLibraryEntries()
    }

    @Test fun chargingStateFollowsThePowerConnection() {
        var plugged=0
        val batteryContext=object: ContextWrapper(fixture) {
            override fun registerReceiver(receiver: android.content.BroadcastReceiver?,filter: android.content.IntentFilter): android.content.Intent? =
                android.content.Intent(android.content.Intent.ACTION_BATTERY_CHANGED).putExtra(android.os.BatteryManager.EXTRA_PLUGGED,plugged)
        }
        assertFalse(readBatteryCharging(batteryContext))
        plugged=android.os.BatteryManager.BATTERY_PLUGGED_USB
        assertTrue(readBatteryCharging(batteryContext))
        plugged=0
        assertFalse(readBatteryCharging(batteryContext))
    }

    @Test fun batteryStartsWithTheActualPercentageWhenStatusBarReturns() {
        val context=object: ContextWrapper(fixture) {
            override fun registerReceiver(receiver: android.content.BroadcastReceiver?,filter: android.content.IntentFilter): android.content.Intent? =
                if(filter.hasAction(android.content.Intent.ACTION_BATTERY_CHANGED)) android.content.Intent(android.content.Intent.ACTION_BATTERY_CHANGED)
                    .putExtra(android.os.BatteryManager.EXTRA_LEVEL,46).putExtra(android.os.BatteryManager.EXTRA_SCALE,100)
                else super.registerReceiver(receiver,filter)
        }
        val visible=mutableStateOf(true)
        ui.mainClock.autoAdvance=false
        ui.setContent {CompositionLocalProvider(LocalContext provides context) {GalaxySwitchOSTheme {
            if(visible.value) DesignStatusBar()
        }}}
        ui.onNodeWithText("46%").assertExists()
        ui.onNodeWithText("100%").assertDoesNotExist()
        ui.runOnIdle {visible.value=false}
        ui.mainClock.advanceTimeByFrame()
        ui.runOnIdle {visible.value=true}
        ui.mainClock.advanceTimeByFrame()
        ui.onNodeWithText("46%").assertExists()
        ui.onNodeWithText("100%").assertDoesNotExist()
    }

    @Test fun originalControlPanelSupportsServiceContextAndThemeCallback() {
        val dark=mutableStateOf(false)
        val closed=mutableStateOf(false)
        ui.setContent {
            CompositionLocalProvider(LocalContext provides instrumentation.targetContext.applicationContext,
                androidx.activity.compose.LocalActivity provides null) {
                GalaxySwitchOSTheme(darkTheme=dark.value) {
                    CompositionLocalProvider(LocalLauncherOutlineColor provides DefaultLauncherAccent) {
                        if(!closed.value) ControlPanelWindow(dark.value,{dark.value=it},{closed.value=true},overlay=true)
                    }
                }
            }
        }
        ui.onNodeWithContentDescription("Configuración rápida").assertIsDisplayed()
        val image=ui.onRoot().captureToImage().asAndroidBitmap()
        File(instrumentation.targetContext.cacheDir,"control-panel-reference.png").outputStream().use {image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        ui.onNodeWithTag("control-panel-selection-2",useUnmergedTree=true).assertIsSelected()
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(dark.value)
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
        ui.waitUntil(3000) {closed.value}
        val manager=instrumentation.targetContext.getSystemService(android.app.UiModeManager::class.java)
        val original=manager.nightMode
        val target=if(original==android.app.UiModeManager.MODE_NIGHT_YES) android.app.UiModeManager.MODE_NIGHT_NO else android.app.UiModeManager.MODE_NIGHT_YES
        val global=try {manager.setNightMode(target);manager.nightMode==target} catch(_: SecurityException) {false}
        finally {runCatching {manager.setNightMode(original)}}
        instrumentation.sendStatus(0,android.os.Bundle().apply {putString("system_theme_switch",if(global) "supported" else "requires_system_settings")})
    }

    @Test fun controllerIndicatorRecognizesGamepadsAndJoysticksAndIgnoresOtherInputs() {
        assertTrue(isControllerInput(android.view.InputDevice.SOURCE_GAMEPAD,false))
        assertTrue(isControllerInput(android.view.InputDevice.SOURCE_JOYSTICK,false))
        assertTrue(isControllerInput(android.view.InputDevice.SOURCE_GAMEPAD or android.view.InputDevice.SOURCE_KEYBOARD,false))
        assertFalse(isControllerInput(android.view.InputDevice.SOURCE_KEYBOARD,false))
        assertFalse(isControllerInput(android.view.InputDevice.SOURCE_TOUCHSCREEN,false))
        assertFalse(isControllerInput(android.view.InputDevice.SOURCE_MOUSE,false))
        assertFalse(isControllerInput(android.view.InputDevice.SOURCE_GAMEPAD,true))
    }

    @Test fun sleepPressDistinguishesTapHoldAndCancellation() {
        val short=java.util.concurrent.atomic.AtomicInteger(0)
        val long=java.util.concurrent.atomic.AtomicInteger(0)
        lateinit var press: SleepButtonPress
        ui.runOnIdle {press=SleepButtonPress({short.incrementAndGet()},{long.incrementAndGet()});press.handleKey(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_BUTTON_A));press.handleKey(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,android.view.KeyEvent.KEYCODE_BUTTON_A))}
        assertEquals(1,short.get());assertEquals(0,long.get())
        ui.runOnIdle {press.handleKey(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_BUTTON_A));press.handleKey(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_BUTTON_A))}
        ui.waitUntil(2000) {long.get()==1}
        ui.runOnIdle {press.handleKey(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,android.view.KeyEvent.KEYCODE_BUTTON_A))}
        assertEquals(1,short.get());assertEquals(1,long.get())
        ui.runOnIdle {press.begin();press.cancel()}
        android.os.SystemClock.sleep(750)
        assertEquals(1,short.get());assertEquals(1,long.get())
    }

    @Test fun nativePromptWaitsForAnyConfiguredAccount() = runBlocking<Unit> {
        val items = nativeReviewFixture()
        for (configured in listOf(setOf("SteamGridDB"), setOf("IGDB"), setOf("SteamGridDB", "IGDB"))) {
            var providers = emptySet<String>()
            var reads = 0
            val flow = NativeGameSetupFlow(fixture, loadCandidates = { reads++; items }, sources = { providers })
            flow.offer()
            assertEquals(0, reads)
            assertEquals(NativeGameSetupStage.WAITING, flow.stage)
            providers = configured
            flow.offer()
            assertEquals(1, reads)
            assertEquals(NativeGameSetupStage.QUESTION, flow.stage)
        }
    }

    @Test fun newNativeGameIsOfferedAfterEmptyScanAndEarlierDismissal() = runBlocking<Unit> {
        val games = nativeReviewFixture()
        var installed = emptyList<LauncherItemDetails>()
        val flow = NativeGameSetupFlow(fixture, loadCandidates = { installed }, sources = { setOf("IGDB") })
        flow.offer()
        assertEquals(NativeGameSetupStage.DONE, flow.stage)
        installed = games.take(1)
        flow.offer()
        assertEquals(installed, flow.candidates)
        flow.dismiss()
        installed = games
        flow.offer()
        assertEquals(NativeGameSetupStage.QUESTION, flow.stage)
        assertEquals(games.drop(1), flow.candidates)
    }

    @Test fun nativePromptAppearsOnHomeAndRemembersDeferredGames() {
        val items=nativeReviewFixture()
        val flow=NativeGameSetupFlow(fixture,loadCandidates={items},sources={setOf("IGDB")})
        val ready=mutableStateOf(false)
        ui.mainClock.autoAdvance=false
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            NativeGameSetupWindow(flow,ready.value,onCompleted={fail("Deferring must not import anything")},onCatalogChanged={})
        }}}
        ui.mainClock.advanceTimeBy(6000)
        assertEquals(NativeGameSetupStage.WAITING,flow.stage)
        ui.runOnIdle {ready.value=true}
        ui.mainClock.advanceTimeByFrame()
        ui.waitUntil(7000) { ui.mainClock.advanceTimeByFrame(); flow.stage==NativeGameSetupStage.QUESTION }
        ui.mainClock.advanceTimeBy(400)
        ui.onNodeWithText("Ahora no").performClick()
        ui.waitUntil(3000) { ui.mainClock.advanceTimeByFrame(); flow.stage==NativeGameSetupStage.DONE }
        assertEquals(flow.candidates.map { it.id }.toSet(), fixture.getSharedPreferences("launcher_preferences",0).getStringSet(NativeGameSetupFlow.HANDLED_IDS, emptySet()))
    }

    @Test fun nativeAutomaticScrapeStartsOnlyAfterReviewAndExcludesDeclassifiedApps() = runBlocking<Unit> {
        val items=nativeReviewFixture()
        var requested=emptyList<AutomaticScrapeTarget>()
        var arrivals=emptyList<HomeRecentTile>()
        val flow=NativeGameSetupFlow(fixture,loadCandidates={items},sources={setOf("IGDB")},scrape={targets,_,_->requested=targets;"Completado"})
        flow.offer()
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            NativeGameSetupWindow(flow,false,onCompleted={arrivals=it},onCatalogChanged={invalidateLauncherCatalogCaches()})
        }}}
        ui.onNodeWithText("Scrapear automáticamente").performClick()
        ui.onNodeWithText("Revisar juego 1 de 2").assertIsDisplayed()
        assertTrue(requested.isEmpty());assertTrue(arrivals.isEmpty())
        ui.onAllNodesWithText("Nombre incorrecto").onFirst().performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("Nombre correcto")
        ui.onNodeWithText("Guardar").performClick()
        ui.onNodeWithText("Siguiente").performClick()
        ui.onNodeWithText("Revisar juego 2 de 2").assertIsDisplayed()
        assertTrue(requested.isEmpty())
        repeat(4) {mediaKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)}
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        assertFalse(nativeGameIsEligible(fixture,items[1]))
        ui.onNodeWithText("Iniciar scrapeo").performClick()
        ui.waitUntil(10000) {flow.stage==NativeGameSetupStage.DONE}
        assertEquals(listOf(items[0].id),requested.map {it.id})
        assertEquals("Nombre correcto",requested.single().title)
        assertEquals(listOf(items[0].id),arrivals.map {it.item.id})
        assertFalse(flow.holdsNativeArrivals)
        ui.onNodeWithTag("details-category-0",true).assertDoesNotExist()
    }

    @Test fun nativeManualModeReviewsAllGamesThenScrapesThenChoosesIconsBeforeArrivals() = runBlocking<Unit> {
        val items=nativeReviewFixture()
        val image=localIconFixture("native-icon.png")
        var calls=0;var arrivals=emptyList<HomeRecentTile>()
        val flow=NativeGameSetupFlow(fixture,loadCandidates={items},sources={setOf("IGDB")},scrape={targets,_,_->
            calls++
            targets.forEach {GameContentStore.save(fixture,it.id,GameSavedContent(icon=image,description="Información preparada"))}
            "Completado"
        })
        flow.offer()
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            NativeGameSetupWindow(flow,false,onCompleted={arrivals=it},onCatalogChanged={})
        }}}
        ui.onNodeWithText("Elegir iconos manualmente").performClick()
        ui.onNodeWithText("Siguiente").performClick()
        assertEquals(0,calls)
        ui.onNodeWithText("Iniciar scrapeo").performClick()
        ui.waitUntil(10000) {flow.stage==NativeGameSetupStage.ICONS}
        assertEquals(1,calls);assertTrue(arrivals.isEmpty());assertTrue(flow.holdsNativeArrivals)
        items.forEachIndexed {index,item->
            ui.waitUntil(5000) {ui.onAllNodesWithText("Juego nativo "+(index+1)+" de 2").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("details-category-0",true).assertDoesNotExist()
            ui.onNodeWithTag("artwork-save",true).performClick()
            ui.waitUntil(10000) {GameContentStore.read(fixture,item.id).icon!=image}
            assertEquals("Información preparada",GameContentStore.read(fixture,item.id).description)
            if(index==0) assertTrue(arrivals.isEmpty())
        }
        ui.waitUntil(10000) {flow.stage==NativeGameSetupStage.DONE}
        assertEquals(items.map {it.id},arrivals.map {it.item.id})
        assertTrue(arrivals.all {it.artworkUri!=null && it.icon!=null})
        assertFalse(flow.holdsNativeArrivals)
    }

    private fun localIconFixture(name: String="manual-icon.png"): String {
        val file=File(folder,name)
        android.graphics.Bitmap.createBitmap(80,120,android.graphics.Bitmap.Config.ARGB_8888).let {bitmap->
            bitmap.eraseColor(android.graphics.Color.CYAN)
            file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
        return android.net.Uri.fromFile(file).toString()
    }

    @Test fun scrapeNoticeOffersThreeChoicesAndManualChoiceWorksWithController() {
        var selected=0
        ui.setContent {GalaxySwitchOSTheme {
            LoadingNoticeWindow(LoadingNotice("¿Cómo quieres scrapear?","Elige una opción."),onConfirm={selected=1},onDismiss={selected=-1},
                confirmText="Scrapear automáticamente",secondaryText="Elegir iconos manualmente",onSecondary={selected=2})
        }}
        ui.onNodeWithText("Ahora no").assertIsDisplayed()
        ui.onNodeWithText("Elegir iconos manualmente").assertIsDisplayed()
        ui.onNodeWithTag("loading-notice-progress").assertDoesNotExist()
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        ui.onNodeWithText("Ahora no").assertIsFocused()
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        ui.onNodeWithText("Scrapear automáticamente").assertIsFocused()
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
        ui.onNodeWithText("Elegir iconos manualmente").assertIsFocused()
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        ui.runOnIdle {assertEquals(2,selected)}
        ui.onNodeWithText("Scrapear automáticamente").performClick()
        ui.runOnIdle {assertEquals(1,selected)}
        ui.onNodeWithText("Ahora no").performClick()
        ui.runOnIdle {assertEquals(-1,selected)}
    }

    @Test fun iconOnlyEditorPreservesTheGameMetadataAndPortraitCover() = runBlocking<Unit> {
        val image=localIconFixture()
        val original=GameSavedContent(icon=image,cover=image,hero=image,logo=image,description="Descripción guardada",developer="Estudio",publisher="Editor",trailer="M7lc1UVf-VE",screenshots=listOf(image),rating="4.5",players=2)
        GameContentStore.save(fixture,"icon-only-fixture",original)
        var saves=0;var closes=0
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("icon-only-fixture","Nombre original"),onDismiss={closes++},onSaved={saves++},iconOnly=true,selectionProgress="ROM 1 de 2")
        }}}
        ui.onNodeWithText("Icono / Grid").assertIsDisplayed()
        ui.onNodeWithText("Portada de la ficha").assertDoesNotExist()
        ui.onNodeWithTag("artwork-complete",true).assertDoesNotExist()
        ui.onNodeWithTag("artwork-name",true).performClick()
        ui.waitUntil(5000) {ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()}
        ui.onNode(hasSetTextAction()).performTextReplacement("Otra búsqueda de imágenes")
        ui.onNodeWithText("Guardar").performClick()
        ui.onNodeWithTag("artwork-save",true).performClick()
        ui.waitUntil(10000) {saves==1 && closes==1}
        val saved=GameContentStore.read(fixture,"icon-only-fixture")
        assertEquals(original.copy(icon=saved.icon),saved)
        assertEquals("Nombre original",LauncherItemMetadata.title(fixture,"icon-only-fixture","fallback"))
        assertTrue(saved.icon.startsWith("file:"))
        assertNotEquals(image,saved.icon)
        assertNotNull(LauncherItemMetadata.artworkUri(fixture,"icon-only-fixture"))
    }

    @Test fun consoleImageIsShownInItsSettingsTile() = runBlocking<Unit> {
        val console="Consola de prueba"
        val icon=GameContentStore.importImage(fixture,localIconFixture())
        GameContentStore.saveForLauncher(fixture,"console:"+console,console,GameSavedContent(icon=icon))
        fixture.getSharedPreferences("library_preferences",0).edit().putStringSet("consoles",setOf(console)).commit()
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            SettingsScreen(themeMode="light",onThemeModeChange={},outlineColor=androidx.compose.ui.graphics.Color.Red,onOutlineColorChange={},hasWallpaper=false,onPickWallpaper={},onRemoveWallpaper={},onBack={},onRomsSaved={})
        }}}
        ui.onNodeWithTag("settings-category-3",true).performClick()
        ui.waitUntil(10000) {ui.onAllNodesWithContentDescription("Imagen de "+console).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("Imagen de "+console).assertIsDisplayed()
        ui.onNodeWithText(console).assertDoesNotExist()
    }

    @Test fun manualRomReviewAdvancesAndThenOffersConsoleArtworkWithoutStackingWindows() = runBlocking<Unit> {
        val fixtureConsole="Consola de prueba"
        fixture.getSharedPreferences("library_preferences",0).edit()
            .putStringSet("consoles",setOf(fixtureConsole))
            .putStringSet("rom_dirs_"+fixtureConsole,setOf("content://com.galaxyswitchos.com.test.romfixture/tree/root"))
            .commit()
        invalidateLibraryEntries()
        try {
            val targets=configuredScrapeTargets(fixture)
            assertEquals("The fixture must expose two ROMs",2,targets.size)
            val icon=localIconFixture()
            targets.take(2).forEach {GameContentStore.save(fixture,it.id,GameSavedContent(icon=icon,description="Datos conservados"))}
            val console=targets.first().console
            GameContentStore.save(fixture,"console:"+console,GameSavedContent(icon=icon))
            ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
                SettingsScreen(themeMode="light",onThemeModeChange={},outlineColor=androidx.compose.ui.graphics.Color.Red,onOutlineColorChange={},hasWallpaper=false,onPickWallpaper={},onRemoveWallpaper={},onBack={},onRomsSaved={})
            }}}
            ui.onNodeWithTag("settings-category-3",true).performClick()
            ui.onNodeWithTag("settings-scrape-pending",true).performClick()
            ui.waitUntil(15000) {ui.onAllNodesWithText("Elegir iconos manualmente").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("Elegir iconos manualmente").performClick()
            targets.take(2).forEachIndexed {index,target->
                ui.waitUntil(15000) {ui.onAllNodesWithText("ROM "+(index+1)+" de "+targets.size+" · "+target.console).fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithTag("game-artwork-window",true).assertExists()
                ui.onNodeWithTag("loading-notice",true).assertDoesNotExist()
                ui.onNodeWithTag("artwork-save",true).performClick()
                ui.waitUntil(10000) {GameContentStore.read(fixture,target.id).icon!=icon}
                assertEquals("Datos conservados",GameContentStore.read(fixture,target.id).description)
            }
            if(targets.size>2) ui.onNodeWithText("Terminar selección").performClick()
            ui.waitUntil(10000) {ui.onAllNodesWithText("Scrapeo finalizado").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("Aceptar").performClick()
            ui.onNodeWithText("¿Elegir imagen de consola?").assertIsDisplayed()
            ui.onNodeWithText("Elegir imagen").performClick()
            ui.onNodeWithTag("loading-notice",true).assertDoesNotExist()
            ui.onNodeWithTag("artwork-save",true).performClick()
            ui.waitUntil(10000) {LauncherItemMetadata.artworkUri(fixture,"console:"+console)!=null}
        } finally {invalidateLauncherCatalogCaches()}
    }

    @Test fun reclassifiedAppsAreDiscoveredImmediatelyAndCompletedArrivalsDoNotRepeat() = runBlocking {
        val manager=fixture.packageManager
        @Suppress("DEPRECATION")
        val app=manager.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER),0)
            .first {it.activityInfo.packageName!=fixture.packageName && it.activityInfo.applicationInfo.category!=android.content.pm.ApplicationInfo.CATEGORY_GAME}
        val id="app:"+app.activityInfo.packageName
        discoverGamePackageArrivals(fixture)
        LauncherItemMetadata.setGame(fixture,id,false,true)
        assertTrue(id in RecentLibraryItems.pendingRomIds(fixture))
        assertTrue(discoverGamePackageArrivals(fixture).any {it.item.id==id})
        RecentLibraryItems.markRomImported(fixture,id)
        LauncherItemMetadata.setGame(fixture,id,false,true)
        assertFalse(id in RecentLibraryItems.pendingRomIds(fixture))
        assertFalse(discoverGamePackageArrivals(fixture).any {it.item.id==id})
        LauncherItemMetadata.setGame(fixture,id,false,false)
        LauncherItemMetadata.setGame(fixture,id,false,true)
        assertTrue(discoverGamePackageArrivals(fixture).any {it.item.id==id})
        LauncherItemMetadata.setGame(fixture,id,false,false)
        assertFalse(id in RecentLibraryItems.pendingRomIds(fixture))
    }

    @Test fun gamePageScrollAcceptsTouchAndControllerReachesBothEnds() {
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameDetailsScreen(GameDetailsContent("scroll-fixture","Scroll fixture",null,null,"Android"),null,{},{})
        }}}
        val panel=ui.onNodeWithTag("game-page-scroll",true)
        val axis=panel.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
        ui.runOnIdle {assertTrue(axis.maxValue()>0);assertEquals(0f,axis.value(),1f)}
        panel.performTouchInput {swipeUp(startY=height*.8f,endY=height*.2f,durationMillis=400)}
        ui.waitForIdle()
        ui.runOnIdle {assertTrue("Touch must move the page",axis.value()>0)}
        repeat(4) {panel.performTouchInput {swipeDown(startY=height*.2f,endY=height*.8f,durationMillis=400)};ui.waitForIdle()}
        ui.runOnIdle {assertEquals("Touch must return to the top",0f,axis.value(),1f)}
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        ui.runOnIdle {assertEquals("Controller must reveal the complete lower section",axis.maxValue(),axis.value(),1f)}
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
        ui.runOnIdle {assertEquals(0f,axis.value(),1f)}
    }

    @Test fun posterLabelsFitAndControllerHintsAlign() {
        ui.setContent { CompositionLocalProvider(LocalContext provides fixture) { GalaxySwitchOSTheme {
            GameDetailsScreen(GameDetailsContent("badge-fixture", "Ficha", null, null, "Nintendo Switch", size = "2,4 GB"), null, {}, {})
        } } }
        for (label in listOf("Edición", "Nintendo Switch", "2,4 GB")) {
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            val text = ui.onNodeWithText(label, useUnmergedTree = true)
            text.assertIsDisplayed().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            assertFalse("$label size=${layout.size} height=${layout.multiParagraph.height} width=${layout.didOverflowWidth}", layout.didOverflowHeight)
            assertTrue(label, text.fetchSemanticsNode().boundsInRoot.height >= results.single().size.height - 1)
        }
        val favorite = ui.onNode(hasClickAction() and hasText("Favoritos")).fetchSemanticsNode().boundsInRoot
        val close = ui.onNode(hasClickAction() and hasText("Cerrar")).fetchSemanticsNode().boundsInRoot
        assertEquals(close.top, favorite.top, 1f)
        assertEquals(close.bottom, favorite.bottom, 1f)
    }

    @Test fun extractionPickerUsesCompactLibraryRows() {
        ui.setContent { CompositionLocalProvider(LocalContext provides fixture) { GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("picker-fixture","Juego"), {}, {})
        } } }
        ui.onNodeWithTag("artwork-source", true).performClick()
        ui.onNodeWithTag("artwork-source-bubble", true).assertIsDisplayed()
        ui.onNodeWithText("Agregar imagen del dispositivo").assertIsDisplayed()
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
        ui.onNodeWithTag("artwork-source-bubble", true).assertDoesNotExist()
    }

    @Test fun completedScrapeCardsAndVideoLayoutDoNotOpenTheKeyboard() = runBlocking {
        GameContentStore.save(fixture,"status-fixture",GameSavedContent(description="Una descripción en español.",trailer="M7lc1UVf-VE",descriptionLanguage="es"))
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("status-fixture","Status Game"),{},{})
        }}}
        ui.onNodeWithText("Opciones de scrapeo").assertDoesNotExist()
        ui.onNodeWithText("Hecho").assertIsDisplayed()
        ui.onNodeWithTag("artwork-option-5",true).assert(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Asignado"))
        ui.onNodeWithTag("artwork-option-7", true).performClick()
        ui.onNodeWithText("Elegir pista de audio").assertIsDisplayed()
        ui.onNodeWithText("Sin pista asignada").assertIsDisplayed()
        ui.onNodeWithText("Volver").performClick()
        ui.onNodeWithText("YouTube").performClick()
        ui.onNodeWithTag("artwork-video-link", true).assertIsDisplayed()
        ui.onNodeWithText("Buscar tráileres").assertIsDisplayed()
        ui.onNodeWithText("Hero", substring = false).assertDoesNotExist()
        val preview=ui.onNodeWithTag("artwork-video-preview",true).getUnclippedBoundsInRoot()
        assertEquals(16f/9f,(preview.right.value-preview.left.value)/(preview.bottom.value-preview.top.value),.02f)
        ui.onNodeWithText("Volver").performClick()
        ui.onNodeWithText("Información",substring=false).performClick()
        ui.onNodeWithText("Descripción").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus) {it()}
        ui.waitForIdle()
        assertFalse(instrumentation.uiAutomation.windows.any {it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD})
        Unit
    }

    @Test fun noticeMayOverlayTheScraperWithoutRemovingIt() {
        val show=mutableStateOf(false)
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("overlay-fixture","Overlay"),{},{})
            if(show.value) LoadingNoticeWindow(LoadingNotice("Buscando","Obteniendo elementos…"))
        }}}
        ui.runOnIdle {show.value=true}
        ui.onNodeWithTag("game-artwork-window",true).assertExists()
        ui.onNodeWithTag("loading-notice",true).assertExists()
        ui.runOnIdle {show.value=false}
        ui.onNodeWithTag("game-artwork-window",true).assertExists()
    }

    @Test fun fullscreenImagesUseSideNavigationDotsAndCloseWithB() = runBlocking {
        GameContentStore.save(fixture,"fullscreen-fixture",GameSavedContent(rating="4.8",ageRating="E10+",ageRatingOrganization="ESRB"))
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameDetailsScreen(GameDetailsContent("fullscreen-fixture","Gallery",null,null,"Nintendo Switch",gallery=List(3) {androidx.compose.ui.graphics.ImageBitmap(32,32)}),null,{},{})
        }}}
        ui.onNodeWithContentDescription("Clasificación E10+").assertExists()
        ui.onNodeWithContentDescription("Valoración: 4.8 de 5 estrellas").assertExists()
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"game-facts-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        ui.onNodeWithTag("game-gallery-0",true).performScrollTo().performClick()
        ui.onNodeWithText("Abrir").performClick()
        ui.onNodeWithTag("game-fullscreen-media",true).assertIsDisplayed()
        ui.onNodeWithTag("game-expanded-dot-0",true).assertIsSelected()
        val prev=ui.onNodeWithTag("game-expanded-prev",true).getUnclippedBoundsInRoot()
        val dot=ui.onNodeWithTag("game-expanded-dot-0",true).getUnclippedBoundsInRoot()
        val next=ui.onNodeWithTag("game-expanded-next",true).getUnclippedBoundsInRoot()
        assertTrue(prev.right<=dot.left && dot.right<=next.left)
        assertTrue(kotlin.math.abs((prev.top.value+prev.bottom.value)/2-(dot.top.value+dot.bottom.value)/2)<3f)
        ui.onNodeWithTag("game-expanded-next",true).performClick()
        ui.onNodeWithTag("game-expanded-dot-1",true).assertIsSelected()
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_L1)
        ui.onNodeWithTag("game-expanded-dot-0",true).assertIsSelected()
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"fullscreen-gallery-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
        ui.onNodeWithTag("game-fullscreen-media",true).assertDoesNotExist()
        Unit
    }

    @Test fun expandedTrailerUsesTheWholeScreenAndClosesWithB() = runBlocking {
        GameContentStore.save(fixture,"video-fullscreen-fixture",GameSavedContent(trailer="M7lc1UVf-VE",descriptionLanguage="es"))
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameDetailsScreen(GameDetailsContent("video-fullscreen-fixture","Video",null,null,"Android"),null,{},{})
        }}}
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_X)
        val bounds=ui.onNodeWithTag("game-fullscreen-media",true).getUnclippedBoundsInRoot()
        assertTrue((bounds.right.value-bounds.left.value)*ui.activity.resources.displayMetrics.density>=ui.activity.window.decorView.width*.95f)
        assertTrue((bounds.bottom.value-bounds.top.value)*ui.activity.resources.displayMetrics.density>=ui.activity.window.decorView.height*.95f)
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
        ui.onNodeWithTag("game-fullscreen-media",true).assertDoesNotExist()
        Unit
    }

    @Test fun trailerLanguagePrefersLatinSpanishThenSpanishThenEnglish() {
        fun video(name: String)=org.json.JSONObject().put("name",name).put("video_id","M7lc1UVf-VE")
        val english=video("Official trailer English")
        val spanish=video("Tráiler español")
        val latin=video("Tráiler español latino")
        assertSame(latin,preferredGameTrailer(listOf(english,spanish,latin)))
        assertSame(spanish,preferredGameTrailer(listOf(english,spanish)))
        assertSame(english,preferredGameTrailer(listOf(english)))
        assertNotNull(esrbRatingResource("E10+","ESRB"));assertNull(esrbRatingResource("12","PEGI"))
    }

    @Test fun romSizeReadsTheFileAndInstalledSizeIncludesAppData() = runBlocking {
        val file=File(folder,"size.rom").apply {writeBytes(ByteArray(2000000))}
        val expected=android.text.format.Formatter.formatFileSize(fixture,file.length())
        assertEquals(expected,realGameSize(fixture,null,android.net.Uri.fromFile(file)))
        val context=instrumentation.targetContext
        val info=context.packageManager.getApplicationInfo(context.packageName,0)
        val stats=context.getSystemService(android.app.usage.StorageStatsManager::class.java).queryStatsForPackage(info.storageUuid ?: android.os.storage.StorageManager.UUID_DEFAULT,context.packageName,android.os.Process.myUserHandle())
        assertEquals(android.text.format.Formatter.formatFileSize(context,stats.appBytes+stats.dataBytes),realGameSize(context,context.packageName,null))
    }

    @Test fun liveTranslationDownloadsItsModelAndProducesSpanish() = runBlocking {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("live_translation")=="true")
        val source="Explore a vast world and save the kingdom. This adventure game lets you discover ancient secrets and travel through forests and mountains."
        val content=spanishGameDescription(instrumentation.targetContext,GameSavedContent(description=source,igdbId=1))
        assertEquals("es",content.descriptionLanguage)
        assertNotEquals(source,content.description)
        assertTrue(content.description.lowercase().contains("mundo"))
        assertEquals(source,content.descriptionOriginal)
    }

    @Test fun openingPreparedPageDoesNotTranslateOrRewriteMetadata() = runBlocking {
        val content=GameSavedContent(description="An existing description kept exactly as it was saved.",descriptionLanguage="en",igdbId=44)
        GameContentStore.save(fixture,"prepare-only-fixture",content)
        val revision=GameContentStore.revision
        val page=prepareGamePage(fixture,GameDetailsContent("prepare-only-fixture","Ready",null,null,"Android"))
        assertEquals(content,page.saved)
        assertEquals(content,GameContentStore.read(fixture,"prepare-only-fixture"))
        assertEquals(revision,GameContentStore.revision)
    }

    @Test fun liveExpansionPreservesThePlayerDocumentAndPlaybackPosition() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("live_youtube")=="true")
        runBlocking {GameContentStore.save(fixture,"continuous-fixture",GameSavedContent(trailer="M7lc1UVf-VE"))}
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameDetailsScreen(GameDetailsContent("continuous-fixture","Continuous",null,null,"Android"),null,{},{})
        }}}
        fun find(view: android.view.View): android.webkit.WebView? {
            if(view is android.webkit.WebView) return view
            if(view is android.view.ViewGroup) for(index in 0 until view.childCount) find(view.getChildAt(index))?.let {return it}
            return null
        }
        lateinit var player: android.webkit.WebView
        ui.runOnIdle {player=find(ui.activity.window.decorView)!!}
        fun status(): org.json.JSONObject {
            val value=java.util.concurrent.atomic.AtomicReference("{}")
            val latch=java.util.concurrent.CountDownLatch(1)
            ui.runOnIdle {player.evaluateJavascript("JSON.stringify({ready:window.galaxyReady===true,state:window.galaxyReady?galaxyPlayer.getPlayerState():-10,time:window.galaxyReady?galaxyPlayer.getCurrentTime():0,marker:window.expansionMarker||'',title:document.title})") {result->value.set(result);latch.countDown()}}
            latch.await(2,java.util.concurrent.TimeUnit.SECONDS)
            return runCatching {org.json.JSONObject(org.json.JSONTokener(value.get()).nextValue().toString())}.getOrDefault(org.json.JSONObject())
        }
        var last=org.json.JSONObject()
        fun awaitPlayback(minimum: Double) {
            val deadline=android.os.SystemClock.uptimeMillis()+30000
            while(android.os.SystemClock.uptimeMillis()<deadline) {
                last=status()
                if(last.optInt("state",-1)==1 && last.optDouble("time")>=minimum) return
                android.os.SystemClock.sleep(250)
            }
            fail("Playback did not continue: "+last)
        }
        awaitPlayback(2.0)
        val before=last.getDouble("time")
        ui.runOnIdle {player.evaluateJavascript("window.expansionMarker='same-document';",null)}
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT);mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT);mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_X)
        ui.onNodeWithTag("game-fullscreen-media",true).assertExists()
        awaitPlayback(before+2.0)
        assertEquals("same-document",last.getString("marker"))
        ui.runOnIdle {
            assertTrue(player.isAttachedToWindow);assertNull(find(ui.activity.window.decorView))
            assertTrue("Expanded player must occupy the screen width",player.width>=player.rootView.width*.95f)
            assertTrue("Expanded player must occupy the screen height",player.height>=player.rootView.height*.95f)
        }
        val dimensions=java.util.concurrent.atomic.AtomicReference("{}")
        val sizeReady=java.util.concurrent.CountDownLatch(1)
        ui.runOnIdle {player.evaluateJavascript("JSON.stringify({w:innerWidth,h:innerHeight,frame:document.getElementById('player').getBoundingClientRect().toJSON()})") {dimensions.set(it);sizeReady.countDown()}}
        assertTrue(sizeReady.await(2,java.util.concurrent.TimeUnit.SECONDS))
        val geometry=org.json.JSONObject(org.json.JSONTokener(dimensions.get()).nextValue().toString())
        val expectedWidth=minOf(geometry.getDouble("w"),geometry.getDouble("h")*16/9)
        assertTrue("Expanded video must grow with its host: "+geometry,geometry.getJSONObject("frame").getDouble("width")>=expectedWidth*.95)
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"expanded-video-size-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        val expanded=last.getDouble("time")
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
        ui.runOnIdle {assertSame(player,find(ui.activity.window.decorView))}
        awaitPlayback(expanded-.25)
        assertEquals("same-document",last.getString("marker"))
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"continuous-trailer-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
    }

    @Test fun coldStartPreparesBothWallpaperAndTheFirstSelectedHero() = runBlocking {
        val file=File(folder,"startup-background.png")
        val bitmap=android.graphics.Bitmap.createBitmap(320,180,android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.MAGENTA)
        file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        val uri=android.net.Uri.fromFile(file).toString()
        fixture.getSharedPreferences("launcher_preferences",0).edit().putString("wallpaper_uri",uri).putBoolean("wallpaper_game_heroes",true).commit()
        val item=RecentLibraryItem("startup-rom","Startup",romUri=android.net.Uri.parse("content://fixture/startup"))
        RecentLibraryItems.record(fixture,item)
        GameContentStore.save(fixture,item.id,GameSavedContent(hero=uri))
        val prepared=prepareHomeBackground(fixture)
        assertEquals(uri,prepared.uri);assertEquals(item.id,prepared.heroId)
        assertNotNull(prepared.bitmap);assertNotNull(prepared.hero)
        assertSame(prepared.hero,GameContentStore.cachedImage(fixture,uri))
        assertSame(prepared.hero,GameContentStore.image(fixture,uri))
        RecentLibraryItems.remove(fixture,item.id)
    }

    @Test fun scraperNameUsesTheDetailsStyleAndEmptyCardsUsePlus() {
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("rename-fixture","Original game"),{},{})
        }}}
        ui.onNodeWithText("Nombre del juego o ROM").assertDoesNotExist()
        assertEquals(7,ui.onAllNodesWithText("+",substring=false).fetchSemanticsNodes().size)
        ui.onNodeWithTag("artwork-name",true).performClick()
        ui.onNodeWithTag("game-artwork-window",true).assertExists()
        ui.onAllNodes(isDialog()).assertCountEquals(1)
        ui.onNode(hasSetTextAction()).performTextReplacement("Updated game")
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_X)
        ui.onNodeWithText("Updated game").assertIsDisplayed()
        ui.onNodeWithTag("game-artwork-window",true).assertExists()
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"scrape-options-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
    }

    @Test fun metadataAccountsShowBothScrapeProviders() {
        ui.mainClock.autoAdvance = false
        ui.setContent {GalaxySwitchOSTheme {
            CompositionLocalProvider(LocalContext provides fixture) {GameSourceAccounts(null,{},remember {androidx.compose.ui.focus.FocusRequester()})}
        }}
        ui.mainClock.advanceTimeBy(400)
        ui.onNodeWithText("Extracción de datos").assertIsDisplayed()
        ui.onNodeWithContentDescription("SteamGridDB").assertIsDisplayed()
        ui.onNodeWithContentDescription("IGDB").assertIsDisplayed()
        ui.onNodeWithText("YouTube").assertDoesNotExist()
        ui.onNodeWithText("Cuentas").assertDoesNotExist()
    }

    @Test fun detailsShowSavedMetadataConsoleAndSeparateManualAndAutomaticScrape() = runBlocking {
        GameContentStore.save(fixture,"details-fixture",GameSavedContent(description="Saved description",developer="Saved studio",publisher="Saved publisher",release="3 mar 2017",genre="Adventure",languages="Español",igdbId=44))
        ui.setContent {GalaxySwitchOSTheme {
            CompositionLocalProvider(LocalContext provides fixture) {
                LauncherItemDetailsWindow(LauncherItemDetails("details-fixture","Fixture Game",console="Nintendo Switch"),{},{})
            }
        }}
        ui.onNodeWithText("DLC disponibles").assertDoesNotExist()
        ui.onNodeWithText("Logros de AR").assertExists()
        ui.onNodeWithText("Fixture Game", substring = false).assertExists()
        ui.onNodeWithTag("details-category-4",true).assertExists()
        ui.waitForIdle()
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"details-redesign-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        ui.onNodeWithText("Saved studio").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Saved publisher").assertExists()
        ui.onNodeWithText("Nintendo Switch").assertExists()
        ui.onNodeWithText("ROM").assertDoesNotExist()
        ui.onNodeWithText("Saved description").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("details-category-1",true).performClick()
        ui.onNodeWithText("Scrapear juego").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Fixture Game", substring = false).assertDoesNotExist()
        ui.onNodeWithText("Scrapeo automático").assertDoesNotExist()
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->
            File(instrumentation.targetContext.getExternalFilesDir(null),"details-scrape-actions-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        }
        ui.onNodeWithText("Scrapear juego").performClick()
        ui.onNodeWithTag("game-artwork-window",true).assertExists()
        ui.onNodeWithTag("details-category-1",true).assertDoesNotExist()
        ui.onNodeWithText("Cerrar").performClick()
        ui.onNodeWithTag("details-category-1",true).assertExists()
        Unit
    }

    @Test fun existingConsoleOffersScrapingOnlyItsOwnRoms() {
        var chosen: String?=null
        ui.setContent {GalaxySwitchOSTheme {
            ConsoleSetupWindow(console="Nintendo Switch",consoles=listOf("Nintendo Switch","Nintendo DS"),formats=".nsp",emulators=emptyList(),emulator="",directories=emptyList(),editing=true,
                onConsole={},onEmulator={},onAddDirectory={},onRemoveDirectory={},onSave={},onDelete={},onDismiss={},onScrape={chosen=it})
        }}
        ui.onNodeWithTag("console-section-3",true).performClick()
        ui.onNodeWithText("Scrapear esta consola").performClick()
        ui.runOnIdle {assertEquals("Nintendo Switch",chosen)}
    }

    @Test fun explicitIndividualScrapeRechecksOnlyTheRequestedCompletedRom() = runBlocking {
        val first=AutomaticScrapeTarget("one-rom","One","Nintendo DS")
        val other=AutomaticScrapeTarget("other-rom","Other","Nintendo Switch")
        GameContentStore.save(fixture,first.id,GameSavedContent(description="Manual",igdbId=10))
        GameContentStore.save(fixture,other.id,GameSavedContent(description="Untouched"))
        fixture.getSharedPreferences("automatic_scrape_v2",0).edit().putStringSet(first.id,setOf("IGDB")).commit()
        val calls=mutableListOf<String>()
        AutomaticConsoleScraper.run(fixture,listOf(first),setOf("IGDB"),force=true,
            search={_,_->error("Stored match should be reused")},
            complete={source,match,draft,_,_->calls.add(source+":"+match.id);draft.copy(developer="Found studio")}) {}
        assertEquals(listOf("IGDB:10"),calls)
        assertEquals("Manual",GameContentStore.read(fixture,first.id).description)
        assertEquals("Found studio",GameContentStore.read(fixture,first.id).developer)
        assertEquals("Untouched",GameContentStore.read(fixture,other.id).description)
    }

    @Test fun sharedArtworkUsesOnlySquareSteamGridImagesAndIgdbKeepsTheGamePage() {
        val portrait=GameSourceImage("portrait","",600,900)
        val wide=GameSourceImage("wide","",920,430)
        val icon=GameSourceImage("icon","",256,256)
        val grid=GameSourceImage("grid","",1024,1024)
        assertEquals(listOf(grid,icon),squareGameIcons(listOf(portrait,wide,icon,grid,GameSourceImage("unknown",""),grid)))
        assertEquals(listOf(GameMediaKind.ICON),automaticMediaKinds("SteamGridDB"))
        assertFalse(GameMediaKind.ICON in automaticMediaKinds("IGDB"))
        assertTrue(GameMediaKind.LOGO in automaticMediaKinds("IGDB"))
        assertTrue(GameSavedContent(cover="old-cover",icon="old-cover").needsSquareSharedIcon())
        assertFalse(GameSavedContent(cover="portrait",icon="manual-square").needsSquareSharedIcon())
    }

    @Test fun igdbOptionalFailurePreservesCoreDataTrailerAndNullRating() {
        val warnings=mutableListOf<String>()
        val content=readIgdbInformation(44,{warnings.add(it)}) {fields->
            when {
                fields.startsWith("summary")->org.json.JSONObject("""{"summary":"Story","genres":[{"name":"Adventure"}],"first_release_date":1488499200,"involved_companies":[{"developer":true,"company":{"name":"Studio"}},{"publisher":true,"company":{"name":"Publisher"}}]}""")
                fields.startsWith("videos")->org.json.JSONObject("""{"videos":[{"name":"Trailer","video_id":"M7lc1UVf-VE"}]}""")
                fields.startsWith("language")->error("Optional field unavailable")
                fields.startsWith("multiplayer")->org.json.JSONObject("""{"multiplayer_modes":[{"onlinemax":4}]}""")
                fields.startsWith("rating")->org.json.JSONObject("""{"rating":null,"total_rating":80}""")
                else->org.json.JSONObject("""{"age_ratings":[{"organization":{"name":"ESRB"},"rating_category":{"rating":"E10+"}}]}""")
            }
        }
        assertEquals("Story",content.description);assertEquals("Studio",content.developer)
        assertEquals("Publisher",content.publisher);assertEquals("Adventure",content.genre)
        assertTrue(content.release.isNotBlank());assertEquals("M7lc1UVf-VE",content.trailer)
        assertEquals("4.0",content.rating);assertEquals(4,content.players);assertEquals("E10+",content.ageRating)
        assertEquals(1,warnings.size)
    }

    @Test fun capturesFillAllEmptySlotsWithoutReplacingManualChoices() {
        val remote="https://example.com/existing.png"
        val hash=java.security.MessageDigest.getInstance("SHA-256").digest(remote.toByteArray()).joinToString("") {"%02x".format(it)}
        val manual="file:///manual.png"
        val saved="file:///game_content/"+hash+".image"
        val merged=mergeGameCaptures(listOf(manual,"",saved),listOf(remote,"new-1","new-2","new-3","new-4","new-5"))
        assertEquals(listOf(manual,"new-1",saved,"new-2","new-3","new-4"),merged)
        assertEquals(merged,mergeGameCaptures(merged,listOf("new-6")))
    }

    @Test fun igdbAliasesMatchOnlyTheCorrectConsoleAndLogosKeepTransparency() {
        val first=GameSourceMatch(1,"Canonical name","Nintendo Switch",listOf("Nombre regional"))
        val wrong=GameSourceMatch(2,"Nombre regional","PlayStation 2")
        assertEquals(first,chooseScrapeMatch("Nombre regional","Nintendo Switch",listOf(wrong,first)))
        assertNull(chooseScrapeMatch("Nombre regional","Nintendo DS",listOf(wrong,first)))
        val images=igdbMediaImages(listOf(org.json.JSONObject("""{"image_id":"logo","width":800,"height":300}""")),true)
        assertTrue(images.single().url.endsWith("logo.png"))
        assertEquals(listOf("IGDB","SteamGridDB"),orderedScrapeSources(setOf("SteamGridDB","IGDB")))
    }

    @Test fun automaticScrapeUsesSteamGridOnlyForMissingIgdbArtwork() = runBlocking {
        val target=AutomaticScrapeTarget("priority-rom","Fixture game","Nintendo Switch")
        val file=File(folder,"art.png")
        val bitmap=android.graphics.Bitmap.createBitmap(8,8,android.graphics.Bitmap.Config.ARGB_8888)
        file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        val uri=android.net.Uri.fromFile(file).toString()
        val calls=mutableListOf<String>()
        AutomaticConsoleScraper.run(fixture,listOf(target),setOf("SteamGridDB","IGDB"),
            search={_,title->listOf(GameSourceMatch(1,title,"Nintendo Switch"))},
            complete={source,_,draft,_,_->
                calls.add(source)
                if(source=="IGDB") draft.copy(description="IGDB description",cover=uri,hero=uri,logo=uri,screenshots=List(6) {uri},igdbId=1)
                else {assertEquals("IGDB description",draft.description);assertTrue(draft.icon.isBlank());draft.copy(icon=uri,sgdbId=2)}
            }) {}
        assertEquals(listOf("IGDB","SteamGridDB"),calls)
        val saved=GameContentStore.read(fixture,target.id)
        assertEquals("IGDB description",saved.description);assertTrue(saved.logo.isNotBlank())
        assertTrue(AutomaticConsoleScraper.pending(fixture,listOf(target),setOf("IGDB","SteamGridDB")).isEmpty())
        calls.clear()
        val second=target.copy(id="priority-complete")
        AutomaticConsoleScraper.run(fixture,listOf(second),setOf("SteamGridDB","IGDB"),
            search={_,title->listOf(GameSourceMatch(1,title))},
            complete={source,_,draft,_,_->calls.add(source);draft.copy(cover="",hero=uri,icon=uri,logo=uri,screenshots=List(6) {uri})}) {}
        assertEquals(listOf("IGDB"),calls)
    }

    @Test fun liveConfiguredIgdbReviewsPreviouslyScrapedGames() = runBlocking {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("live_igdb")=="true")
        val context=instrumentation.targetContext
        Assume.assumeTrue("IGDB" in AutomaticConsoleScraper.providers(context))
        val records=File(context.filesDir,"game_content").listFiles().orEmpty().filter {it.extension=="json"}
            .mapNotNull {runCatching {GameSavedContent.from(org.json.JSONObject(it.readText()))}.getOrNull()}
            .filter {it.igdbId>0}.distinctBy {it.igdbId}.take(3)
        Assume.assumeTrue(records.isNotEmpty())
        val report=org.json.JSONArray()
        for(record in records) {
            val warnings=mutableListOf<String>()
            val data=GameSourceClient.information(context,record.igdbId,"IGDB") {warnings.add(it)}
            val row=org.json.JSONObject().put("id",record.igdbId).put("description",data.description.isNotBlank())
                .put("developer",data.developer.isNotBlank()).put("publisher",data.publisher.isNotBlank())
                .put("release",data.release.isNotBlank()).put("genre",data.genre.isNotBlank()).put("trailer",data.trailer.isNotBlank())
                .put("warnings",org.json.JSONArray(warnings))
            for(kind in listOf(GameMediaKind.COVER,GameMediaKind.HERO,GameMediaKind.LOGO,GameMediaKind.ICON,GameMediaKind.SCREENSHOTS)) {
                row.put(kind.name,GameSourceClient.images(context,"IGDB",record.igdbId,kind).size)
            }
            report.put(row)
        }
        File(context.getExternalFilesDir(null),"igdb-scrape-review.json").writeText(report.toString(2))
        assertTrue(report.length()>0)
    }

    @Test fun directIgdbAuthenticatesCachesRenewsAndRecoversFromExpiredTokens() {
        var clock=1000L
        val session=IgdbDirectSession {clock}
        var tokens=0;var games=0;var reject=false
        val send: (String,Map<String,String>,String,String)->String = {url,headers,body,type->
            assertFalse(url.contains("secret"))
            if(url=="https://id.twitch.tv/oauth2/token") {
                tokens++
                assertEquals("application/x-www-form-urlencoded",type)
                assertTrue(body.contains("client_id=client"))
                assertTrue(body.contains("client_secret=a%26b"))
                assertTrue(body.contains("grant_type=client_credentials"))
                "{\"access_token\":\"token-"+tokens+"\",\"expires_in\":3600}"
            } else {
                games++
                assertEquals("https://api.igdb.com/v4/games",url)
                assertEquals("client",headers["Client-ID"])
                assertEquals("Bearer token-"+tokens,headers["Authorization"])
                assertEquals("fields name; limit 1;",body)
                if(reject) {reject=false;clock+=300;throw GameSourceAccessException(401)}
                "[{\"id\":1,\"name\":\"Fixture\"}]"
            }
        }
        fun query()=session.query("client","a&b","fields name; limit 1;",send=send)
        assertTrue(query().contains("Fixture"))
        clock+=300;query();assertEquals(1,tokens)
        clock+=300;reject=true;query();assertEquals(2,tokens)
        clock+=3600000;query();assertEquals(3,tokens)
        assertEquals(5,games)
    }

    @Test fun igdbAccountUsesDirectCredentialsInsteadOfServerFields() {
        ui.setContent {GalaxySwitchOSTheme {
            androidx.compose.runtime.CompositionLocalProvider(LocalContext provides fixture) {
                GameSourceAccounts("IGDB",{},remember {androidx.compose.ui.focus.FocusRequester()})
            }
        }}
        ui.onNodeWithText("Client ID").assertExists()
        ui.onNodeWithText("Client Secret").assertExists()
        ui.onNodeWithText("Dirección del servidor HTTPS").assertDoesNotExist()
        ui.onNodeWithText("Clave de acceso al servidor").assertDoesNotExist()
    }

    @Test fun automaticScrapeOnlyOffersUnprocessedRomsAndConfiguredProviders() {
        val first=AutomaticScrapeTarget("rom-one","First","Nintendo Switch")
        val second=AutomaticScrapeTarget("rom-two","Second","Nintendo DS")
        assertTrue(AutomaticConsoleScraper.providers(fixture).isEmpty())
        GameSourceCredentials.save(fixture,mapOf("sgdb_key" to "fixture-key"))
        assertEquals(setOf("SteamGridDB"),AutomaticConsoleScraper.providers(fixture))
        GameSourceCredentials.save(fixture,mapOf("igdb_client_id" to "fixture-id","igdb_client_secret" to "fixture-key"))
        assertEquals(setOf("IGDB"),AutomaticConsoleScraper.providers(fixture))
        GameSourceCredentials.save(fixture,mapOf("sgdb_key" to "fixture","igdb_client_id" to "fixture-id","igdb_client_secret" to "fixture"))
        val sources=AutomaticConsoleScraper.providers(fixture)
        assertEquals(setOf("SteamGridDB","IGDB"),sources)
        val targets=listOf(first,second)
        assertEquals(targets,AutomaticConsoleScraper.pending(fixture,targets,sources))
        fixture.getSharedPreferences("automatic_scrape_v2",0).edit().putStringSet(first.id,sources.map(::scrapeCompletionKey).toSet()).commit()
        assertEquals(listOf(second),AutomaticConsoleScraper.pending(fixture,targets,sources))
        fixture.getSharedPreferences("automatic_scrape_v2",0).edit().putStringSet(second.id,setOf(scrapeCompletionKey("SteamGridDB"))).commit()
        assertTrue(AutomaticConsoleScraper.pending(fixture,targets,setOf("SteamGridDB")).isEmpty())
        assertEquals(listOf(second),AutomaticConsoleScraper.pending(fixture,targets,sources))
    }

    @Test fun automaticScrapeContinuesWithIGDBAndDoesNotRepeatCompletedWork() = runBlocking {
        val target=AutomaticScrapeTarget("batch-rom","Fixture Game","Nintendo Switch")
        val sources=setOf("SteamGridDB","IGDB")
        GameContentStore.save(fixture,target.id,GameSavedContent(description="Manual"))
        val searched=mutableListOf<String>()
        val progress=mutableListOf<Float>()
        AutomaticConsoleScraper.run(fixture,listOf(target),sources,
            search={source,title->searched.add(source);if(source=="SteamGridDB") error("Offline") else listOf(GameSourceMatch(77,title,"Nintendo Switch"))},
            complete={source,match,draft,_,_->draft.copy(developer="Studio").withSourceId(source,match.id)}) {it.progress?.let(progress::add)}
        assertEquals(listOf("IGDB","SteamGridDB"),searched)
        assertEquals("Manual",GameContentStore.read(fixture,target.id).description)
        assertEquals("Studio",GameContentStore.read(fixture,target.id).developer)
        assertTrue(AutomaticConsoleScraper.pending(fixture,listOf(target),setOf("IGDB")).isEmpty())
        assertEquals(listOf(target),AutomaticConsoleScraper.pending(fixture,listOf(target),sources))
        assertEquals(1f,progress.last(),0f)
        searched.clear()
        AutomaticConsoleScraper.run(fixture,listOf(target),sources,
            search={source,title->searched.add(source);listOf(GameSourceMatch(88,title))},
            complete={source,match,draft,_,_->draft.withSourceId(source,match.id)}) {}
        assertEquals(listOf("SteamGridDB"),searched)
        assertTrue(AutomaticConsoleScraper.pending(fixture,listOf(target),sources).isEmpty())
    }

    @Test fun scrapeNoticeOffersDeferAndConfirmWithoutAProgressBar() {
        var confirmed=false;var deferred=false
        ui.setContent {GalaxySwitchOSTheme {
            LoadingNoticeWindow(LoadingNotice("¿Scrapear automáticamente?","Dos ROMs pendientes"),onConfirm={confirmed=true},onDismiss={deferred=true})
        }}
        ui.onNodeWithTag("loading-notice-progress").assertDoesNotExist()
        ui.onNodeWithText("Ahora no").performClick()
        ui.runOnIdle {assertTrue(deferred);assertFalse(confirmed)}
        ui.onNodeWithText("Confirmar").performClick()
        ui.runOnIdle {assertTrue(confirmed)}
    }

    @Test fun extractionPickerOrdersSourcesAboveDeviceImages() {
        ui.mainClock.autoAdvance = false
        ui.setContent { CompositionLocalProvider(LocalContext provides fixture) { GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("picker-order", "Juego"), {}, {})
        } } }
        ui.mainClock.advanceTimeBy(400)
        ui.onNodeWithText("IGDB ▾").performClick()
        ui.mainClock.advanceTimeBy(400)
        val rows = listOf("IGDB", "SteamGridDB", "Agregar imagen del dispositivo").map {
            ui.onNodeWithText(it, substring = false).fetchSemanticsNode().boundsInRoot
        }
        assertTrue(rows.zipWithNext().all { (above, below) -> above.bottom <= below.top })
        ui.onNodeWithText("SteamGridDB").performClick()
        ui.mainClock.advanceTimeBy(400)
        ui.onNodeWithText("SteamGridDB ▾").assertIsDisplayed()
    }

    @Test fun optionsSourceChooserAndSectionSaveNeverStackWindows() {
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("fixture-flow","Fixture game"),{},{})
        }}}
        ui.onNodeWithTag("artwork-name",true).assertExists()
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"artwork-redesign-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        ui.onNodeWithText("Buscar",substring=false).assertDoesNotExist()
        ui.onNodeWithText("IGDB ▾").performClick()
        ui.onNodeWithTag("game-artwork-window",useUnmergedTree=true).assertExists()
        ui.onNodeWithTag("artwork-source-bubble",useUnmergedTree=true).assertExists()
        ui.runOnIdle {
            val popup=android.view.inspector.WindowInspector.getGlobalWindowViews().first {root->
                (root.layoutParams as? android.view.WindowManager.LayoutParams)?.type==android.view.WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL
            }
            val flags=(popup.layoutParams as android.view.WindowManager.LayoutParams).flags
            assertTrue("Source menu must be fullscreen before receiving gamepad focus",flags and android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN!=0)
            assertEquals(0,flags and android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        }
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        ui.runOnIdle {
            val popup=android.view.inspector.WindowInspector.getGlobalWindowViews().first {root->
                (root.layoutParams as? android.view.WindowManager.LayoutParams)?.type==android.view.WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL
            }
            assertFalse("Gamepad navigation must not reveal the status bar",popup.rootWindowInsets.isVisible(android.view.WindowInsets.Type.statusBars()))
        }
        val sourceWidth=ui.onNodeWithTag("artwork-source",true).fetchSemanticsNode().boundsInRoot.width
        ui.waitForIdle()
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"source-menu-final.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        val menuWidth=ui.onNodeWithTag("artwork-source-bubble",true).fetchSemanticsNode().boundsInRoot.width
        assertTrue("Source menu must match its button width",kotlin.math.abs(sourceWidth-menuWidth)<3f)
        ui.onNodeWithText("Agregar imagen del dispositivo").assertExists()
        ui.waitForIdle()
        val keyTime=android.os.SystemClock.uptimeMillis()
        for(action in listOf(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.ACTION_UP)) {
            instrumentation.uiAutomation.injectInputEvent(android.view.KeyEvent(keyTime,android.os.SystemClock.uptimeMillis(),action,android.view.KeyEvent.KEYCODE_BUTTON_B,0,0,-1,0,0,android.view.InputDevice.SOURCE_GAMEPAD),true)
        }
        ui.waitUntil(3000) {ui.onAllNodesWithTag("artwork-source-bubble",true).fetchSemanticsNodes().isEmpty()}
        ui.onNodeWithTag("game-artwork-window",true).assertExists()
        ui.onNodeWithText("IGDB ▾").performClick()
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"scrape-source-bubble-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        ui.onNodeWithText("IGDB",substring=false).performClick()
        ui.onNodeWithTag("game-artwork-window",useUnmergedTree=true).assertExists()
        ui.onNodeWithText("Hero").performClick()
        ui.onNodeWithText("Buscar coincidencias").assertExists()
        ui.onNodeWithText("Buscar",substring=false).assertDoesNotExist()
        ui.onNodeWithTag("artwork-section-save",useUnmergedTree=true).performClick()
        ui.onNodeWithTag("artwork-name",true).assertExists()
        assertEquals(GameSavedContent(),GameContentStore.read(fixture,"fixture-flow"))
    }

    @Test fun sharedTileArtworkAndThePortraitCoverAreIndependent() = runBlocking {
        suspend fun image(name: String,width: Int,height: Int): String {
            val file=File(folder,name)
            val bitmap=android.graphics.Bitmap.createBitmap(width,height,android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.GREEN)
            file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
            return GameContentStore.importImage(fixture,android.net.Uri.fromFile(file).toString())
        }
        val portrait=image("portrait.png",60,90)
        val square=image("square.png",128,128)
        var content=GameSavedContent(cover=portrait,icon=square)
        GameContentStore.saveForLauncher(fixture,"fixture-shared-art","Fixture",content)
        assertEquals(square,LauncherItemMetadata.artworkUri(fixture,"fixture-shared-art").toString())
        assertEquals(portrait,GameContentStore.read(fixture,"fixture-shared-art").cover)
        content=content.copy(cover=square,icon=portrait)
        GameContentStore.saveForLauncher(fixture,"fixture-shared-art","Fixture",content)
        assertEquals(portrait,LauncherItemMetadata.artworkUri(fixture,"fixture-shared-art").toString())
        assertEquals(square,GameContentStore.read(fixture,"fixture-shared-art").cover)
        assertEquals(60,LauncherItemMetadata.loadArtworkBitmap(fixture,"fixture-shared-art")!!.width)
    }
    @Test fun sixCaptureSlotsCanBeAssignedAndReplacedIndependently() {
        var content=GameSavedContent(hero="background")
        for(slot in 0..5) content=content.withCapture(slot,"image-"+slot)
        val replaced=content.withCapture(2,"replacement-grid")
        assertEquals(6,replaced.screenshots.size)
        assertEquals("image-0",replaced.screenshots[0])
        assertEquals("replacement-grid",replaced.screenshots[2])
        assertEquals("image-5",replaced.screenshots[5])
        assertEquals("background",replaced.hero)
    }

    @Test fun touchPlaysConfiguredFeedbackOncePerAction() {
        val wave = java.nio.ByteBuffer.allocate(44 + 1600).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        wave.put("RIFF".toByteArray()).putInt(1636).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(1600)
        repeat(800) { wave.putShort(if (it % 20 < 10) 500 else -500) }
        val file = File(folder, "touch.wav").apply { writeBytes(wave.array()) }
        ui.runOnIdle {
            LauncherAudio.resume(fixture)
            LauncherAudio.setTrack(fixture, LauncherSound.CONFIRM, android.net.Uri.fromFile(file).toString())
        }
        try {
            ui.setContent {
                CompositionLocalProvider(LocalContext provides fixture) {
                    androidx.compose.foundation.layout.Column {
                        androidx.compose.material3.Text("Simple", androidx.compose.ui.Modifier.launcherClickable { })
                        androidx.compose.material3.Text("Con sonido propio", androidx.compose.ui.Modifier.launcherClickable {
                            LauncherAudio.play(fixture, LauncherSound.CONFIRM)
                        })
                    }
                }
            }
            val loaded = java.util.concurrent.atomic.AtomicBoolean()
            ui.waitUntil(5000) {
                instrumentation.runOnMainSync {
                    val before = LauncherAudio.actionVersion
                    LauncherAudio.play(fixture, LauncherSound.CONFIRM)
                    loaded.set(LauncherAudio.actionVersion > before)
                }
                loaded.get()
            }
            for (label in listOf("Simple", "Con sonido propio")) {
                val before = ui.runOnIdle { LauncherAudio.actionVersion }
                ui.onNodeWithText(label).performTouchInput { click() }
                ui.runOnIdle { assertEquals(before + 1, LauncherAudio.actionVersion) }
            }
        } finally {
            ui.runOnIdle { LauncherAudio.pause(); LauncherAudio.clearEffects() }
        }
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun inlineTrailerKeepsThePlayerWhilePausingForTheGallery() {
        runBlocking {GameContentStore.save(fixture,"fixture-trailer",GameSavedContent(trailer="M7lc1UVf-VE"))}
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameDetailsScreen(GameDetailsContent("fixture-trailer","Fixture trailer",null,null,"Android"),null,{},{})
        }}}
        ui.waitUntil(10000) {runCatching {ui.onNodeWithTag("game-trailer",useUnmergedTree=true).assertIsSelected();true}.getOrDefault(false)}
        fun find(view: android.view.View): android.webkit.WebView? {
            if(view is android.webkit.WebView) return view
            if(view is android.view.ViewGroup) for(index in 0 until view.childCount) find(view.getChildAt(index))?.let {return it}
            return null
        }
        lateinit var player: android.webkit.WebView
        ui.runOnIdle {player=find(ui.activity.window.decorView)!!;assertEquals(true,player.tag)}
        ui.onNodeWithTag("game-page",useUnmergedTree=true).performKeyInput {pressKey(androidx.compose.ui.input.key.Key.DirectionDown)}
        ui.waitForIdle()
        ui.onNodeWithTag("game-trailer",useUnmergedTree=true).assertIsNotSelected()
        ui.runOnIdle {assertSame(player,find(ui.activity.window.decorView));assertEquals(false,player.tag)}
        ui.onNodeWithTag("game-page",useUnmergedTree=true).performKeyInput {pressKey(androidx.compose.ui.input.key.Key.DirectionUp)}
        ui.waitForIdle()
        ui.onNodeWithTag("game-trailer",useUnmergedTree=true).assertIsSelected()
        ui.runOnIdle {assertSame(player,find(ui.activity.window.decorView));assertEquals(true,player.tag);assertFalse(player.settings.mediaPlaybackRequiresUserGesture)}
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun liveYouTubeStartsWithSoundAndResumesFromThePausedPosition() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("live_youtube")=="true")
        runBlocking {GameContentStore.save(fixture,"fixture-live-video",GameSavedContent(trailer="M7lc1UVf-VE"))}
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameDetailsScreen(GameDetailsContent("fixture-live-video","Fixture trailer",null,null,"Android"),null,{},{})
        }}}
        fun find(view: android.view.View): android.webkit.WebView? {
            if(view is android.webkit.WebView) return view
            if(view is android.view.ViewGroup) for(index in 0 until view.childCount) find(view.getChildAt(index))?.let {return it}
            return null
        }
        fun status(): org.json.JSONObject {
            val value=java.util.concurrent.atomic.AtomicReference("{}")
            val latch=java.util.concurrent.CountDownLatch(1)
            ui.runOnIdle {find(ui.activity.window.decorView)!!.evaluateJavascript("JSON.stringify({ready:window.galaxyReady===true,state:window.galaxyReady?galaxyPlayer.getPlayerState():-10,time:window.galaxyReady?galaxyPlayer.getCurrentTime():0,muted:window.galaxyReady?galaxyPlayer.isMuted():true,title:document.title})") {result->value.set(result);latch.countDown()}}
            latch.await(2,java.util.concurrent.TimeUnit.SECONDS)
            return runCatching {org.json.JSONObject(org.json.JSONTokener(value.get()).nextValue().toString())}.getOrDefault(org.json.JSONObject())
        }
        var last=org.json.JSONObject()
        fun awaitState(state: Int) {
            val deadline=android.os.SystemClock.uptimeMillis()+25000
            while(android.os.SystemClock.uptimeMillis()<deadline) {
                last=status()
                if(last.optInt("state",-99)==state) return
                if(last.optString("title").startsWith("galaxy-video-error:")) break
                android.os.SystemClock.sleep(250)
            }
            fail("YouTube state "+state+" was not reached: "+last)
        }
        awaitState(1)
        assertFalse(last.getBoolean("muted"))
        val playbackDeadline=android.os.SystemClock.uptimeMillis()+10000
        while(last.optDouble("time")<5.0 && android.os.SystemClock.uptimeMillis()<playbackDeadline) {android.os.SystemClock.sleep(250);last=status()}
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->java.io.File(instrumentation.targetContext.getExternalFilesDir(null),"trailer-visual-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
        val detail=java.util.concurrent.atomic.AtomicReference("")
        val done=java.util.concurrent.CountDownLatch(1)
        ui.runOnIdle {find(ui.activity.window.decorView)!!.evaluateJavascript("JSON.stringify({width:innerWidth,height:innerHeight,frame:document.getElementById('player').getBoundingClientRect().toJSON()})") {detail.set(it);done.countDown()}}
        done.await(2,java.util.concurrent.TimeUnit.SECONDS)
        java.io.File(instrumentation.targetContext.getExternalFilesDir(null),"trailer-dom-review.json").writeText(detail.get())
        val geometry=org.json.JSONObject(org.json.JSONTokener(detail.get()).nextValue().toString()).getJSONObject("frame")
        assertTrue("Video frame has no visible height: "+geometry,geometry.getDouble("height")>0)
        val started=last.getDouble("time")
        ui.onNodeWithTag("game-page",useUnmergedTree=true).performKeyInput {pressKey(androidx.compose.ui.input.key.Key.DirectionDown)}
        ui.waitForIdle();awaitState(2)
        val paused=last.getDouble("time")
        assertTrue("Paused "+paused+" before start "+started+"; "+last,paused>=started-.5)
        ui.onNodeWithTag("game-page",useUnmergedTree=true).performKeyInput {pressKey(androidx.compose.ui.input.key.Key.DirectionUp)}
        ui.waitForIdle();awaitState(1)
        assertTrue("Resumed before pause "+paused+"; "+last,last.getDouble("time")>=paused-.5)
    }

    @Test fun gamePagePreparationIncludesAllSelectedArtworkBeforeOpening() = runBlocking {
        val file=File(folder,"prepared.png")
        val bitmap=android.graphics.Bitmap.createBitmap(180,270,android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.MAGENTA)
        file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        val uri=GameContentStore.importImage(fixture,android.net.Uri.fromFile(file).toString())
        val data=GameSavedContent(cover=uri,hero=uri,logo=uri,icon=uri,screenshots=List(6) {uri})
        GameContentStore.save(fixture,"fixture-prepared",data)
        val ready=prepareGamePage(fixture,GameDetailsContent("fixture-prepared","Prepared",null,null,"Android",size="100 MB"))
        assertEquals(data,ready.saved)
        assertNotNull(ready.cover);assertNotNull(ready.hero);assertNotNull(ready.logo)
        assertEquals(6,ready.gallery.size);assertTrue(ready.gallery.all {it!=null})
        assertEquals("100 MB",ready.fileSize)
    }

    @Test fun loadingNoticeDisplaysMeasuredAndIndeterminateProgress() {
        val notice=mutableStateOf(LoadingNotice("Guardando","Aplicando los elementos de scrapeo…",.25f))
        ui.setContent {GalaxySwitchOSTheme {LoadingNoticeWindow(notice.value)}}
        ui.onNodeWithText("Guardando").assertExists()
        val bar=ui.onNodeWithTag("loading-notice-progress",useUnmergedTree=true)
        assertEquals(.25f,bar.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current,.001f)
        ui.runOnIdle {notice.value=notice.value.copy(progress=.75f)}
        ui.onNodeWithText("75 %").assertExists()
        assertEquals(.75f,bar.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current,.001f)
        instrumentation.uiAutomation.takeScreenshot().let {bitmap->
            File(instrumentation.targetContext.getExternalFilesDir(null),"loading-notice-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
        ui.runOnIdle {notice.value=LoadingNotice("Cargando","Leyendo la biblioteca…")}
        ui.onNodeWithText("Espere cargando…").assertIsDisplayed()
        ui.onNodeWithTag("notice-action-strip").assertDoesNotExist()
        val window=ui.onNodeWithTag("loading-notice",true).fetchSemanticsNode().boundsInRoot
        assertTrue(window.height >= window.width * .25f)
        bar.assertDoesNotExist()
    }

    @Test fun scrapingCanBeHiddenWhileItsWorkContinues() = runBlocking<Unit> {
        for (manual in listOf(false, true)) {
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val items = nativeReviewFixture()
            val flow = NativeGameSetupFlow(fixture, loadCandidates = { items }, sources = { setOf("IGDB") },
                scrape = { _, _, report ->
                    report(LoadingNotice("Agregando Android", "Procesando juegos…", .5f))
                    gate.await()
                    "Completado"
                })
            flow.offer()
            flow.start(manual)
            repeat(items.size) { flow.nextReview() }
            val job = launch { flow.scrapeReviewed() }
            kotlinx.coroutines.yield()
            assertEquals(NativeGameSetupStage.SCRAPING, flow.stage)
            flow.scrapeHidden = true
            assertTrue(job.isActive)
            gate.complete(Unit)
            job.join()
            assertEquals(if (manual) NativeGameSetupStage.ICONS else NativeGameSetupStage.FINISHING, flow.stage)
        }
    }

    @Test fun progressNoticeCanBeHiddenWithTouchAndController() {
        var hidden = 0
        ui.setContent { GalaxySwitchOSTheme {
            LoadingNoticeWindow(LoadingNotice("Agregando Nintendo Switch", "Procesando juegos…", .4f), onHide = { hidden++ })
        } }
        ui.onNodeWithText("40 %").assertIsDisplayed()
        ui.onNodeWithText("Ocultar en segundo plano").performClick()
        ui.runOnIdle { assertEquals(1, hidden) }
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        ui.runOnIdle { assertEquals(2, hidden) }
    }

    @Test fun romRemovalRequiresConfirmationAndPreservesItsFile() {
        val file = File(folder,"confirmation-fixture.rom").apply { writeText("fixture") }
        val id = "rom:" + android.net.Uri.fromFile(file)
        var dismissed = false
        ui.setContent { CompositionLocalProvider(LocalContext provides fixture) { GalaxySwitchOSTheme {
            LauncherItemDetailsWindow(LauncherItemDetails(id,"Juego de prueba",uri=android.net.Uri.fromFile(file)),
                onDismiss={dismissed=true}, onMetadataChanged={})
        } } }
        ui.onNodeWithTag("details-category-5",true).performClick()
        ui.onNodeWithText("Quitar de la biblioteca").performClick()
        ui.onNodeWithText("¿Quieres desinstalar este juego?").assertIsDisplayed()
        ui.onNodeWithText("Cancelar").performClick()
        ui.runOnIdle { assertFalse(LauncherItemMetadata.isHidden(fixture,id)); assertFalse(dismissed) }
        ui.onNodeWithText("Quitar de la biblioteca").performClick()
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        ui.runOnIdle { assertTrue(LauncherItemMetadata.isHidden(fixture,id)); assertTrue(dismissed); assertTrue(file.exists()) }
    }

    @Test fun appearanceNoticeGalleryOpensPersistentSamplesAndClosesWithBack() {
        ui.setContent { CompositionLocalProvider(LocalContext provides fixture) { GalaxySwitchOSTheme {
            SettingsScreen(themeMode="light",onThemeModeChange={},outlineColor=androidx.compose.ui.graphics.Color.Blue,onOutlineColorChange={},hasWallpaper=false,onPickWallpaper={},onRemoveWallpaper={},onBack={},onRomsSaved={})
        } } }
        ui.onNodeWithTag("settings-category-2",true).performClick()
        ui.onNodeWithText("Ver ventanas de aviso (provisional)").performScrollTo().performClick()
        val samples = listOf("Carga", "Scrapeo en curso", "Aviso con un botón", "Aviso con dos botones", "Aviso con tres botones", "Confirmación de desinstalación")
        var titleOffset: androidx.compose.ui.geometry.Offset? = null
        samples.forEach { label ->
            ui.onNodeWithText(label).performScrollTo().performClick()
            ui.onNodeWithTag("loading-notice",true).assertExists()
            if (label == "Scrapeo en curso" || label.startsWith("Aviso con")) {
                val title = if (label == "Scrapeo en curso") "Agregando Nintendo Switch" else "Vista previa del aviso"
                val window = ui.onNodeWithTag("loading-notice",true).fetchSemanticsNode().boundsInRoot
                val bounds = ui.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
                val relative = bounds.topLeft - window.topLeft
                titleOffset?.let { expected ->
                    assertEquals(expected.x, relative.x, 1f)
                    assertEquals(expected.y, relative.y, 1f)
                }
                titleOffset = relative
            }
            if (label == "Aviso con un botón") {
                val strip = ui.onNodeWithTag("notice-action-strip",true).fetchSemanticsNode().boundsInRoot
                val button = ui.onNode(hasText("Confirmar") and hasAnyAncestor(hasTestTag("notice-action-strip"))).fetchSemanticsNode().boundsInRoot
                assertEquals(strip.left,button.left,1f)
                assertEquals(strip.right,button.right,1f)
            }
            ui.waitForIdle()
            if (label == "Aviso con un botón" || label == "Aviso con dos botones") {
                instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
                    File(instrumentation.targetContext.getExternalFilesDir(null), if (label == "Aviso con un botón") "notice-one-review.png" else "notice-two-review.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
            ui.onNodeWithTag("loading-notice",true).assertExists()
            mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
            ui.onNodeWithTag("loading-notice",true).assertDoesNotExist()
        }
    }

    @Test fun thirdNoticeButtonStaysFixedWithRealScrapeTextAndControllerCanReachEveryAction() {
        val message = mutableStateOf("Así se muestra la información adicional de esta ventana.")
        var action = -1
        ui.setContent { GalaxySwitchOSTheme {
            LoadingNoticeWindow(LoadingNotice("¿Cómo quieres scrapear?", message.value),
                onConfirm={action=2},onDismiss={action=0},onSecondary={action=1},
                confirmText="Scrapear automáticamente",secondaryText="Elegir iconos manualmente")
        } }
        val before = ui.onNodeWithText("Elegir iconos manualmente").fetchSemanticsNode().boundsInRoot
        ui.runOnIdle { message.value = "Hay 128 ROMs pendientes de 3 consola(s). El modo manual completa los datos con las fuentes configuradas y después permite elegir el icono o grid de cada ROM, una por una." }
        val after = ui.onNodeWithText("Elegir iconos manualmente").fetchSemanticsNode().boundsInRoot
        assertEquals(before, after)
        val strip = ui.onNodeWithTag("notice-action-strip", true).fetchSemanticsNode().boundsInRoot
        assertTrue("El tercer botón no debe entrar en la franja inferior", after.bottom < strip.top)
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        ui.onNodeWithText("Ahora no").assertIsFocused()
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(5000) {action==0}
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        ui.onNodeWithText("Scrapear automáticamente").assertIsFocused()
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(5000) {action==2}
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
        ui.onNodeWithText("Elegir iconos manualmente").assertIsFocused()
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
        ui.waitUntil(5000) {action==1}
        mediaKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        ui.onNodeWithText("Ahora no").assertIsFocused()
        ui.runOnIdle {action=-1}
        ui.onNodeWithText("Elegir iconos manualmente").performTouchInput {click()}
        ui.waitUntil(5000) {action==1}
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            File(instrumentation.targetContext.getExternalFilesDir(null),"fixed-third-button-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
    }

    @Test fun libraryToolsUseConsoleFiltersAndRecentSortingWithoutGridSizeMenu() = runBlocking<Unit> {
        fixture.getSharedPreferences("library_preferences",0).edit()
            .putStringSet("consoles",setOf("Nintendo Switch","PlayStation 2"))
            .putStringSet("rom_dirs_Nintendo Switch",setOf("content://com.galaxyswitchos.com.test.romfixture/tree/root")).commit()
        invalidateLibraryEntries()
        try {
            ui.setContent {CompositionLocalProvider(LocalContext provides fixture, LocalLauncherOutlineColor provides DefaultLauncherAccent) {GalaxySwitchOSTheme {Biblioteca()}}}
            ui.waitUntil(10000) {ui.onAllNodesWithTag("library-entry-0",true).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithContentDescription("Cambiar cuadrícula").assertDoesNotExist()
            mediaKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
            ui.onNodeWithTag("library-tool-0",true).assertIsSelected()
            ui.onNodeWithTag("library-tool-bubble",true).assertExists()
            instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"library-side-label-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
            mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
            ui.onNodeWithTag("library-tool-menu",true).assertExists()
            instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"library-filter-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
            ui.onNodeWithText("Favoritos").assertIsDisplayed().performClick()
            ui.onNodeWithText("No hay juegos en este filtro").assertIsDisplayed()
            mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
            ui.onNodeWithText("ROMs",substring=false).assertDoesNotExist()
            ui.onNodeWithText("Nintendo Switch",substring=false).assertIsDisplayed().performClick()
            ui.onNodeWithTag("library-tool-menu",true).assertDoesNotExist()
            ui.onNodeWithTag("library-tool-0",true).assertIsSelected()
            mediaKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            ui.onNodeWithTag("library-tool-1",true).assertIsSelected()
            mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
            ui.onNodeWithText("Favoritos").assertDoesNotExist()
            ui.onNodeWithText("Nombre: A–Z").assertIsDisplayed()
            ui.onNodeWithText("Nombre: Z–A").assertIsDisplayed()
            ui.onNodeWithText("Recientes").assertIsDisplayed().performClick()
            mediaKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
            ui.onNodeWithTag("library-entry-0",true).assertIsSelected()
            ui.onNodeWithText("Jugar").assertExists()
        } finally {invalidateLibraryEntries()}
    }

    @Test fun emptyLibraryCentersItsMessageAndDisablesBothTools() {
        val intent=android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION") val installed=fixture.packageManager.queryIntentActivities(intent,0)
        installed.forEach {LauncherItemMetadata.setHidden(fixture,"app:"+it.activityInfo.packageName,true)}
        fixture.getSharedPreferences("library_preferences",0).edit().putStringSet("consoles",setOf("Consola pendiente"))
            .putStringSet("rom_dirs_Consola pendiente",setOf("content://com.galaxyswitchos.com.test.romfixture/tree/root")).commit()
        invalidateLibraryEntries()
        val pending=runBlocking {configuredScrapeTargets(fixture)}
        RecentLibraryItems.markRomImportsPending(fixture,pending.map {it.id}.toSet())
        try {
            ui.setContent {CompositionLocalProvider(LocalContext provides fixture, LocalLauncherOutlineColor provides DefaultLauncherAccent) {GalaxySwitchOSTheme {Biblioteca()}}}
            ui.waitUntil(10000) {ui.onAllNodesWithText("No hay juegos ni ROMs agregados").fetchSemanticsNodes().isNotEmpty()}
            val text=ui.onNodeWithText("No hay juegos ni ROMs agregados").fetchSemanticsNode().boundsInRoot
            val root=ui.onRoot().fetchSemanticsNode().boundsInRoot
            assertEquals(root.center.x,text.center.x,2f)
            val content=ui.onNodeWithTag("library-empty-content",true).fetchSemanticsNode().boundsInRoot
            assertEquals(content.center.y,text.center.y,2f)
            ui.onNodeWithContentDescription("Filtro").performClick()
            ui.onNodeWithTag("library-tool-menu",true).assertDoesNotExist()
            mediaKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
            ui.onNodeWithTag("library-tool-0",true).assertIsNotSelected()
        } finally {invalidateLibraryEntries()}
    }

    @Test fun applicationsR3ShowsHiddenAppsAndRomsAndLetsUsRestoreARom() = runBlocking<Unit> {
        fixture.getSharedPreferences("library_preferences",0).edit()
            .putStringSet("consoles",setOf("Nintendo Switch"))
            .putStringSet("rom_dirs_Nintendo Switch",setOf("content://com.galaxyswitchos.com.test.romfixture/tree/root")).commit()
        invalidateLibraryEntries();invalidateLauncherApplicationsCache()
        val targets=configuredScrapeTargets(fixture)
        val rom=targets.first()
        LauncherItemMetadata.setHidden(fixture,rom.id,true)
        LauncherItemMetadata.saveTitle(fixture,rom.id,"AA ROM oculta de prueba")
        LauncherItemMetadata.setHidden(fixture,"app:com.keyboard.com",true)
        LauncherItemMetadata.saveTitle(fixture,"app:com.keyboard.com","AA aplicación oculta de prueba")
        val isolated=object: ContextWrapper(fixture) {override fun getApplicationContext(): Context=this}
        try {
            ui.setContent {CompositionLocalProvider(LocalContext provides isolated, LocalLauncherOutlineColor provides DefaultLauncherAccent) {GalaxySwitchOSTheme {ApplicationsScreen()}}}
            ui.waitUntil(15000) {ui.onAllNodesWithTag("applications-entry-0",true).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("Mostrar ocultos").assertIsDisplayed()
            mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_THUMBR)
            ui.waitUntil(15000) {ui.onAllNodesWithText("AA ROM oculta de prueba").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("applications-grid",true).assertIsSelected()
            ui.onNodeWithText("Mostrar no ocultos").assertIsDisplayed()
            ui.onNodeWithText("Mostrar ocultos").assertDoesNotExist()
            ui.onNodeWithTag("applications-entry-2",true).assertDoesNotExist()
            instrumentation.uiAutomation.takeScreenshot().let {bitmap->File(instrumentation.targetContext.getExternalFilesDir(null),"applications-hidden-review.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
            ui.onNodeWithTag("applications-grid",true).performScrollToNode(hasText("AA aplicación oculta de prueba"))
            ui.onNodeWithText("AA aplicación oculta de prueba").assertIsDisplayed()
            ui.onNodeWithTag("applications-grid",true).performScrollToNode(hasText("AA ROM oculta de prueba"))
            ui.onNodeWithText("AA ROM oculta de prueba").performClick()
            mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_X)
            ui.onNodeWithTag("details-category-4",true).performClick()
            ui.onNodeWithText("Ocultar elemento").performClick()
            ui.runOnIdle {assertFalse(LauncherItemMetadata.isHidden(fixture,rom.id))}
        } finally {invalidateLibraryEntries();invalidateLauncherApplicationsCache()}
    }

    @Test fun youtubeLinksAreValidatedWithoutAcceptingUnrelatedDomains() {
        assertEquals("dQw4w9WgXcQ",youtubeVideoId("https://youtu.be/dQw4w9WgXcQ?t=8"))
        assertEquals("dQw4w9WgXcQ",youtubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(youtubeVideoId("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(youtubeVideoId("javascript:alert(1)"))
    }
    @Test fun originalImageAndSeparateMediaSlotsSurviveReload() = runBlocking {
        val file=File(folder,"original.png")
        val bitmap=android.graphics.Bitmap.createBitmap(1800,900,android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        val local=GameContentStore.importImage(fixture,android.net.Uri.fromFile(file).toString())
        assertEquals(local,GameContentStore.importImage(fixture,local))
        val content=GameSavedContent(description="Fixture description",hero=local,logo=local,screenshots=listOf(local),igdbId=77,sgdbId=88)
        GameContentStore.save(fixture,"fixture",content)
        val reloaded=GameContentStore.read(fixture,"fixture")
        assertEquals(content,reloaded)
        val image=GameContentStore.image(fixture,reloaded.hero,2400)
        assertEquals(1800,image!!.width);assertEquals(900,image.height)
        GameSourceCredentials.save(fixture,mapOf("sgdb_key" to "fixture-secret-value"))
        assertEquals("fixture-secret-value",GameSourceCredentials.read(fixture)["sgdb_key"])
        assertFalse(File(fixture.noBackupFilesDir,"game_sources.enc").readText(Charsets.ISO_8859_1).contains("fixture-secret-value"))
    }
    @Test fun metadataEditorSavesIntoTheGamePage() {
        val closed=mutableStateOf(false)
        ui.setContent {
            CompositionLocalProvider(LocalContext provides fixture) {
                GalaxySwitchOSTheme {
                    if(!closed.value) GameArtworkWindow(LauncherItemDetails("fixture-ui","Fixture game"),{closed.value=true},{})
                    else GameDetailsScreen(GameDetailsContent("fixture-ui","Fixture game",null,null,"Android"),null,{},{})
                }
            }
        }
        ui.onNodeWithText("Información").performClick()
        ui.onNodeWithText("Descripción").performScrollTo().performTextInput("Descripción editada de prueba")
        ui.onNodeWithTag("artwork-section-save",useUnmergedTree=true).performClick()
        assertEquals("",GameContentStore.read(fixture,"fixture-ui").description)
        ui.onNodeWithText("YouTube").performScrollTo().performClick()
        ui.onNodeWithText("Enlace de YouTube del tráiler").performTextInput("https://youtu.be/dQw4w9WgXcQ")
        ui.onNodeWithTag("artwork-section-save",useUnmergedTree=true).performClick()
        ui.onNodeWithTag("artwork-save",true).performClick()
        ui.waitUntil(10000) {closed.value}
        assertEquals("Descripción editada de prueba",GameContentStore.read(fixture,"fixture-ui").description)
        assertEquals("dQw4w9WgXcQ",GameContentStore.read(fixture,"fixture-ui").trailer)
        ui.onNodeWithText("Descripción editada de prueba",substring=true).assertExists()
    }
    @Test fun cancelDoesNotReplaceSavedMetadata() {
        runBlocking {GameContentStore.save(fixture,"fixture-cancel",GameSavedContent(description="Original"))}
        var closed=false
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("fixture-cancel","Fixture game"),{closed=true},{})
        }}}
        ui.onNodeWithText("Información").performClick()
        ui.onNodeWithText("Descripción").performScrollTo().performTextReplacement("Cambio sin guardar")
        ui.onNodeWithText("Volver").performClick()
        ui.onNodeWithText("Información").performScrollTo().performClick()
        ui.onNodeWithText("Descripción").performScrollTo().assertTextContains("Original")
        ui.onNodeWithText("Volver").performClick()
        ui.onNodeWithText("Cerrar").performClick()
        ui.runOnIdle {assertTrue(closed)}
        assertEquals("Original",GameContentStore.read(fixture,"fixture-cancel").description)
    }
    private fun assertKeyboardBackspaceKeepsRenameOpen(tag: String) {
        ui.waitUntil(5000) {
            var visible=false
            ui.runOnIdle {visible=android.view.inspector.WindowInspector.getGlobalWindowViews().any {launcherKeyboardVisible(it)}}
            visible
        }
        repeat(2) {
            mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
            ui.onNodeWithTag(tag).assertExists()
            ui.runOnIdle {assertTrue("B must leave the keyboard open",android.view.inspector.WindowInspector.getGlobalWindowViews().any {launcherKeyboardVisible(it)})}
        }
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_START)
        ui.waitUntil(5000) {ui.onAllNodes(hasTestTag(tag) and hasText("Prueb")).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag(tag).assertTextEquals("Prueb")
    }

    @Test fun keyboardBDeletesTextWithoutClosingDetailsRename() {
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            LauncherItemDetailsWindow(LauncherItemDetails("rom:keyboard-delete","Pruebax",console="Prueba"),{},{})
        }}}
        ui.onNodeWithTag("details-name").performClick()
        assertKeyboardBackspaceKeepsRenameOpen("details-name-editor")
    }

    @Test fun keyboardBDeletesTextWithoutClosingArtworkRename() {
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            GameArtworkWindow(LauncherItemDetails("keyboard-artwork-delete","Pruebax"),{},{})
        }}}
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_X)
        assertKeyboardBackspaceKeepsRenameOpen("artwork-name-editor")
    }

    @Test fun detailsRenameEditsInlineAndSavesWithoutAnotherDialog() {
        var saved=0
        var dismissed=false
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            LauncherItemDetailsWindow(LauncherItemDetails("inline-rename-fixture","Nombre original",console="Prueba"),
                onDismiss={dismissed=true},onMetadataChanged={saved++})
        }}}
        ui.onAllNodes(isDialog()).assertCountEquals(1)
        ui.onNodeWithTag("details-name").performClick()
        ui.onNodeWithTag("details-name-editor").assertExists().performTextReplacement("Nombre actualizado")
        ui.onAllNodes(isDialog()).assertCountEquals(1)
        ui.onNodeWithText("Guardar").assertExists()
        ui.onNode(isDialog()).captureToImage().asAndroidBitmap().let {bitmap ->
            java.io.File(instrumentation.targetContext.getExternalFilesDir(null),"inline-details-rename.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
            }
        }
        ui.onNodeWithText("Guardar").performClick()
        ui.onNodeWithTag("details-name-editor").assertDoesNotExist()
        ui.onNodeWithText("Nombre actualizado").assertExists()
        ui.runOnIdle {assertEquals(1,saved);assertFalse(dismissed)}
        assertEquals("Nombre actualizado",LauncherItemMetadata.title(fixture,"inline-rename-fixture","Nombre original"))
    }

    @Test fun detailsRenameCancelsInlineWithoutChangingSavedName() {
        var saved=0
        var dismissed=false
        ui.setContent {CompositionLocalProvider(LocalContext provides fixture) {GalaxySwitchOSTheme {
            LauncherItemDetailsWindow(LauncherItemDetails("inline-cancel-fixture","Nombre original",console="Prueba"),
                onDismiss={dismissed=true},onMetadataChanged={saved++})
        }}}
        // Let the previous test's system IME exit finish before sending a launcher shortcut.
        ui.waitForIdle()
        android.os.SystemClock.sleep(400)
        mediaKey(android.view.KeyEvent.KEYCODE_BUTTON_Y)
        ui.onNodeWithTag("details-name-editor").assertExists().performTextReplacement("Cambio descartado")
        ui.onAllNodes(isDialog()).assertCountEquals(1)
        ui.onNodeWithText("Cancelar").performClick()
        ui.onNodeWithTag("details-name-editor").assertDoesNotExist()
        ui.onNodeWithText("Nombre original").assertExists()
        ui.runOnIdle {assertEquals(0,saved);assertFalse(dismissed)}
        assertEquals("Nombre original",LauncherItemMetadata.title(fixture,"inline-cancel-fixture","Nombre original"))
    }

}
