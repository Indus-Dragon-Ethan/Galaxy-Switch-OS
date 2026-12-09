package com.galaxyswitchos.com

import androidx.compose.foundation.background

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.focusable

import android.content.Context
import android.content.Intent
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.SoundPool
import androidx.compose.foundation.layout.size
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.Surface
import android.view.TextureView
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// region CONFIGURACIÓN DE SONIDOS
private fun Modifier.onControllerConfirm(action: () -> Unit) = onPreviewKeyEvent {
    if (it.key != Key.ButtonA) return@onPreviewKeyEvent false
    if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) action()
    true
}

@Composable
internal fun SoundSettings(entryFocus: FocusRequester, onActionFocused: ((() -> Unit)?) -> Unit) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val accent = LocalLauncherOutlineColor.current
    val u = designUnit()

    @Composable
    fun Modifier.soundFocusOutline(): Modifier {
        var focused by remember { mutableStateOf(false) }
        return onFocusChanged { focused = it.isFocused }
            .revealOnFocus()
            .launcherFocusBorder(focused, accent, (10*u).dp)
    }

    val sliderNavigation =
        Modifier.onFocusChanged {
                if (it.isFocused) onActionFocused(null)
            }
            .onPreviewKeyEvent { event ->
                val direction =
                    when (event.key) {
                        Key.DirectionUp -> FocusDirection.Up
                        Key.DirectionDown -> FocusDirection.Down
                        else -> return@onPreviewKeyEvent false
                    }
                if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
                true
            }
    var musicVolume by remember { mutableFloatStateOf(LauncherAudio.volume(context, true)) }
    var effectVolume by remember { mutableFloatStateOf(LauncherAudio.volume(context, false)) }
    var revision by remember { mutableIntStateOf(0) }
    var pendingSound by rememberSaveable { mutableStateOf<LauncherSound?>(null) }
    val importScope = androidx.compose.runtime.rememberCoroutineScope()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val sound = pendingSound
                importScope.launch {
                    importLauncherMedia(context, uri) { local ->
                        LauncherAudio.setTrack(context, sound, local)
                        revision++
                    }
                }
            }
        }

    @Composable
    fun TrackActions(sound: LauncherSound?) {
        val pickFocus = remember { FocusRequester() }
        val configured = remember(revision, sound) { LauncherAudio.track(context, sound) != null }
        val pick = {
            LauncherAudio.play(context, LauncherSound.CONFIRM)
            pendingSound = sound
            picker.launch(arrayOf("audio/*"))
        }
        val remove: () -> Unit = {
            LauncherAudio.play(context, LauncherSound.CONFIRM)
            LauncherAudio.setTrack(context, sound, null)
            revision++
            pickFocus.requestFocus()
        }
        val shape = launcherActionShape()
        val colors = launcherActionColors()
        Row(horizontalArrangement = Arrangement.spacedBy((14*u).dp)) {
            TextButton(onClick = touchAction(LauncherSound.CONFIRM, pick), shape = shape, colors = colors, contentPadding = PaddingValues(0.dp),
                modifier = Modifier.height((72*u).dp).width((242*u).dp).focusRequester(pickFocus).soundFocusOutline()
                    .onFocusChanged { if (it.isFocused) onActionFocused(pick) }.onControllerConfirm(pick)) {
                Text(if (configured) "Cambiar" else "Agregar")
            }
            TextButton(onClick = touchAction(LauncherSound.CONFIRM, remove), enabled = configured,
                shape = shape, colors = colors, contentPadding = PaddingValues(0.dp),
                modifier = Modifier.height((72*u).dp).width(((if (sound == null) 90 else 242)*u).dp)
                    .semantics { contentDescription = "Quitar pista" }
                    .soundFocusOutline().onFocusChanged { if (it.isFocused) onActionFocused(remove) }
                    .then(if (configured) Modifier.onControllerConfirm(remove) else Modifier)) {
                Text(if (sound == null) "×" else "Quitar")
            }
        }
    }

    SettingsOptionHeading("Música de fondo")
    Row(Modifier.fillMaxWidth().padding(start = (20*u).dp),
        horizontalArrangement = Arrangement.spacedBy((36*u).dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsSoundSlider(musicVolume, {
            musicVolume = it
            LauncherAudio.setVolume(context, true, it)
        }, Modifier.weight(1f).height((80*u).dp).focusRequester(entryFocus).revealOnFocus().then(sliderNavigation), "Volumen de música")
        TrackActions(null)
    }
    SettingsOptionHeading("Efectos de sonido")
    Row(Modifier.fillMaxWidth().padding(start = (20*u).dp),
        horizontalArrangement = Arrangement.spacedBy((36*u).dp)) {
        SettingsSoundSlider(effectVolume, {
            effectVolume = it
            LauncherAudio.setVolume(context, false, it)
        }, Modifier.weight(1f).height((80*u).dp).revealOnFocus().then(sliderNavigation), "Volumen de efectos")
        Spacer(Modifier.width((346*u).dp))
    }
    for (sound in LauncherSound.entries) {
        Row(Modifier.fillMaxWidth().padding(start = (20*u).dp, top = (12*u).dp, bottom = (12*u).dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(sound.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(if (remember(sound, revision) { LauncherAudio.track(context, sound) != null }) "Pista personalizada" else "Elige un sonido para esta función.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TrackActions(sound)
        }
    }
}

// endregion

// region REPRODUCCIÓN, VOLÚMENES Y DESVANECIMIENTOS
internal enum class LauncherSound(val label: String) {
    PROFILE_OPEN("Abrir perfil"),
    GAME("Abrir juego"),
    APP("Abrir aplicación"),
    NAVIGATION("Navegación"),
    CONFIRM("Confirmar"),
    BACK("Atrás"),
    WINDOW("Abrir ventanas"),
    LOADING("Carga"),
    SHOULDER("Desplazamiento con L1 y R1"),
    NEWS("Noticias"),
    STORE("Tienda"),
    ALBUM("Álbum"),
    FRIENDS("Amigos"),
    APPLICATIONS("Aplicaciones"),
    CONTROLS("Controles"),
    SETTINGS("Configuración"),
    LOCK("Bloquear pantalla"),
    GAME_DETAILS("Abrir ficha"),
    RETURN("Regresar al launcher"),
    SAVE("Guardado"),
}

internal object LauncherAudio {
    private class Effect {
        var job: Job? = null
        var sample = 0
        var ready = false
        var player: MediaPlayer? = null
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var active = false
    private var music: MediaPlayer? = null
    private var musicPrepared = false
    private var gamePreview: MediaPlayer? = null
    private var previewOwner: Any? = null
    private var previewRequest: Job? = null
    private var mixRamp: Job? = null
    private var launchRamp: Job? = null
    private var trailerRamp: Job? = null
    private var trailerOwner: Any? = null
    private var trailerMix = 1f
    private var musicMix = 1f
    private var previewMix = 0f
    private var launchMix = 1f
    private var launching = false
    private var musicLevel = 1f
    private var effectLevel = 1f
    private var pool: SoundPool? = null
    private val effects = mutableMapOf<LauncherSound, Effect>()

    private data class Playback(val effect: Effect, val stream: Int)

    private val playing = mutableListOf<Playback>()
    private var panelEffectPlayer: MediaPlayer? = null
    private var effectVolumeScale = 1f
    var actionVersion = 0L
        private set

    private fun prefs(context: Context) =
        context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)

    private fun trackKey(sound: LauncherSound?) = "audio_track_" + (sound?.name ?: "music")

    fun track(context: Context, sound: LauncherSound?) =
        prefs(context).getString(trackKey(sound), null)

    fun setTrack(context: Context, sound: LauncherSound?, uri: String?) {
        prefs(context).edit { putString(trackKey(sound), uri) }
        if (sound == null) {
            if (active) startMusic(context)
        } else {
            effects.remove(sound)?.let(::release)
            if (pool != null && uri != null) preload(context.applicationContext, sound, uri)
        }
    }

    private fun volumeKey(music: Boolean) =
        if (music) "audio_music_volume" else "audio_effect_volume"

    fun volume(context: Context, music: Boolean) = prefs(context).getFloat(volumeKey(music), 1f)

    fun setVolume(context: Context, music: Boolean, value: Float) {
        prefs(context).edit { putFloat(volumeKey(music), value) }
        val level = gain(value)
        if (music) {
            musicLevel = level
            applyTrackVolumes()
        } else if (level == 0f) {
            effectLevel = level
            applyTrackVolumes()
            if (gamePreview != null && !launching) stopGamePreview()
            stopEffect()
        } else {
            effectLevel = level
            applyTrackVolumes()
            panelEffectPlayer?.let { runCatching { it.setVolume(level, level) } }
            val effectLevel = level * effectVolumeScale
            for ((effect, stream) in playing) {
                if (stream != 0) pool?.setVolume(stream, effectLevel, effectLevel)
                effect.player?.let { runCatching { it.setVolume(effectLevel, effectLevel) } }
            }
        }
    }

    private fun gain(value: Float) = value.coerceIn(0f, 1f).let { it * it }

    fun resume(context: Context) {
        active = true
        val appContext = context.applicationContext
        if (pool == null) {
            pool =
                SoundPool.Builder()
                    .setMaxStreams(2)
                    .setAudioAttributes(attributes(false))
                    .build()
                    .apply {
                        setOnLoadCompleteListener { source, id, status ->
                            if (pool === source) {
                                val entry = effects.entries.firstOrNull { it.value.sample == id }
                                if (entry != null) {
                                    val effect = entry.value
                                    if (status == 0) effect.ready = true
                                    else {
                                        source.unload(id)
                                        effect.sample = 0
                                        track(appContext, entry.key)?.let {
                                            prepareLongEffect(appContext, effect, it)
                                        }
                                    }
                                }
                            }
                        }
                    }
            for (sound in LauncherSound.entries) {
                track(context, sound)?.let { preload(context.applicationContext, sound, it) }
            }
        }
        musicLevel = gain(volume(context, true))
        effectLevel = gain(volume(context, false))
        if (music == null) startMusic(appContext)
        else if (musicPrepared) {
            applyTrackVolumes()
            music?.start()
        }
    }

    fun pause() {
        active = false
        previewRequest?.cancel()
        previewOwner = null
        mixRamp?.cancel()
        launchRamp?.cancel()
        trailerRamp?.cancel()
        trailerOwner = null
        trailerMix = 1f
        releasePreview()
        musicMix = 1f
        launchMix = 1f
        launching = false
        if (musicPrepared) music?.pause()
    }

    fun clearEffects() {
        pause()
        music?.release()
        music = null
        musicPrepared = false
        stopEffect()
        effects.values.forEach(::release)
        effects.clear()
        pool?.release()
        pool = null
    }

    fun claimAction() {
        actionVersion++
    }

    fun confirmAction(context: Context, action: () -> Unit) {
        val before = actionVersion
        action()
        if (before == actionVersion) play(context, LauncherSound.CONFIRM)
    }

    fun play(context: Context, sound: LauncherSound, fallback: LauncherSound? = null) {
        val effect = readyEffect(sound) ?: readyEffect(fallback) ?: return
        playEffects(context, listOf(effect))
    }

    fun playPanelOpening(context: Context) {
        val windowTrack = track(context, LauncherSound.WINDOW)
        val sound = if (windowTrack != null) LauncherSound.WINDOW else LauncherSound.CONTROLS
        playPanelEffect(context, sound)
    }

    fun playPanelEffect(context: Context, sound: LauncherSound) {
        val uri = track(context, sound) ?: return
        val level = gain(volume(context, false))
        if (level == 0f) return
        val effect = readyEffect(sound)
        if (effect != null) {
            playEffects(context, listOf(effect), allowWhilePaused = true)
            return
        }

        // The overlay can open before the activity has loaded its effects.
        claimAction()
        stopEffect()
        panelEffectPlayer =
            preparePlayer(
                context.applicationContext,
                uri,
                false,
                { player ->
                    val currentLevel = gain(volume(context, false))
                    player.setVolume(currentLevel, currentLevel)
                    player.setOnCompletionListener(::releasePanelEffect)
                    player.start()
                },
                ::releasePanelEffect,
            )
    }

    private fun releasePanelEffect(player: MediaPlayer) {
        if (panelEffectPlayer !== player) return
        panelEffectPlayer = null
        player.release()
    }

    fun playBackToHome(context: Context, fallback: LauncherSound? = null) {
        val back = readyEffect(LauncherSound.BACK) ?: readyEffect(fallback)
        playEffects(context, listOfNotNull(back, readyEffect(LauncherSound.RETURN)))
    }

    private fun readyEffect(sound: LauncherSound?) = effects[sound]?.takeIf { it.ready }

    private fun playEffects(
        context: Context,
        selected: List<Effect>,
        allowWhilePaused: Boolean = false,
    ) {
        if ((!active && !allowWhilePaused) || selected.isEmpty()) return
        val level = gain(volume(context, false))
        if (level == 0f) return
        claimAction()
        stopEffect()
        effectVolumeScale = 1f / selected.size
        val effectLevel = level * effectVolumeScale
        for (effect in selected) {
            if (effect.sample != 0) {
                val stream = pool?.play(effect.sample, effectLevel, effectLevel, 1, 0, 1f) ?: 0
                if (stream != 0) playing.add(Playback(effect, stream))
            } else {
                val player = effect.player ?: continue
                runCatching {
                    player.setVolume(effectLevel, effectLevel)
                    player.start()
                }
                    .onSuccess { playing.add(Playback(effect, 0)) }
            }
        }
    }

    private fun stopEffect() {
        panelEffectPlayer?.let(::releasePanelEffect)
        for ((effect, stream) in playing) {
            if (stream != 0) pool?.stop(stream)
            effect.player?.let { player ->
                runCatching {
                    if (player.isPlaying) player.pause()
                    player.seekTo(0)
                }
            }
        }
        playing.clear()
    }

    private fun release(effect: Effect) {
        if (playing.any { it.effect === effect }) stopEffect()
        effect.job?.cancel()
        if (effect.sample != 0) pool?.unload(effect.sample)
        effect.player?.release()
    }

    private fun preload(context: Context, sound: LauncherSound, path: String) {
        val effect = Effect()
        effects[sound] = effect
        val soundPool = pool ?: return
        val uri = path.toUri()
        effect.job = scope.launch {
            val canPreload = withContext(Dispatchers.IO) { fitsSoundPool(context, uri) }
            val sample =
                if (canPreload)
                    runCatching {
                            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
                                soundPool.load(it, 1)
                            } ?: 0
                        }
                        .getOrDefault(0)
                else 0
            if (sample == 0) prepareLongEffect(context, effect, path) else effect.sample = sample
        }
    }

    private fun fitsSoundPool(context: Context, uri: Uri): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            val format =
                (0 until extractor.trackCount).map(extractor::getTrackFormat).firstOrNull {
                    it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: return false
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (channels !in 1..2) return false
            val bytesPerSecond =
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).toLong() * channels * 2
            val duration = format.getLong(MediaFormat.KEY_DURATION)
            duration > 0 && duration * bytesPerSecond / 1_000_000 < 1_000_000
        } catch (_: Exception) {
            false
        } finally {
            extractor.release()
        }
    }

    private fun prepareLongEffect(context: Context, effect: Effect, uri: String) {
        effect.player =
            preparePlayer(
                context,
                uri,
                false,
                {
                    effect.ready = true
                },
            ) { failed ->
                effect.ready = false
                effect.player = null
                playing.removeAll { it.effect === effect }
                failed.release()
            }
    }

    private fun startMusic(context: Context) {
        music?.release()
        musicPrepared = false
        music =
            track(context, null)?.let { path ->
                preparePlayer(
                    context,
                    path,
                    true,
                    {
                        it.isLooping = true
                        musicPrepared = true
                        applyTrackVolumes()
                        if (active) it.start()
                    },
                ) {
                    if (music === it) {
                        music = null
                        musicPrepared = false
                    }
                    it.release()
                }
            }
    }

    fun queueGamePreview(context: Context, owner: Any, itemId: String) {
        if (!active || launching) return
        previewRequest?.cancel()
        if (previewOwner != null) stopGamePreview()
        previewOwner = owner
        previewRequest = scope.launch {
            delay(380)
            val uri =
                withContext(Dispatchers.IO) { GameContentStore.read(context, itemId).focusSound }
            if (
                uri.isBlank() || !active || launching || previewOwner !== owner || effectLevel == 0f
            )
                return@launch
            mixRamp?.cancel()
            releasePreview()
            gamePreview =
                preparePlayer(
                    context,
                    uri,
                    false,
                    { player ->
                        if (
                            gamePreview === player &&
                                previewOwner === owner &&
                                !launching &&
                                effectLevel > 0f
                        ) {
                            player.setOnCompletionListener {
                                if (gamePreview === it && !launching) {
                                    releasePreview()
                                    rampPreview(1f, 0f, 220)
                                }
                            }
                            rampPreview(0f, 0f, 140) {
                                previewMix = 1f
                                applyTrackVolumes()
                                if (runCatching { player.start() }.isFailure) {
                                    releasePreview()
                                    rampPreview(1f, 0f, 220)
                                }
                            }
                        }
                    },
                    { player ->
                        if (gamePreview === player) {
                            gamePreview = null
                            if (!launching) rampPreview(1f, 0f, 220)
                        }
                        player.release()
                    },
                )
            if (gamePreview == null) rampPreview(1f, 0f, 220)
        }
    }

    fun silencePosterEntry() {
        claimAction()
        stopEffect()
        previewOwner = null
        previewRequest?.cancel()
        mixRamp?.cancel()
        releasePreview()
        musicMix = 1f
        applyTrackVolumes()
    }

    fun cancelGamePreview(owner: Any) {
        if (previewOwner !== owner) return
        previewOwner = null
        previewRequest?.cancel()
        if (!launching) stopGamePreview()
    }

    fun beginGameLaunchAudio() {
        if (!active || launching) return
        launching = true
        previewRequest?.cancel()
        mixRamp?.cancel()
        launchRamp?.cancel()
        launchRamp = scope.launch {
            val from = launchMix
            ramp(250) { fraction ->
                launchMix = from * (1f - fraction)
                applyTrackVolumes()
            }
            releasePreview()
            musicMix = 1f
        }
    }

    fun endGameLaunchAudio() {
        if (!launching) return
        launching = false
        launchRamp?.cancel()
        stopGamePreview()
        launchRamp = scope.launch {
            val from = launchMix
            ramp(220) { fraction ->
                launchMix = from + (1f - from) * fraction
                applyTrackVolumes()
            }
        }
    }

    suspend fun awaitGameLaunchAudio() {
        if (launching) launchRamp?.join()
    }

    private fun stopGamePreview() {
        if (gamePreview != null && previewMix > 0f) {
            rampPreview(musicMix, 0f, 90) {
                releasePreview()
                rampPreview(1f, 0f, 220)
            }
        } else {
            releasePreview()
            rampPreview(1f, 0f, 220)
        }
    }

    private fun rampPreview(duck: Float, preview: Float, duration: Long, onEnd: () -> Unit = {}) {
        mixRamp?.cancel()
        mixRamp = scope.launch {
            val fromMusic = musicMix
            val fromPreview = previewMix
            ramp(duration) { fraction ->
                musicMix = fromMusic + (duck - fromMusic) * fraction
                previewMix = fromPreview + (preview - fromPreview) * fraction
                applyTrackVolumes()
            }
            onEnd()
        }
    }

    fun setTrailerAudible(owner: Any, audible: Boolean) {
        if (audible) {
            if (!active) return
            trailerOwner = owner
        } else {
            if (trailerOwner !== owner) return
            trailerOwner = null
        }
        trailerRamp?.cancel()
        trailerRamp = scope.launch {
            val from = trailerMix
            val target = if (audible) 0f else 1f
            ramp(if (audible) 140 else 220) { fraction ->
                trailerMix = from + (target - from) * fraction
                applyTrackVolumes()
            }
        }
    }

    private fun releasePreview() {
        gamePreview?.release()
        gamePreview = null
        previewMix = 0f
    }

    private fun applyTrackVolumes() {
        val background = musicLevel * musicMix * trailerMix * launchMix
        val foreground = effectLevel * previewMix * launchMix
        music?.let { runCatching { it.setVolume(background, background) } }
        gamePreview?.let { runCatching { it.setVolume(foreground, foreground) } }
    }

    private suspend fun ramp(duration: Long, update: (Float) -> Unit) {
        val start = android.os.SystemClock.uptimeMillis()
        while (true) {
            val elapsed = android.os.SystemClock.uptimeMillis() - start
            val fraction = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
            update(fraction * fraction * (3f - 2f * fraction))
            if (fraction == 1f) return
            delay(16)
        }
    }

    private fun attributes(music: Boolean) =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(
                if (music) AudioAttributes.CONTENT_TYPE_MUSIC
                else AudioAttributes.CONTENT_TYPE_SONIFICATION
            )
            .apply {
                if (Build.VERSION.SDK_INT >= 32)
                    setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_AUTO)
            }
            .build()

    private fun preparePlayer(
        context: Context,
        uri: String,
        music: Boolean,
        prepared: (MediaPlayer) -> Unit,
        failed: (MediaPlayer) -> Unit,
    ): MediaPlayer? {
        val player = MediaPlayer()
        return runCatching {
            player.setAudioAttributes(attributes(music))
            player.setDataSource(context, uri.toUri())
            player.setOnErrorListener { it, _, _ ->
                failed(it)
                true
            }
            player.setOnPreparedListener {
                if (runCatching { prepared(it) }.isFailure) failed(it)
            }
            player.prepareAsync()
            player
        }
            .getOrElse {
                player.release()
                null
            }
    }
}

// endregion

// region SONIDO DEL JUEGO ENFOCADO
@Composable
internal fun GameFocusSound(itemId: String?) {
    val context = LocalContext.current.applicationContext
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val focused =
        LocalWindowInfo.current.isWindowFocused && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val revision = GameContentStore.revision
    if (itemId != null && focused) {
        DisposableEffect(context, itemId, revision) {
            val owner = Any()
            LauncherAudio.queueGamePreview(context, owner, itemId)
            onDispose { LauncherAudio.cancelGamePreview(owner) }
        }
    }
}

// endregion

// region FONDOS DE VÍDEO Y VISTAS PREVIAS
internal fun isVideoWallpaper(context: Context, uri: Uri): Boolean {
    val resolver = context.contentResolver
    return runCatching {
            val type = resolver.getType(uri)
            if (type?.startsWith("video/") == true) return true
            if (type?.startsWith("image/") == true) return false
            val name =
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)?.startsWith("video/") ==
                true
        }
        .getOrDefault(false)
}

internal suspend fun videoWallpaperFrame(context: Context, uri: String): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(context, uri.toUri())
                retriever
                    .getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 256, 256)
                    ?.asImageBitmap()
            }
        }
            .getOrNull()
    }

@Composable
internal fun VideoWallpaper(uri: String, alignTop: Boolean, modifier: Modifier = Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by
        remember(lifecycle) {
            mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    key(uri) {
        AndroidView(
            factory = { WallpaperTexture(it).apply { videoUri = uri.toUri() } },
            modifier = modifier.clipToBounds(),
            onRelease = { it.release() },
            update = { it.update(resumed, alignTop) },
        )
    }
}

private class WallpaperTexture(context: Context) :
    TextureView(context), TextureView.SurfaceTextureListener {
    var videoUri: Uri? = null
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var shouldPlay = false
    private var alignTop = false

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun update(resumed: Boolean, topAligned: Boolean) {
        alignTop = topAligned
        if (prepared) player?.let { crop(it.videoWidth, it.videoHeight) }
        setPlaying(resumed)
    }

    private fun setPlaying(value: Boolean) {
        shouldPlay = value
        val current = player ?: return
        if (!prepared) return
        runCatching {
            if (value && !current.isPlaying) current.start()
            else if (!value && current.isPlaying) current.pause()
        }
    }

    private fun crop(videoWidth: Int, videoHeight: Int) {
        if (width == 0 || height == 0 || videoWidth == 0 || videoHeight == 0) return
        val ratio = (videoWidth.toFloat() / videoHeight) / (width.toFloat() / height)
        val transform = Matrix()
        transform.setScale(
            maxOf(1f, ratio),
            maxOf(1f, 1f / ratio),
            width / 2f,
            if (alignTop) 0f else height / 2f,
        )
        setTransform(transform)
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val uri = videoUri ?: return
        surface = Surface(texture)
        val current = MediaPlayer()
        player = current
        runCatching {
            current.setDataSource(context, uri)
            current.setSurface(surface)
            current.setOnVideoSizeChangedListener { _, w, h -> crop(w, h) }
            current.setOnPreparedListener {
                prepared = true
                it.isLooping = true
                it.setVolume(0f, 0f)
                crop(it.videoWidth, it.videoHeight)
                setPlaying(shouldPlay)
            }
            current.setOnErrorListener { _, _, _ ->
                release()
                true
            }
            current.prepareAsync()
        }
            .onFailure { release() }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        if (prepared) player?.let { crop(it.videoWidth, it.videoHeight) }
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        return true
    }

    fun release() {
        prepared = false
        player?.release()
        player = null
        surface?.release()
        surface = null
    }
}
// endregion

@Composable
internal fun SettingsSoundSlider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier,
    label: String, brightness: Boolean = false, panelFocused: Boolean? = null) {
    val u = designUnit()
    val ink = MaterialTheme.colorScheme.onSurface
    val thumbColor = androidx.compose.ui.graphics.Color.White
    val accent = LocalLauncherOutlineColor.current
    val progressColors = launcherAccentColors(accent)
    val track = ink.copy(alpha = .22f)
    val change by rememberUpdatedState(onValueChange)
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val showRing = panelFocused ?: focused
    Row(modifier.background(panelItemColor(), androidx.compose.foundation.shape.RoundedCornerShape((14*u).dp)).padding(start = (18*u).dp).onFocusChanged { focused = it.isFocused }.onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown && it.key in listOf(Key.DirectionLeft, Key.DirectionRight)) {
            change((value + if (it.key == Key.DirectionRight) .05f else -.05f).coerceIn(0f,1f))
            true
        } else false
    }.focusable(), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(
            if (brightness) R.drawable.panel_brightness else R.drawable.control_panel_sound),
            label, Modifier.size((42*u).dp), tint = ink)
        androidx.compose.foundation.Canvas(Modifier.weight(1f).height((72*u).dp)
            .padding(horizontal = (16*u).dp)
            .pointerInput(u) {
                val r = (17*u).dp.toPx()
                detectTapGestures {
                    change(((it.x-r)/(size.width-2*r).coerceAtLeast(1f)).coerceIn(0f,1f))
                    if (panelFocused != null) LauncherAudio.playPanelEffect(context, LauncherSound.NAVIGATION) else LauncherAudio.play(context, LauncherSound.NAVIGATION)
                }
            }.pointerInput(u) {
                val r = (17*u).dp.toPx()
                detectDragGestures(onDragEnd = { if (panelFocused != null) LauncherAudio.playPanelEffect(context, LauncherSound.NAVIGATION) else LauncherAudio.play(context, LauncherSound.NAVIGATION) }) { c, _ ->
                    c.consume()
                    change(((c.position.x-r)/(size.width-2*r).coerceAtLeast(1f)).coerceIn(0f,1f))
                }
            }) {
            val r = minOf((17*u).dp.toPx(), size.width/2)
            val y = size.height/2
            val start = androidx.compose.ui.geometry.Offset(r,y)
            val end = androidx.compose.ui.geometry.Offset(size.width-r,y)
            val thumb = androidx.compose.ui.geometry.Offset(r+(size.width-2*r)*value.coerceIn(0f,1f),y)
            val stroke = (6*u).dp.toPx()
            drawLine(track,start,end,stroke,androidx.compose.ui.graphics.StrokeCap.Round)
            if (thumb.x > start.x) drawLine(androidx.compose.ui.graphics.Brush.horizontalGradient(progressColors, start.x, thumb.x), start, thumb, stroke, androidx.compose.ui.graphics.StrokeCap.Round)
            val knob = r*.82f
            drawCircle(androidx.compose.ui.graphics.Color.Black, knob, thumb)
            drawCircle(thumbColor,r*.68f,thumb)
            if (showRing) drawNavigationRing(accent, knob, thumb - androidx.compose.ui.geometry.Offset(knob,knob),
                androidx.compose.ui.geometry.Size(2*knob,2*knob), gap = 0.dp)
        }
    }
}
