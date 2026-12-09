package com.galaxyswitchos.com

import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Artwork and optional editorial content can be supplied independently by future providers. */
// BLOQUE: DATOS Y PREPARACIÓN DEL AFICHE
internal data class GameDetailsContent(
    val id: String,
    val title: String,
    val icon: ImageBitmap?,
    val artworkUri: Uri?,
    val platform: String,
    val description: String? = null,
    val hero: ImageBitmap? = null,
    val logo: ImageBitmap? = null,
    val gallery: List<ImageBitmap> = emptyList(),
    val developer: String? = null,
    val publisher: String? = null,
    val releaseDate: String? = null,
    val genre: String? = null,
    val languages: String? = null,
    val size: String? = null,
    val fileUri: Uri? = null,
    val packageName: String? = null,
)

/** Prepared while the library is still visible, so the first game-page frame is complete. */
internal data class PreparedGamePage(
    val id: String,
    val saved: GameSavedContent,
    val revision: Int,
    val heroUri: String?,
    val hero: ImageBitmap?,
    val cover: ImageBitmap?,
    val logo: ImageBitmap?,
    val gallery: List<ImageBitmap?>,
    val fileSize: String?,
)

internal suspend fun prepareGamePage(
    context: android.content.Context,
    item: GameDetailsContent,
): PreparedGamePage =
    withContext(Dispatchers.IO) {
        val saved = GameContentStore.read(context, item.id)
        if (saved.ageRatingImage.isNotBlank())
            GameContentStore.image(context, saved.ageRatingImage, 256)
        val heroUri =
            saved.hero.takeIf { it.isNotBlank() }
                ?: LauncherItemMetadata.artworkUri(context, item.id)?.toString()
                ?: item.artworkUri?.toString()
        val actualSize = realGameSize(context, item.packageName, item.fileUri)
        PreparedGamePage(
            item.id,
            saved,
            GameContentStore.revision,
            heroUri,
            item.hero ?: heroUri?.let { GameContentStore.image(context, it, 3840) },
            GameContentStore.image(context, saved.cover, 1800),
            fitGameLogo(GameContentStore.image(context, saved.logo, 1200)),
            saved.screenshots.map { GameContentStore.image(context, it, 1200) },
            actualSize ?: item.size,
        )
    }

// BLOQUE: AFICHE: DISTRIBUCIÓN, INFORMACIÓN Y CAPTURAS
@Composable
internal fun GameDetailsScreen(
    item: GameDetailsContent,
    profileImage: ImageBitmap?,
    onPlay: () -> Unit,
    onClose: () -> Unit,
    prepared: PreparedGamePage? = null,
) {
    val u = designUnit()
    val context = LocalContext.current
    val fileSize =
        rememberRealGameSize(item.packageName, item.fileUri, prepared?.fileSize ?: item.size)
    val contentRevision = GameContentStore.revision
    val saved =
        remember(item.id, contentRevision) {
            prepared?.takeIf { it.id == item.id && it.revision == contentRevision }?.saved
                ?: GameContentStore.read(context, item.id)
        }
    val preparedMatches = prepared?.takeIf { it.id == item.id && it.saved == saved }
    val videoId = youtubeVideoId(saved.trailer)
    val trailerSession = remember(videoId) { TrailerPlaybackSession() }
    DisposableEffect(trailerSession) { onDispose { trailerSession.close() } }
    val preferences = remember(context) { context.getSharedPreferences("game_page_favorites", 0) }
    var favorite by
        remember(item.id) {
            mutableStateOf(item.id in preferences.getStringSet("items", emptySet()).orEmpty())
        }
    fun toggleFavorite() {
        LauncherAudio.play(context, LauncherSound.CONFIRM)
        val ids = preferences.getStringSet("items", emptySet()).orEmpty().toMutableSet()
        favorite = !favorite
        if (favorite) ids.add(item.id) else ids.remove(item.id)
        preferences.edit { putStringSet("items", ids) }
    }
    var trailerBounds by remember { mutableStateOf(Rect.Zero) }
    var contentBounds by remember { mutableStateOf(Rect.Zero) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val pageOpacity = remember(item.id) { androidx.compose.animation.core.Animatable(0f) }
    var closing by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        pageOpacity.animateTo(
            1f,
            androidx.compose.animation.core.tween(
                340,
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            ),
        )
    }
    fun closePage() {
        if (!closing) {
            closing = true
            scope.launch {
                pageOpacity.animateTo(
                    0f,
                    androidx.compose.animation.core.tween(
                        280,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing,
                    ),
                )
                onClose()
            }
        }
    }
    val rail by
        remember(scroll) {
            derivedStateOf {
                val position =
                    if (scroll.maxValue == 0) 0f
                    else (scroll.value * 1000L / scroll.maxValue).toFloat() / 1000f
                position to
                    if (scroll.maxValue == 0) 1f
                    else scroll.viewportSize.toFloat() / (scroll.viewportSize + scroll.maxValue)
            }
        }
    var selected by remember(item.id) { mutableIntStateOf(0) }
    var galleryPage by remember(item.id) { mutableIntStateOf(0) }
    var expandedImage by remember(item.id) { mutableIntStateOf(0) }
    var dialog by remember(item.id) { mutableIntStateOf(-1) }
    val playInline =
        videoId != null &&
            dialog < 0 &&
            selected < 3 &&
            trailerVisible(trailerBounds, contentBounds)
    val imageCount = maxOf(6, item.gallery.size, saved.screenshots.size)
    val pageCount = imageCount
    val description =
        saved.description.takeIf { it.isNotBlank() }
            ?: item.description
            ?: "La descripción de este juego todavía no está disponible. Aquí podrás consultar su historia y sus características cuando se añada su información. Este espacio muestra de forma temporal cómo se distribuirá el texto dentro de la ficha, con un máximo de cuatro líneas y la opción de ampliar la descripción para leerla con comodidad."
    fun changeGallery(delta: Int) {
        if (selected >= 3) {
            val target = (galleryPage + selected - 3 + delta).coerceIn(0, imageCount - 1)
            galleryPage =
                galleryPage.coerceIn(
                    (target - 2).coerceAtLeast(0),
                    target.coerceAtMost(imageCount - 3),
                )
            selected = 3 + target - galleryPage
        }
    }
    fun activate() {
        when (selected) {
            0 -> onPlay()
            1 -> {
                LauncherAudio.claimAction()
                dialog = 0
            }
        }
    }
    fun openMedia() {
        if (selected >= 2) {
            if (selected > 2) expandedImage = galleryPage + selected - 3
            dialog = if (selected == 2) 1 else 2
        }
    }
    fun navigate(target: Int) {
        selected = target.coerceIn(0, 5)
        scope.launch { scroll.animateScrollTo(if (selected >= 3) scroll.maxValue else 0) }
    }
    BackHandler {
        LauncherAudio.play(context, LauncherSound.BACK)
        if (dialog >= 0) dialog = -1 else closePage()
    }
    val artwork = rememberLauncherArtwork(item.id, item.icon, fallbackArtworkUri = item.artworkUri)
    val artworkVersion = LauncherItemMetadata.artworkVersion
    val heroUri =
        remember(item.id, item.artworkUri, artworkVersion, saved.hero) {
            saved.hero.takeIf { it.isNotBlank() }?.let(Uri::parse)
                ?: LauncherItemMetadata.artworkUri(context, item.id)
                ?: item.artworkUri
        }
    val windowSize = LocalWindowInfo.current.containerSize
    val heroLimit = maxOf(windowSize.width, windowSize.height).coerceIn(1, 3840)
    val fullSizeHero by
        produceState<ImageBitmap?>(
            preparedMatches?.hero ?: item.hero,
            heroUri,
            item.hero,
            heroLimit,
        ) {
            value =
                preparedMatches?.hero
                    ?: item.hero
                    ?: heroUri?.let { uri ->
                        withContext(Dispatchers.IO) {
                            runCatching {
                                android.graphics.ImageDecoder.decodeBitmap(
                                        android.graphics.ImageDecoder.createSource(
                                            context.contentResolver,
                                            uri,
                                        )
                                    ) { decoder, info, _ ->
                                        val ratio =
                                            minOf(
                                                1f,
                                                heroLimit.toFloat() /
                                                    maxOf(info.size.width, info.size.height),
                                            )
                                        decoder.setTargetSize(
                                            (info.size.width * ratio).toInt().coerceAtLeast(1),
                                            (info.size.height * ratio).toInt().coerceAtLeast(1),
                                        )
                                        decoder.allocator =
                                            android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                                    }
                                    .asImageBitmap()
                            }
                                .getOrNull()
                        }
                    }
        }
    val savedCover by
        produceState<ImageBitmap?>(preparedMatches?.cover, saved.cover) {
            value = preparedMatches?.cover ?: GameContentStore.image(context, saved.cover, 1800)
        }
    val savedLogo by
        produceState<ImageBitmap?>(preparedMatches?.logo, saved.logo, item.logo) {
            value =
                preparedMatches?.logo
                    ?: fitGameLogo(GameContentStore.image(context, saved.logo, 1200) ?: item.logo)
        }
    val blue = remember(savedCover, artwork) { representativeArtworkColor(savedCover ?: artwork) }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                alpha = pageOpacity.value
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
            .background(blue)
            .pointerInput(Unit) {
                // Own the hit area without consuming the scroll gestures handled by children.
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                    }
                }
            }
            .controllerState("game-page", true)
            .controllerKeyInput { event ->
                if (dialog >= 0 || event.type != KeyEventType.KeyDown) false
                else
                    when (event.key) {
                        Key.ButtonB,
                        Key.Back,
                        Key.Escape -> {
                            closePage()
                            true
                        }
                        Key.ButtonY -> {
                            toggleFavorite()
                            true
                        }
                        Key.ButtonX -> {
                            openMedia()
                            true
                        }
                        Key.ButtonA,
                        Key.Enter,
                        Key.DirectionCenter -> {
                            activate()
                            true
                        }
                        Key.ButtonL1 -> {
                            changeGallery(-1)
                            true
                        }
                        Key.ButtonR1 -> {
                            changeGallery(1)
                            true
                        }
                        Key.DirectionDown -> {
                            navigate(if (selected < 3) 3 else selected)
                            true
                        }
                        Key.DirectionUp -> {
                            navigate(0)
                            true
                        }
                        Key.DirectionRight -> {
                            if (selected < 3) navigate(selected + 1)
                            true
                        }
                        Key.DirectionLeft -> {
                            if (selected >= 3) navigate(2) else navigate(selected - 1)
                            true
                        }
                        else -> false
                    }
            }
            .controllerEntryFocus()
    ) {
        if (fullSizeHero != null)
            Image(fullSizeHero!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else
            LauncherItemArtwork(
                item.id,
                item.icon,
                Modifier.fillMaxSize(),
                fallbackArtworkUri = item.artworkUri,
            )
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        *Array(65) { index ->
                            val x = index / 64f
                            val t = ((x - .30f) / .60f).coerceIn(0f, 1f)
                            val smooth = t * t * t * (t * (t * 6 - 15) + 10)
                            x to blue.copy(alpha = 1f - smooth * .82f)
                        }
                    )
                )
        )
        val logoHeadroom = if (savedLogo != null) 72f else 0f
        Column(
            Modifier.fillMaxSize()
                .padding(top = ((190 - logoHeadroom) * u).dp, bottom = (125 * u).dp)
                .onGloballyPositioned { contentBounds = it.boundsInRoot() }
                .controllerState("game-page-scroll", false)
                .verticalScroll(scroll)
                .padding(horizontal = (172 * u).dp)
        ) {
            Row(
                Modifier.fillMaxWidth().height(((666 + logoHeadroom) * u).dp),
                horizontalArrangement = Arrangement.spacedBy((75 * u).dp),
            ) {
                Column(Modifier.width((360 * u).dp).padding(top = (logoHeadroom * u).dp)) {
                    Box(
                        Modifier.fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape((22 * u).dp))
                            .background(Color(0xFF10273E))
                    ) {
                        if (saved.cover.isNotBlank()) {
                            if (savedCover != null)
                                Image(
                                    savedCover!!,
                                    item.title,
                                    Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                        } else
                            LauncherItemArtwork(
                                item.id,
                                item.icon,
                                Modifier.fillMaxSize(),
                                fallbackArtworkUri = item.artworkUri,
                                contentScale = ContentScale.Fit,
                            )
                        if (saved.cover.isBlank() && item.icon == null && item.artworkUri == null)
                            Text(
                                item.title,
                                Modifier.align(Alignment.Center).padding(16.dp),
                                color = Color.White,
                            )
                    }
                    Spacer(Modifier.height((44 * u).dp))
                    PageAction(
                        "Jugar",
                        selected == 0,
                        Modifier.fillMaxWidth().height((80 * u).dp),
                        Color.White,
                    ) {
                        selected = 0
                        onPlay()
                    }
                }
                Column(Modifier.weight(1f).height(((664 + logoHeadroom) * u).dp)) {
                    BoxWithConstraints(
                        Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (savedLogo != null) {
                            val logo = savedLogo!!
                            val width = minOf(maxWidth, (gameLogoWidth(logo) * u).dp)
                            val visibleHeight = minOf(maxHeight, (420 * u).dp, width * (logo.height.toFloat() / logo.width))
                            // Preserve the approved spacing for taller marks; bring short wordmarks closer.
                            val extraDrop = ((215 * u).dp - visibleHeight).coerceIn(0.dp, (38 * u).dp) * 0.65f
                            val drop = minOf((10 * u).dp + extraDrop, (maxHeight - visibleHeight) / 2f)
                            Image(
                                logo,
                                item.title,
                                Modifier.offset(y = drop).width(width).height((420 * u).dp),
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart,
                            )
                        }
                        else
                            Text(
                                item.title,
                                color = Color.White,
                                fontSize = (58 * u).designSp(),
                                fontWeight = FontWeight.Bold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                    }
                    Spacer(Modifier.height((14 * u).dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy((40 * u).dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(Modifier.weight(1f)) {
                            val badgeHeight = (44*u).dp
                            Row(Modifier.height(badgeHeight), horizontalArrangement = Arrangement.spacedBy((9 * u).dp), verticalAlignment = Alignment.CenterVertically) {
                                EditionBadge(item.platform)
                                GameRatingStars(saved.rating)
                                PageBadge(
                                    fileSize ?: "Tamaño: —",
                                    if (fileSize == StorageAccessLabel) {
                                        { openGameStorageAccess(context) }
                                    } else null,
                                )
                            }
                            Spacer(Modifier.height((36 * u).dp))
                            InlineGameDescription(description, selected == 1) {
                                selected = 1
                                dialog = 0
                            }
                            Spacer(Modifier.height((26 * u).dp))
                            GameFacts(
                                saved.players,
                                saved.ageRating,
                                saved.ageRatingImage,
                                saved.ageRatingOrganization,
                            )
                        }
                        Column(Modifier.width((500 * u).dp)) {
                            Box(
                                Modifier.fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .onGloballyPositioned { coords ->
                                        val origin = coords.positionInRoot()
                                        trailerBounds =
                                            Rect(
                                                origin,
                                                androidx.compose.ui.geometry.Size(
                                                    coords.size.width.toFloat(),
                                                    coords.size.height.toFloat(),
                                                ),
                                            )
                                    }
                                    .controllerState("game-trailer", playInline)
                                    .launcherFocusBorder(selected == 2, Color.White, (18*u).dp)
                                    .clip(RoundedCornerShape((18 * u).dp))
                                    .background(blue.copy(alpha = .65f))
                                    
                                    .launcherClickable { selected = 2 }
                            ) {
                                if (videoId != null && dialog != 1)
                                    YouTubeTrailer(
                                        videoId,
                                        modifier = Modifier.fillMaxSize(),
                                        play = playInline,
                                        showExternalLink = false,
                                        sharedSession = trailerSession,
                                    )
                                else
                                    Text(
                                        "▶",
                                        Modifier.align(Alignment.Center),
                                        color = Color.White,
                                        fontSize = (64 * u).designSp(),
                                    )
                                if (selected == 2)
                                    MediaExpandHint(
                                        Modifier.align(Alignment.TopEnd).padding((12 * u).dp)
                                    ) {
                                        selected = 2
                                        dialog = 1
                                    }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height((64 * u).dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy((58 * u).dp),
            ) {
                repeat(3) { index ->
                    val artwork = item.gallery.getOrNull(galleryPage + index)
                    Box(
                        Modifier.weight(1f)
                            .height((330 * u).dp)
                            .launcherFocusBorder(selected == index + 3, Color.White, (22*u).dp)
                                    .clip(RoundedCornerShape((22 * u).dp))
                            .background(Color(0xFF10273E))
                            
                            .controllerState("game-gallery-" + index, selected == index + 3)
                            .launcherClickable { selected = index + 3 },
                        contentAlignment = Alignment.Center,
                    ) {
                        val uri =
                            saved.screenshots.getOrNull(galleryPage + index)?.takeIf {
                                it.isNotBlank()
                            }
                        val ready = preparedMatches?.gallery?.getOrNull(galleryPage + index)
                        if (ready != null)
                            Image(
                                ready,
                                null,
                                Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        else if (uri != null) SourceImage(uri, Modifier.fillMaxSize(), limit = 1200)
                        else if (artwork != null)
                            Image(
                                artwork,
                                "Imagen del juego",
                                Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        else
                            Text(
                                "Imagen " + (galleryPage + index + 1) + "\nNo disponible",
                                color = Color.White.copy(alpha = .7f),
                                fontSize = (26 * u).designSp(),
                            )
                        if (selected == index + 3)
                            MediaExpandHint(
                                Modifier.align(Alignment.BottomEnd).padding((14 * u).dp)
                            ) {
                                selected = index + 3
                                expandedImage = galleryPage + index
                                dialog = 2
                            }
                    }
                }
            }
            Row(
                Modifier.align(Alignment.CenterHorizontally).padding(vertical = (30 * u).dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((22 * u).dp),
            ) {
                Box(Modifier.launcherClickable { changeGallery(-1) }) { ShoulderBadge("L1") }
                repeat(pageCount) { index ->
                    Box(
                        Modifier.size((16 * u).dp)
                            .background(
                                if (index == galleryPage + maxOf(0, selected - 3)) Color.White
                                else Color.Gray,
                                CircleShape,
                            )
                    )
                }
                Box(Modifier.launcherClickable { changeGallery(1) }) { ShoulderBadge("R1") }
            }
            Text(
                "│ Información del desarrollador",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = (36 * u).designSp(),
            )
            Row(
                Modifier.padding(top = (24 * u).dp)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape((24 * u).dp))
                    .padding((30 * u).dp),
                horizontalArrangement = Arrangement.spacedBy((55 * u).dp),
            ) {
                Text(
                    "Desarrollador: " +
                        (saved.developer.takeIf { it.isNotBlank() } ?: item.developer ?: "—") +
                        "\nEditor: " +
                        (saved.publisher.takeIf { it.isNotBlank() } ?: item.publisher ?: "—") +
                        "\nLanzamiento: " +
                        (saved.release.takeIf { it.isNotBlank() } ?: item.releaseDate ?: "—"),
                    Modifier.weight(1f),
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = (24 * u).designSp(),
                    lineHeight = (42 * u).designSp(),
                )
                Text(
                    "Género: " +
                        (saved.genre.takeIf { it.isNotBlank() } ?: item.genre ?: "—") +
                        "\nTamaño: " +
                        (fileSize ?: "—"),
                    Modifier.weight(1f),
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = (24 * u).designSp(),
                    lineHeight = (42 * u).designSp(),
                )
                Text(
                    "Idiomas\n" +
                        (saved.languages.takeIf { it.isNotBlank() }
                            ?: item.languages
                            ?: "Información no disponible"),
                    Modifier.weight(1f),
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = (24 * u).designSp(),
                    lineHeight = (42 * u).designSp(),
                )
            }
            Spacer(Modifier.height((8 * u).dp))
        }
        Row(
            Modifier.fillMaxWidth().height((170 * u).dp).padding(horizontal = (60 * u).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            CompositionLocalProvider(LocalLauncherBackdropInk provides null) {
                DesignStatusBar(lightForeground = true, inset = false)
            }
            if (profileImage != null)
                Image(
                    profileImage,
                    "Perfil",
                    Modifier.padding(start = (32 * u).dp)
                        .size((96 * u).dp)
                        .clip(CircleShape)
                        .border((4 * u).dp, Color.White, CircleShape),
                    contentScale = ContentScale.Crop,
                )
        }
        DesignScrollRail(
            rail.first,
            rail.second,
            Modifier.align(Alignment.CenterEnd)
                .padding(end = (55 * u).dp)
                .width((14 * u).dp)
                .height((600 * u).dp),
        )
        DesignDeviceMark(Modifier.align(Alignment.BottomStart), fixedWhite = true)
        Row(
            Modifier.align(Alignment.BottomEnd).padding(16.dp).offset(y = (8*u).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((16 * u).dp),
        ) {
            val ink = MaterialTheme.colorScheme.onSurface
            ControllerHints(listOf("Y" to "Favoritos"),
                modifier = Modifier.semantics { stateDescription = if (favorite) "En favoritos" else "Sin marcar" },
                afterGlyph = {
                Canvas(Modifier.size((12*u).dp, (34*u).dp)) {
                    drawLine(ink.copy(alpha = .45f), Offset(size.width, 0f), Offset(0f, size.height), (2*u).dp.toPx())
                }
                Canvas(Modifier.size((31*u).dp)) {
                    val w = size.width
                    val h = size.height
                    val heart = Path().apply {
                        moveTo(w*.5f, h*.9f)
                        cubicTo(-w*.25f, h*.36f, w*.19f, -h*.09f, w*.5f, h*.27f)
                        cubicTo(w*.81f, -h*.09f, w*1.25f, h*.36f, w*.5f, h*.9f)
                        close()
                    }
                    if (favorite) drawPath(heart, Color(0xFFE63C51))
                    else drawPath(heart, ink, style = Stroke(w*.075f))
                }
                }
            ) { toggleFavorite() }
            ControllerHints(listOf("B" to "Cerrar"), containerColor = MaterialTheme.colorScheme.surface) { closePage() }
        }
    }
    if (dialog == 0)
        LauncherPrompt(
            onDismissRequest = { dialog = -1 },
            title = {
                ImmersiveDialogChrome()
                Text(item.title)
            },
            text = {
                Text(
                    description,
                    Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = touchAction(LauncherSound.BACK, { dialog = -1 })) { Text("Cerrar") } },
        )
    if (dialog >= 1) {
        val available =
            (0 until imageCount).filter {
                saved.screenshots.getOrNull(it)?.isNotBlank() == true ||
                    item.gallery.getOrNull(it) != null
            }
        fun moveExpanded(delta: Int) {
            if (available.isEmpty()) return
            val position = available.indexOf(expandedImage).coerceAtLeast(0)
            expandedImage = available[(position + delta).coerceIn(0, available.lastIndex)]
        }
        Dialog(
            onDismissRequest = { dialog = -1 },
            properties =
                DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            ImmersiveDialogChrome()
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black)
                    .controllerState("game-fullscreen-media", true)
                    .controllerKeyInput { event ->
                        if (event.type != KeyEventType.KeyDown) false
                        else
                            when (event.key) {
                                Key.ButtonB,
                                Key.Back,
                                Key.Escape -> {
                                    dialog = -1
                                    true
                                }
                                Key.ButtonL1 -> {
                                    if (dialog >= 2) moveExpanded(-1)
                                    true
                                }
                                Key.ButtonR1 -> {
                                    if (dialog >= 2) moveExpanded(1)
                                    true
                                }
                                else -> false
                            }
                    }
                    .controllerEntryFocus()
            ) {
                if (dialog == 1) {
                    if (videoId != null)
                        YouTubeTrailer(
                            videoId,
                            Modifier.align(Alignment.Center).fillMaxSize(),
                            play = true,
                            showExternalLink = false,
                            sharedSession = trailerSession,
                        )
                } else {
                    Box(
                        Modifier.fillMaxSize()
                            .padding(start = (30 * u).dp, end = (30 * u).dp, bottom = (100 * u).dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val uri =
                            saved.screenshots.getOrNull(expandedImage)?.takeIf { it.isNotBlank() }
                        val image = item.gallery.getOrNull(expandedImage)
                        if (uri != null)
                            SourceImage(
                                uri,
                                Modifier.fillMaxSize(),
                                limit = 3840,
                                scale = ContentScale.Fit,
                            )
                        else if (image != null)
                            Image(
                                image,
                                null,
                                Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        else Text("Imagen no disponible", color = Color.White)
                    }
                    Row(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = (36 * u).dp),
                        horizontalArrangement = Arrangement.spacedBy((22 * u).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.controllerState("game-expanded-prev", false).launcherClickable {
                                moveExpanded(-1)
                            }
                        ) {
                            ShoulderBadge("L1")
                        }
                        available.forEach { index ->
                            Box(
                                Modifier.controllerState(
                                        "game-expanded-dot-" + index,
                                        index == expandedImage,
                                    )
                                    .size((17 * u).dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (index == expandedImage) Color.White else Color.Gray
                                    )
                                    .launcherClickable { expandedImage = index }
                            )
                        }
                        Box(
                            Modifier.controllerState("game-expanded-next", false).launcherClickable {
                                moveExpanded(1)
                            }
                        ) {
                            ShoulderBadge("R1")
                        }
                    }
                }
                ControllerHints(
                    listOf("B" to "Cerrar"),
                    Modifier.align(Alignment.BottomEnd).padding((24 * u).dp),
                ) {
                    dialog = -1
                }
            }
        }
    }
}

// BLOQUE: BOTONES E INDICADORES DEL AFICHE
private fun platformBadgeColor(name: String): Color {
    val key = name.lowercase()
    return when {
        "switch" in key || "virtual boy" in key -> Color(0xFFE60012)
        "gamecube" in key || "advance" in key -> Color(0xFF60459B)
        "wii u" in key -> Color(0xFF009AC7)
        "wii" in key -> Color(0xFF69C5E8)
        "android" in key -> Color(0xFF3DDC84)
        "playstation" in key -> Color(0xFF15459C)
        "dreamcast" in key -> Color(0xFFED6424)
        "sega" in key -> Color(0xFF1457A7)
        "super nintendo" in key -> Color(0xFF8265A6)
        "nintendo 64" in key -> Color(0xFF27853C)
        "nintendo" in key -> Color(0xFFC62B36)
        "game boy" in key -> Color(0xFF93AE54)
        "xbox" in key -> Color(0xFF107C10)
        "atari" in key -> Color(0xFFC32938)
        "neo geo" in key -> Color(0xFFE6AD27)
        else -> Color(0xFF435878)
    }
}

@Composable
private fun EditionBadge(platform: String) {
    val u = designUnit()
    val color = platformBadgeColor(platform)
    Row(Modifier.fillMaxHeight().clip(RoundedCornerShape((12*u).dp)).background(Color.White), verticalAlignment = Alignment.CenterVertically) {
        Text("Edición", maxLines = 1, softWrap = false, modifier = Modifier.padding(start = (16*u).dp, end = (6*u).dp, top = (5*u).dp, bottom = (5*u).dp), color = Color.Black, fontWeight = FontWeight.Bold, lineHeight = (32*u).designSp(), fontSize = (23*u).designSp())
        Box(Modifier.fillMaxHeight().drawBehind {
            val inset = (12*u).dp.toPx()
            drawPath(Path().apply {
                moveTo(inset, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height)
                lineTo(0f, size.height); close()
            }, color)
        }.padding(start = (24*u).dp, end = (16*u).dp, top = (5*u).dp, bottom = (5*u).dp), contentAlignment = Alignment.Center) { Text(platform,
            color = Color.White, fontWeight = FontWeight.Bold, lineHeight = (32*u).designSp(), fontSize = (23*u).designSp(), maxLines = 1) }
    }
}

@Composable
private fun PageBadge(label: String, onClick: (() -> Unit)? = null) {
    val u = designUnit()
    Box(Modifier.fillMaxHeight()
        .then(if (onClick != null) Modifier.launcherClickable(onClick = onClick) else Modifier)
        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape((12*u).dp))
        .padding(horizontal = (16*u).dp, vertical = (5*u).dp), contentAlignment = Alignment.Center) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
            fontWeight = FontWeight.Bold, lineHeight = (32*u).designSp(), fontSize = (23*u).designSp())
    }
}

@Composable
private fun PageAction(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    color: Color,
    onClick: () -> Unit,
) {
    val u = designUnit()
    val shape = RoundedCornerShape((40 * u).dp)
    Box(
        modifier
            .launcherFocusBorder(selected, Color.White, (40*u).dp)
            .clip(shape)
            .background(color)
            .controllerState("game-action-" + label, selected)
            .launcherClickable(onClick = onClick)
            .padding(horizontal = (18 * u).dp, vertical = (10 * u).dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((12 * u).dp),
        ) {
            if (label == "Jugar") ControllerButtonGlyph("A")
            Text(
                label,
                color = Color.Black,
                fontSize = (30 * u).designSp(),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun MediaExpandHint(modifier: Modifier, onClick: () -> Unit) {
    MediaActionBadge("X", "Abrir", Color.Black, modifier, onClick)
}

@Composable
internal fun MediaActionBadge(
    button: String,
    label: String,
    color: Color,
    modifier: Modifier,
    onClick: (() -> Unit)? = null,
) {
    val u = designUnit()
    Box(
        modifier
            .clip(RoundedCornerShape((10 * u).dp))
            .background(Color.White)
            .then(if (onClick != null) Modifier.launcherClickable(onClick = onClick) else Modifier)
            .padding((9 * u).dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((10 * u).dp),
        ) {
            ControllerButtonGlyph(button)
            Text(
                label,
                color = color,
                fontSize = (24 * u).designSp(),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

// BLOQUE: DESCRIPCIÓN Y DATOS DEL JUEGO
@Composable
private fun InlineGameDescription(description: String, selected: Boolean, onMore: () -> Unit) {
    val u = designUnit()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style =
        TextStyle(
            fontSize = (25 * u).designSp(),
            lineHeight = (40 * u).designSp(),
            color = Color.White,
        )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = with(density) { maxWidth.roundToPx() }
        val suffix = " Ver más"
        val linkStyle = style.copy(fontWeight = FontWeight.Bold)
        val suffixWidth =
            measurer.measure(suffix, linkStyle).size.width +
                with(density) { (18 * u).dp.roundToPx() }
        val prefix =
            remember(description, width, style) {
                val constraints = Constraints(maxWidth = width)
                if (
                    measurer
                        .measure(description + suffix + "   ", style, constraints = constraints)
                        .lineCount <= 4
                )
                    description
                else {
                    var low = 0
                    var high = description.length
                    while (low < high) {
                        val mid = (low + high + 1) / 2
                        if (
                            measurer
                                .measure(
                                    description.take(mid).trimEnd() + "…" + suffix + "   ",
                                    style,
                                    constraints = constraints,
                                )
                                .lineCount <= 4
                        )
                            low = mid
                        else high = mid - 1
                    }
                    description
                        .take(low)
                        .trimEnd()
                        .substringBeforeLast(' ', description.take(low).trimEnd()) + "…"
                }
            }
        val text = buildAnnotatedString {
            append(prefix)
            appendInlineContent("more", suffix)
        }
        Text(
            text,
            style = style,
            maxLines = 4,
            inlineContent =
                mapOf(
                    "more" to
                        InlineTextContent(
                            Placeholder(
                                with(density) { suffixWidth.toSp() },
                                (40 * u).designSp(),
                                PlaceholderVerticalAlign.Center,
                            )
                        ) {
                            Text(
                                " Ver más",
                                Modifier.launcherFocusBorder(selected, Color.White, (4*u).dp)
                                    .launcherClickable(onClick = onMore),
                                color = Color(0xFFFFD12F),
                                style = linkStyle,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                ),
        )
    }
}

@Composable
private fun GameFacts(
    players: Int = 0,
    ageRating: String = "",
    ratingImage: String = "",
    ratingOrganization: String = "",
) {
    val u = designUnit()
    Row(
        horizontalArrangement = Arrangement.spacedBy((38 * u).dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (esrbRatingResource(ageRating, ratingOrganization) != null)
                Image(
                    androidx.compose.ui.res.painterResource(
                        esrbRatingResource(ageRating, ratingOrganization)!!
                    ),
                    "Clasificación " + ageRating,
                    Modifier.padding(top = (10 * u).dp).size((70 * u).dp, (94 * u).dp),
                    contentScale = ContentScale.Fit,
                )
            else if (ratingImage.isNotBlank())
                SourceImage(
                    ratingImage,
                    Modifier.padding(top = (10 * u).dp).size((70 * u).dp, (94 * u).dp),
                    limit = 256,
                    scale = ContentScale.Fit,
                )
            else
                Text(
                    when (ageRating) {
                        "E" -> "Para todos"
                        "E10+" -> "Mayores de 10"
                        "T" -> "Adolescentes"
                        "M" -> "Mayores de 17"
                        "AO" -> "Solo adultos"
                        "" -> "Sin clasificación"
                        else -> ratingOrganization + " " + ageRating
                    },
                    color = Color.White,
                    fontSize = (20 * u).designSp(),
                )
        }
        Column {
            Text("Jugadores", color = Color.White, fontSize = (20 * u).designSp())
            Canvas(Modifier.padding(top = (14 * u).dp).size((128 * u).dp, (66 * u).dp)) {
                repeat(4) { i ->
                    val c =
                        if (i < players.coerceIn(0, 4)) Color.White
                        else Color.White.copy(alpha = .35f)
                    val x = size.width * (i + .5f) / 4
                    drawCircle(c, size.width * .063f, Offset(x, size.height * .19f))
                    val body =
                        Path().apply {
                            moveTo(x - size.width * .067f, size.height * .42f)
                            quadraticTo(
                                x - size.width * .08f,
                                size.height * .65f,
                                x,
                                size.height * .98f,
                            )
                            quadraticTo(
                                x + size.width * .08f,
                                size.height * .65f,
                                x + size.width * .067f,
                                size.height * .42f,
                            )
                            close()
                        }
                    drawPath(body, c)
                }
            }
        }
        Column {
            Text("Compatibles", color = Color.White, fontSize = (20 * u).designSp())
            Row(
                Modifier.padding(top = (14 * u).dp),
                horizontalArrangement = Arrangement.spacedBy((18 * u).dp),
            ) {
                CompatibilityGlyph("Mando Pro")
                CompatibilityGlyph("Joy-Con")
                CompatibilityGlyph("Portátil")
                CompatibilityGlyph("TV")
            }
        }
    }
}

@Composable
private fun CompatibilityGlyph(kind: String) {
    val u = designUnit()
    val frame = Modifier.size((82 * u).dp, (65 * u).dp)
    if (kind == "Portátil") {
        DeviceGlyph(Modifier.size((140*u).dp, (65*u).dp), Color.White, kind) { 1f }
        return
    }
    Canvas(frame.semantics { contentDescription = kind }) {
        val w = size.width
        val h = size.height
        if (kind == "TV") {
            drawRoundRect(
                Color.White,
                Offset(w * .04f, h * .08f),
                Size(w * .92f, h * .65f),
                CornerRadius(w * .04f),
                style = Stroke(w * .04f),
            )
            drawLine(Color.White, Offset(w * .5f, h * .73f), Offset(w * .5f, h * .95f), w * .05f)
            drawLine(Color.White, Offset(w * .25f, h * .95f), Offset(w * .75f, h * .95f), w * .05f)
        } else if (kind == "Joy-Con") {
            drawRoundRect(
                Color.White,
                Offset(w * .12f, h * .05f),
                Size(w * .3f, h * .88f),
                CornerRadius(w * .12f),
                style = Stroke(w * .04f),
            )
            drawRoundRect(
                Color.White,
                Offset(w * .58f, h * .05f),
                Size(w * .3f, h * .88f),
                CornerRadius(w * .12f),
                style = Stroke(w * .04f),
            )
            drawCircle(Color.White, w * .055f, Offset(w * .27f, h * .29f))
            drawCircle(Color.White, w * .055f, Offset(w * .73f, h * .66f))
            drawLine(Color.White, Offset(w * .20f, h * .65f), Offset(w * .34f, h * .65f), w * .035f)
            drawLine(Color.White, Offset(w * .27f, h * .55f), Offset(w * .27f, h * .75f), w * .035f)
            repeat(4) { i ->
                drawCircle(
                    Color.White,
                    w * .025f,
                    Offset(w * (if (i % 2 == 0) .68f else .78f), h * (if (i < 2) .25f else .38f)),
                )
            }
        } else {
            val body =
                Path().apply {
                    moveTo(w * .25f, h * .17f)
                    quadraticTo(w * .07f, 0f, w * .02f, h * .87f)
                    quadraticTo(w * .12f, h, w * .32f, h * .63f)
                    lineTo(w * .68f, h * .63f)
                    quadraticTo(w * .88f, h, w * .98f, h * .87f)
                    quadraticTo(w * .93f, 0f, w * .75f, h * .17f)
                    close()
                }
            drawPath(body, Color.White)
            drawLine(
                Color(0xFF223953),
                Offset(w * .22f, h * .29f),
                Offset(w * .22f, h * .53f),
                w * .055f,
            )
            drawLine(
                Color(0xFF223953),
                Offset(w * .14f, h * .41f),
                Offset(w * .30f, h * .41f),
                w * .055f,
            )
            repeat(4) { i ->
                drawCircle(
                    Color(0xFF223953),
                    w * .035f,
                    Offset(w * (if (i % 2 == 0) .73f else .83f), h * (if (i < 2) .32f else .50f)),
                )
            }
        }
    }
}

// BLOQUE: VALORACIÓN Y CLASIFICACIÓN POR EDADES
@Composable
private fun GameRatingStars(value: String) {
    val u = designUnit()
    val ink = MaterialTheme.colorScheme.onSurface
    val rating = value.toFloatOrNull()?.coerceIn(0f, 5f)
    Row(
        Modifier.fillMaxHeight().background(MaterialTheme.colorScheme.surface, RoundedCornerShape((12*u).dp))
            .padding(horizontal = (14 * u).dp, vertical = (5*u).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((9 * u).dp),
    ) {
        Canvas(
            Modifier.size((132 * u).dp, (25 * u).dp).semantics {
                contentDescription =
                    if (rating != null) "Valoración: " + rating + " de 5 estrellas"
                    else "Sin valoración"
            }
        ) {
            repeat(5) { index ->
                val cell = size.width / 5
                val cx = cell * (index + .5f)
                val cy = size.height / 2
                val radius = minOf(cell, size.height) * .47f
                val star = Path()
                repeat(10) { point ->
                    val angle = Math.PI * point / 5 - Math.PI / 2
                    val r = if (point % 2 == 0) radius else radius * .43f
                    val x = cx + kotlin.math.cos(angle).toFloat() * r
                    val y = cy + kotlin.math.sin(angle).toFloat() * r
                    if (point == 0) star.moveTo(x, y) else star.lineTo(x, y)
                }
                star.close()
                drawPath(star, ink.copy(alpha = .25f))
                val fraction = ((rating ?: 0f) - index).coerceIn(0f, 1f)
                clipRect(left = cx - radius, right = cx - radius + radius * 2 * fraction) {
                    drawPath(star, Color(0xFFFFBF16))
                }
            }
        }
        Text(value.ifBlank { "—" }, color = ink, fontWeight = FontWeight.Bold, lineHeight = (32*u).designSp(), fontSize = (23 * u).designSp())
    }
}

internal fun esrbRatingResource(rating: String, organization: String): Int? {
    if (organization.isNotBlank() && !organization.equals("ESRB", true)) return null
    return when (rating.uppercase(java.util.Locale.ROOT)) {
        "E",
        "EVERYONE" -> R.drawable.rating_esrb_e
        "E10",
        "E10+",
        "EVERYONE 10+" -> R.drawable.rating_esrb_e10plus
        "T",
        "TEEN" -> R.drawable.rating_esrb_t
        "M",
        "MATURE",
        "MATURE 17+" -> R.drawable.rating_esrb_m
        "AO",
        "ADULTS ONLY" -> R.drawable.rating_esrb_ao
        "RP",
        "RATING PENDING" -> R.drawable.rating_esrb_rp
        else -> null
    }
}

/** Keep the same inline player alive while scrolling; only its playback request changes. */
// BLOQUE: VISIBILIDAD Y REPRODUCCIÓN DEL TRÁILER
internal fun trailerVisible(media: Rect, viewport: Rect): Boolean {
    if (media.width <= 0 || media.height <= 0 || viewport.width <= 0 || viewport.height <= 0)
        return false
    val width =
        (minOf(media.right, viewport.right) - maxOf(media.left, viewport.left)).coerceAtLeast(0f)
    val height =
        (minOf(media.bottom, viewport.bottom) - maxOf(media.top, viewport.top)).coerceAtLeast(0f)
    return width > media.width * .5f && height > media.height * .2f
}

// YouTube's official IFrame API requires JavaScript; only validated IDs enter this document.
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun YouTubeTrailer(
    videoId: String,
    modifier: Modifier = Modifier,
    play: Boolean = true,
    showExternalLink: Boolean = true,
    sharedSession: TrailerPlaybackSession? = null,
) {
    val context = LocalContext.current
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
    val playing = play && resumed && LocalWindowInfo.current.isWindowFocused
    val session = sharedSession ?: remember(videoId) { TrailerPlaybackSession() }
    DisposableEffect(session) { onDispose { if (sharedSession == null) session.close() } }
    if (playing && session.audible) {
        DisposableEffect(session) {
            val audioOwner = Any()
            LauncherAudio.setTrailerAudible(audioOwner, true)
            onDispose { LauncherAudio.setTrailerAudible(audioOwner, false) }
        }
    }
    Column(modifier) {
        key(videoId) {
            AndroidView(
                factory = { ctx ->
                    session.webView?.let { existing ->
                        (existing.parent as? android.view.ViewGroup)?.removeView(existing)
                        existing.tag = null
                        return@AndroidView existing
                    }
                    WebView(ctx)
                        .apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.useWideViewPort = false
                            settings.loadWithOverviewMode = false
                            settings.setSupportZoom(false)
                            settings.builtInZoomControls = false
                            settings.displayZoomControls = false
                            isFocusable = false
                            isFocusableInTouchMode = false
                            webViewClient =
                                object : WebViewClient() {
                                    override fun onPageFinished(view: WebView, url: String?) {
                                        view.applyTrailerPlayback(session.playing)
                                    }
                                }
                            webChromeClient =
                                object : WebChromeClient() {
                                    override fun onReceivedTitle(view: WebView, title: String?) {
                                        when {
                                            title == "galaxy-video-playing" ->
                                                session.audible = true
                                            title == "galaxy-video-stopped" ->
                                                session.audible = false
                                            title?.startsWith("galaxy-video-error:") == true -> {
                                                session.audible = false
                                                session.error = true
                                            }
                                        }
                                    }
                                }
                            loadDataWithBaseURL(
                                "https://com.galaxyswitchos.com/",
                                gameTrailerDocument(videoId),
                                "text/html",
                                "UTF-8",
                                null,
                            )
                        }
                        .also { session.webView = it }
                },
                update = { view ->
                    session.playing = playing
                    if (view.tag != playing) view.applyTrailerPlayback(playing)
                },
                onRelease = {
                    // Ownership belongs to the game page; moving between hosts must not stop the
                    // video.
                },
                modifier =
                    if (showExternalLink) Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    else Modifier.fillMaxSize(),
            )
        }
        if (showExternalLink || session.error)
            TextButton(
                onClick = touchAction(LauncherSound.CONFIRM, {
                    context.startActivity(
                        android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            ("https://www.youtube.com/watch?v=" + videoId).toUri(),
                        )
                    )
                })
            ) {
                Text("Abrir en YouTube")
            }
    }
}

private fun WebView.applyTrailerPlayback(playing: Boolean) {
    tag = playing
    evaluateJavascript(
        "window.galaxyWantsPlayback=" +
            playing +
            ";if(window.galaxyApplyPlayback)window.galaxyApplyPlayback();",
        null,
    )
}

internal fun gameTrailerDocument(videoId: String): String {
    require(Regex("[A-Za-z0-9_-]{11}").matches(videoId))
    return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0;width:100%;height:100%;overflow:hidden;background:#000}#stage{position:absolute;width:640px;height:360px;transform-origin:0 0}#player{position:absolute!important;left:0!important;top:0!important;width:640px!important;height:360px!important;border:0}</style></head><body><div id="stage"><div id="player"></div></div><script>
    function galaxyFitPlayer(){var viewport=window.visualViewport,w=viewport?viewport.width:document.documentElement.clientWidth,h=viewport?viewport.height:document.documentElement.clientHeight;if(w<=0||h<=0)return;var scale=Math.min(w/640,h/360),stage=document.getElementById('stage');stage.style.transform='translate('+((viewport?viewport.offsetLeft:0)+(w-640*scale)/2)+'px,'+((viewport?viewport.offsetTop:0)+(h-360*scale)/2)+'px) scale('+scale+')';}
    window.addEventListener('resize',galaxyFitPlayer);if(window.visualViewport)window.visualViewport.addEventListener('resize',galaxyFitPlayer);galaxyFitPlayer();
    window.galaxyWantsPlayback=false;window.galaxyReady=false;
    window.galaxyApplyPlayback=function(){if(!window.galaxyReady)return;if(window.galaxyWantsPlayback){galaxyPlayer.unMute();galaxyPlayer.setVolume(100);galaxyPlayer.playVideo();}else{galaxyPlayer.pauseVideo();}};
    function onYouTubeIframeAPIReady(){window.galaxyPlayer=new YT.Player('player',{width:640,height:360,videoId:'""" +
        videoId +
        """',playerVars:{hl:"es-419",playsinline:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,rel:0,origin:'https://com.galaxyswitchos.com'},events:{onReady:function(){window.galaxyReady=true;galaxyFitPlayer();galaxyPlayer.getIframe().setAttribute('allow','autoplay; encrypted-media; fullscreen');galaxyApplyPlayback();},onStateChange:function(e){if(e.data===YT.PlayerState.PLAYING)document.title='galaxy-video-playing';else if(e.data===YT.PlayerState.PAUSED||e.data===YT.PlayerState.ENDED)document.title='galaxy-video-stopped';},onError:function(e){document.title='galaxy-video-error:'+e.data;}}});}
    </script><script src="https://www.youtube.com/iframe_api"></script></body></html>"""
}

// BLOQUE: SESIÓN COMPARTIDA DEL TRÁILER
internal class TrailerPlaybackSession {
    var webView: WebView? = null
    var playing = false
    var audible by mutableStateOf(false)
    var error by mutableStateOf(false)

    fun close() {
        val view = webView ?: return
        webView = null
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.stopLoading()
        view.loadUrl("about:blank")
        view.destroy()
    }
}
