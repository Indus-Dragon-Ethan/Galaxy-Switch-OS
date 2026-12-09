package com.galaxyswitchos.com

import androidx.compose.ui.graphics.luminance
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// region TRANSICIÓN DE APERTURA Y FUNDIDO
internal class GameLaunchRequest(
    val id: String,
    val title: String,
    val artwork: ImageBitmap?,
    val targetPackage: String?,
    val launch: (((String) -> Unit)?) -> Boolean,
)

internal val LocalGameLaunch = staticCompositionLocalOf<((GameLaunchRequest) -> Unit)?> { null }

private class LaunchArtwork(val hero: ImageBitmap?, val logo: ImageBitmap?)

@Composable
internal fun GameLaunchTransition(
    request: GameLaunchRequest,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val opacity = remember(request) { Animatable(0f) }
    var handedOff by remember(request) { mutableStateOf(false) }
    BackHandler {
        LauncherAudio.play(context, LauncherSound.BACK)
        onFinished()
    }
    DisposableEffect(lifecycle, request) {
        val observer = LifecycleEventObserver { _, event ->
            if (
                (event == Lifecycle.Event.ON_PAUSE && !handedOff) ||
                    (event == Lifecycle.Event.ON_RESUME && handedOff)
            )
                onFinished()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val artwork by
        produceState<LaunchArtwork?>(null, request) {
            val saved = withContext(Dispatchers.IO) { GameContentStore.read(context, request.id) }
            value = coroutineScope {
                val hero = async { GameContentStore.image(context, saved.hero) }
                val logo = async { fitGameLogo(GameContentStore.image(context, saved.logo, 1200)) }
                LaunchArtwork(hero.await(), logo.await())
            }
        }

    LaunchedEffect(request) {
        withTimeoutOrNull(420) { snapshotFlow { artwork }.first { it != null } }
        opacity.animateTo(1f, tween(280))
        LauncherAudio.awaitGameLaunchAudio()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            val version = GameLaunchOverlayService.beginLaunch()
            val hero = artwork?.hero ?: request.artwork
            val logo = artwork?.logo
            val cover =
                GameLaunchOverlayService.prepare(request.targetPackage, request.title, hero, logo)
            fun rememberTarget(pkg: String) {
                context.getSharedPreferences("panel_launch", android.content.Context.MODE_PRIVATE).edit()
                    .putString("id", request.id).putString("title", request.title).putString("package", pkg).apply()
            }
            val afterChooser: ((String) -> Unit)? =
                if (request.targetPackage.isNullOrBlank()) {
                    val showCover = GameLaunchOverlayService.afterChooser(version, request.title, hero, logo);
                    { pkg: String -> rememberTarget(pkg); showCover?.invoke(pkg); Unit }
                } else null
            try {
                if (cover != null && withTimeoutOrNull(450) { cover.drawn.await() } != true)
                    cover.cancel()
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    cover?.cancel()
                    onFinished()
                    return@LaunchedEffect
                }
                handedOff = true
                if (request.launch(afterChooser)) {
                    request.targetPackage?.let(::rememberTarget)
                    cover?.startWatching()
                } else {
                    handedOff = false
                    cover?.cancel()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                if (!handedOff) cover?.cancel()
                throw cancelled
            }
            if (handedOff) {
                // Leave the hero in the outgoing window for Android's activity transition.
                // Recover if Android accepted the request but the launcher never lost the
                // foreground.
                delay(2_000)
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                    return@LaunchedEffect
            }
        }
        opacity.animateTo(0f, tween(180))
        onFinished()
    }

    GameLaunchCover(
        request.title,
        artwork?.hero ?: request.artwork,
        artwork?.logo,
        modifier
            .testTag("game-launch-transition")
            .graphicsLayer { alpha = opacity.value }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
    )
}

@Composable
internal fun GameLaunchCover(
    title: String,
    hero: ImageBitmap?,
    logo: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    Box(modifier.fillMaxSize().background(if (androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < .5f) androidx.compose.material3.MaterialTheme.colorScheme.background else Color(0xFF101116))) {
        if (hero != null)
            Image(hero, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = .66f),
                        .45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = .72f),
                    )
                )
        )
        val logoPosition =
            Modifier.align(Alignment.TopStart).padding(start = (98 * u).dp, top = (84 * u).dp)
        if (logo != null) {
            Image(
                logo,
                title,
                logoPosition.width((gameLogoWidth(logo) * u).dp).height((420 * u).dp),
                alignment = Alignment.TopStart,
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(
                title,
                logoPosition.width((720 * u).dp),
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = (64 * u).dp, bottom = (54 * u).dp),
            horizontalArrangement = Arrangement.spacedBy((22 * u).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameLoadingSpinner(
                Modifier.size((45 * u).dp),
                color = Color.White,
                strokeWidth = (5 * u).dp,
            )
            Text("Iniciando juego", color = Color.White, fontSize = (38 * u).designSp())
        }
    }
}

// endregion

// region AJUSTE VISUAL DE LOGOS
private val logoWidths = WeakHashMap<ImageBitmap, Float>()

// Optical size is based on painted area so a thin sword or an accent does not
// count as heavily as the lettering. Fit still preserves the whole silhouette.
internal fun gameLogoWidth(image: ImageBitmap): Float =
    synchronized(logoWidths) { logoWidths[image] } ?:
        balancedLogoWidth(image, 252f * kotlin.math.sqrt(image.width.toFloat() / image.height))

private fun balancedLogoWidth(image: ImageBitmap, opticalWidth: Float): Float {
    val aspect = image.width.toFloat() / image.height
    // Dense lettering needs a readable span even when it has a large painted area.
    val readableWidth = (478f + 30f * aspect).coerceAtMost(610f)
    return maxOf(opticalWidth, readableWidth).coerceAtMost(690f)
}

private val logoCache = WeakHashMap<ImageBitmap, ImageBitmap?>()

/** Size the visible mark, including logos supplied on a larger transparent canvas. */
internal suspend fun fitGameLogo(image: ImageBitmap?): ImageBitmap? =
    withContext(Dispatchers.Default) {
        if (image == null) return@withContext null
        synchronized(logoCache) {
            if (logoCache.containsKey(image)) return@withContext logoCache[image] ?: image
        }
        val bitmap = image.asAndroidBitmap()
        if (!bitmap.hasAlpha()) return@withContext image
        val row = IntArray(bitmap.width)
        var paintedArea = 0.0
        var left = bitmap.width
        var right = -1
        var top = bitmap.height
        var bottom = -1
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            for (x in row.indices) {
                if ((row[x] ushr 24) < 24) continue
                paintedArea += (row[x] ushr 24) / 255.0
                left = minOf(left, x)
                right = maxOf(right, x)
                top = minOf(top, y)
                bottom = y
            }
        }
        if (right < left || bottom < top) return@withContext null
        val margin = (maxOf(right - left, bottom - top) / 60).coerceAtLeast(2)
        left = (left - margin).coerceAtLeast(0)
        top = (top - margin).coerceAtLeast(0)
        right = (right + margin).coerceAtMost(bitmap.width - 1)
        bottom = (bottom + margin).coerceAtMost(bitmap.height - 1)
        val cropped = Bitmap.createBitmap(bitmap, left, top, right - left + 1, bottom - top + 1)
        val result = if (cropped === bitmap) null else cropped.asImageBitmap()
        val fitted = result ?: image
        val width = (186.0 * fitted.width / kotlin.math.sqrt(paintedArea)).toFloat()
        synchronized(logoWidths) { logoWidths[fitted] = balancedLogoWidth(fitted, width) }
        synchronized(logoCache) { logoCache[image] = result }
        result ?: image
    }

// endregion

// region REBOTE AL ACTIVAR APLICACIONES Y JUEGOS
internal class TileBounce<T : Any>(private val scope: CoroutineScope, private val outwardOnly: Boolean = false) {
    private val scale = Animatable(1f)
    private var target by mutableStateOf<T?>(null)

    private var confirmation: Job? = null

    fun scaleFor(item: T) = if (target == item) scale.value else 1f

    fun confirm(item: T, onStart: () -> Unit, onFinished: () -> Unit) {
        if (confirmation?.isActive == true) {
            LauncherAudio.claimAction()
            return
        }
        target = item
        onStart()
        confirmation = scope.launch {
            animate()
            onFinished()
        }
    }

    fun reset() {
        confirmation?.cancel()
        target = null
    }

    private suspend fun animate() {
        scale.snapTo(1f)
        if (outwardOnly) {
            scale.animateTo(1.045f, tween(85, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            scale.animateTo(1f, tween(145, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            return
        }
        scale.animateTo(
            1f,
            keyframes {
                durationMillis = 165
                1f at 0
                .94f at 45
                1.04f at 105
                1f at 165
            },
        )
    }
}

@Composable
internal fun <T : Any> rememberTileBounce(active: Boolean, outwardOnly: Boolean = false): TileBounce<T> {
    val scope = rememberCoroutineScope()
    val bounce = remember(outwardOnly) { TileBounce<T>(scope, outwardOnly) }
    LaunchedEffect(active) {
        if (!active) bounce.reset()
    }
    return bounce
}

internal fun <T : Any> Modifier.tileBounce(bounce: TileBounce<T>, item: T) = graphicsLayer {
    val scale = bounce.scaleFor(item)
    scaleX = scale
    scaleY = scale
}

// endregion

// Indicador de carga compartido por el fundido y los avisos.
@Composable
internal fun GameLoadingSpinner(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    strokeWidth: androidx.compose.ui.unit.Dp = 4.dp,
) {
    CircularProgressIndicator(modifier = modifier, color = color, strokeWidth = strokeWidth)
}
