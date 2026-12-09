package com.galaxyswitchos.com

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// region VENTANA DE AVISOS Y CONFIRMACIONES
/** Null progress represents real work whose total cannot yet be measured. */
internal data class LoadingNotice(
    val title: String,
    val message: String,
    val progress: Float? = null,
)

@Composable
internal fun LoadingNoticeWindow(
    notice: LoadingNotice,
    onConfirm: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    confirmText: String = "Confirmar",
    secondaryText: String = "",
    onSecondary: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
    dismissText: String = "Ahora no",
) {
    val soundContext = androidx.compose.ui.platform.LocalContext.current
    val primaryAction = onConfirm ?: onHide
    val entry = remember { FocusRequester() }
    val secondaryFocus = remember { FocusRequester() }
    val dismissFocus = remember { FocusRequester() }
    val connected = rememberControllerConnected()
    val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
    val actionBounce = rememberTileBounce<Int>(true, outwardOnly = true)
    var activatedAction by remember { mutableStateOf<Int?>(null) }
    var controllerInteraction by remember { mutableStateOf(false) }
    var selectedAction by remember { mutableIntStateOf(if (onDismiss != null) 0 else 2) }
    LaunchedEffect(primaryAction != null, windowFocused, connected) {
        if (primaryAction != null && windowFocused) {
            if (connected) inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)
            withFrameNanos {}
            if (onDismiss != null) dismissFocus.requestFocus() else entry.requestFocus()
        }
    }
    fun activateAction(index: Int) {
        val action =
            when (index) {
                0 -> onDismiss
                1 -> onSecondary
                else -> primaryAction
            } ?: return
        actionBounce.confirm(index, onStart = {
            selectedAction = index
            activatedAction = index
            LauncherAudio.claimAction()
            LauncherAudio.play(soundContext, if (index == 0) LauncherSound.BACK else LauncherSound.CONFIRM)
        }, onFinished = action)
    }
    fun dismissNotice() {
        val dismiss = onDismiss ?: return
        LauncherAudio.claimAction()
        LauncherAudio.play(soundContext, LauncherSound.BACK)
        dismiss()
    }
    val u = designUnit()
    // ANCHO DE LA VENTANA: reduce este valor para estrecharla o auméntalo para ampliarla.
    // Es el mismo para todos los avisos; la altura se adapta al contenido.
    val noticeWidth = 1075f
    // ALTURA MÍNIMA: no se comprime por debajo de este valor; puede crecer con el contenido.
    val noticeMinHeight = 365f
    // ALTURAS FIJAS: se ajustan por separado para cada tipo de aviso.
    val threeButtonHeight = 560f
    // TERCER BOTÓN: desplazamiento respecto a su posición centrada.
    val thirdButtonX = 0f // Positivo: derecha. Negativo: izquierda.
    val thirdButtonY = 79f // Desde el centro de la ventana. Positivo: abajo. Negativo: arriba.
    val thirdButtonWidth = 600f
    val thirdButtonHeight = 104f
    val uninstallNoticeHeight = 430f
    val centeredQuestion = onConfirm != null && onSecondary == null && notice.message.isBlank()
    // FRANJA INFERIOR: crece hacia arriba sobre el fondo, sin aumentar la altura de la ventana.
    val noticeStripHeight = 114f
    val noticeStripColor = MaterialTheme.colorScheme.surface
    // TÍTULO: tamaño y desplazamiento respecto a su posición inicial dentro de la ventana.
    val noticeTitleSize = 37f
    val noticeTitleX = 11f // Positivo: derecha. Negativo: izquierda.
    val noticeTitleY = 11f // Positivo: abajo. Negativo: arriba.
    // TÍTULO CENTRADO: tamaño y desplazamiento desde el centro.
    val centeredTitleSize = 37f
    val centeredTitleX = 0f // Positivo: derecha. Negativo: izquierda.
    val centeredTitleY = 25f // Positivo: abajo. Negativo: arriba.
    // AVISO «ESPERE CARGANDO»: tamaños y posiciones independientes.
    // X positivo: derecha; negativo: izquierda. Y positivo: abajo; negativo: arriba.
    val loadingIconSize = 64f
    val loadingIconStroke = 5f
    val loadingIconX = 5f
    val loadingIconY = 7f
    val loadingTextSize = 42f
    val loadingTextX = 13f
    val loadingTextY = 7f
    val loadingGap = 22f // Separación entre el icono y el texto.
    // SCRAPEO EN CURSO: altura fija de la ventana.
    val scrapeHeight = 500f
    val isScrapingNotice = onConfirm == null && onHide != null && notice.progress != null
    // PROGRESO: tamaños y posiciones independientes dentro del área de contenido.
    // X positivo: derecha; negativo: izquierda. Y positivo: abajo; negativo: arriba.
    val progressIconSize = 35f
    val progressIconStroke = 4f
    val progressIconX = 130f
    val progressIconY = 35f
    val progressBarWidth = 600f
    val progressBarHeight = 16f
    val progressBarX = 180f
    val progressBarY = 35f
    val progressPercentSize = 30f
    val progressPercentX = 800f
    val progressPercentY = 28f
    val accent =
        LocalLauncherOutlineColor.current.let {
            if (it == Color.Unspecified) DefaultLauncherAccent else it
        }
    val progressColor =
        if (isMonochromeAccent(accent)) readableAccent(accent, MaterialTheme.colorScheme.surface)
        else accent
    val loading = onConfirm == null && onDismiss == null
    LaunchedEffect(loading) {
        if (loading) LauncherAudio.play(soundContext, LauncherSound.LOADING)
    }
    Dialog(
        onDismissRequest = { dismissNotice() },
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        ImmersiveDialogChrome(playWindowSound = !loading)
        Surface(
            Modifier.width((noticeWidth * u).dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .controllerState("loading-notice", true)
                .semantics {
                    paneTitle = notice.title
                    liveRegion = LiveRegionMode.Polite
                }
                .controllerKeyInput { event ->
                    if (primaryAction == null) true
                    else if (event.key in listOf(Key.ButtonB, Key.Back, Key.Escape)) {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) dismissNotice()
                        true
                    } else if (
                        event.key in
                            listOf(
                                Key.DirectionUp,
                                Key.DirectionDown,
                                Key.DirectionLeft,
                                Key.DirectionRight,
                            )
                    ) {
                        if (event.type == KeyEventType.KeyDown) {
                            controllerInteraction = true
                            activatedAction = null
                            val previousAction = selectedAction
                            selectedAction =
                                when (event.key) {
                                    Key.DirectionUp ->
                                        if (onSecondary != null) 1 else selectedAction
                                    Key.DirectionDown ->
                                        if (selectedAction == 1) {
                                            if (onDismiss != null) 0 else 2
                                        } else selectedAction
                                    Key.DirectionLeft -> if (onDismiss != null) 0 else 2
                                    else -> 2
                                }
                            LauncherAudio.claimAction()
                            if (selectedAction != previousAction) LauncherAudio.play(soundContext, LauncherSound.NAVIGATION)
                            when (selectedAction) {
                                0 -> dismissFocus
                                1 -> secondaryFocus
                                else -> entry
                            }.requestFocus()
                        }
                        true
                    } else if (event.key in listOf(Key.ButtonA, Key.Enter, Key.DirectionCenter)) {
                        if (
                            event.type == KeyEventType.KeyDown &&
                                event.nativeKeyEvent.repeatCount == 0
                        )
                            activateAction(selectedAction)
                        true
                    } else false
                }
                .controllerEntryFocus(),
            shape = RoundedCornerShape((24 * u).dp),
            // El fondo de los botones coincide con la base en las esquinas recortadas.
            color = if (primaryAction != null) noticeStripColor else MaterialTheme.colorScheme.background,
        ) {
            Box(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).drawBehind {
                    if (primaryAction != null) {
                        val stripHeight =
                            (noticeStripHeight * u).dp.toPx().coerceIn(0f, size.height)
                        drawRect(
                            color = noticeStripColor,
                            topLeft = Offset(0f, size.height - stripHeight),
                            size = Size(size.width, stripHeight),
                        )
                    }
                }
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .then(
                            when {
                                isScrapingNotice -> Modifier.height((scrapeHeight * u).dp)
                                onConfirm != null && onDismiss != null && onSecondary != null ->
                                    Modifier.height((threeButtonHeight * u).dp)
                                centeredQuestion -> Modifier.height((uninstallNoticeHeight * u).dp)
                                else -> Modifier.heightIn(min = (noticeMinHeight * u).dp)
                            }
                        )
                        .padding(
                            start = (42 * u).dp,
                            end = (42 * u).dp,
                            top = (42 * u).dp,
                            bottom = ((if (primaryAction != null) 156 else 42) * u).dp,
                        ),
                    verticalArrangement =
                        Arrangement.spacedBy(
                            (24 * u).dp,
                            androidx.compose.ui.Alignment.CenterVertically,
                        ),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                ) {
                    if (onConfirm != null || notice.progress != null) {
                        if (centeredQuestion)
                            Text(
                                notice.title,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .offset(
                                            x = (centeredTitleX * u).dp,
                                            y = (centeredTitleY * u).dp,
                                        ),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                fontSize = (centeredTitleSize * u).designSp(),
                                fontWeight = FontWeight.Bold,
                            )
                        else Spacer(Modifier.height((noticeTitleSize * 1.3f * u).dp))
                    }
                    if (
                        (onConfirm != null || notice.progress != null) &&
                            notice.message.isNotBlank()
                    )
                        Text(
                            notice.message,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontSize = (25 * u).designSp(),
                            fontWeight = FontWeight.Medium,
                            lineHeight = (36 * u).designSp(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    val progress = notice.progress
                    if (onConfirm != null) {
                        if (onSecondary != null) Spacer(Modifier.height((thirdButtonHeight * u).dp))
                    } else if (progress == null) {
                        Row(
                            Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy((loadingGap * u).dp),
                        ) {
                            GameLoadingSpinner(
                                Modifier.offset(
                                        x = (loadingIconX * u).dp,
                                        y = (loadingIconY * u).dp,
                                    )
                                    .size((loadingIconSize * u).dp),
                                progressColor,
                                (loadingIconStroke * u).dp,
                            )
                            Text(
                                "Espere cargando…",
                                modifier =
                                    Modifier.offset(
                                        x = (loadingTextX * u).dp,
                                        y = (loadingTextY * u).dp,
                                    ),
                                fontSize = (loadingTextSize * u).designSp(),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    } else {
                        Box(
                            Modifier.fillMaxWidth()
                                .height(
                                    (maxOf(
                                            progressIconSize,
                                            progressBarHeight,
                                            progressPercentSize * 1.5f,
                                        ) * u)
                                        .dp
                                )
                        ) {
                            GameLoadingSpinner(
                                Modifier.align(androidx.compose.ui.Alignment.CenterStart)
                                    .offset(x = (progressIconX * u).dp, y = (progressIconY * u).dp)
                                    .size((progressIconSize * u).dp),
                                progressColor,
                                (progressIconStroke * u).dp,
                            )
                            Box(
                                Modifier.align(androidx.compose.ui.Alignment.CenterStart)
                                    .offset(x = (progressBarX * u).dp, y = (progressBarY * u).dp)
                                    .width((progressBarWidth * u).dp)
                                    .height((progressBarHeight * u).dp)
                                    .testTag("loading-notice-progress")
                                    .semantics {
                                        progressBarRangeInfo =
                                            ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                                    }
                                    .clip(RoundedCornerShape((8 * u).dp))
                                    .background(MaterialTheme.colorScheme.surface)
                            ) {
                                if (progress > 0f)
                                    Box(
                                        Modifier.fillMaxWidth(progress.coerceIn(0f, 1f))
                                            .fillMaxHeight()
                                            .background(
                                                Brush.horizontalGradient(
                                                    launcherAccentColors(accent)
                                                )
                                            )
                                    )
                            }

                            Text(
                                (progress.coerceIn(0f, 1f) * 100).toInt().toString() + " %",
                                modifier =
                                    Modifier.align(androidx.compose.ui.Alignment.CenterStart)
                                        .offset(
                                            x = (progressPercentX * u).dp,
                                            y = (progressPercentY * u).dp,
                                        ),
                                fontSize = (progressPercentSize * u).designSp(),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                // Posición independiente de la longitud del mensaje: centro de la ventana + ajustes
                // manuales.
                if (onConfirm != null && onSecondary != null)
                    NoticeAction(
                        text = secondaryText,
                        selected =
                            ((connected || controllerInteraction) && selectedAction == 1) || activatedAction == 1,
                        accent = accent,
                        onClick = { activateAction(1) },
                        modifier =
                            Modifier.align(androidx.compose.ui.Alignment.Center)
                                .offset(x = (thirdButtonX * u).dp, y = (thirdButtonY * u).dp)
                                .width((thirdButtonWidth * u).dp)
                                .height((thirdButtonHeight * u).dp)
                                .tileBounce(actionBounce, 1)
                                .focusRequester(secondaryFocus)
                                .onFocusChanged { if (it.isFocused) selectedAction = 1 },
                        rounded = true,
                    )

                // Anclaje común a todos los avisos con título y contenido adicional.
                if (!centeredQuestion && (onConfirm != null || notice.progress != null))
                    Text(
                        notice.title,
                        modifier =
                            Modifier.align(androidx.compose.ui.Alignment.TopStart)
                                .padding((42 * u).dp)
                                .offset(x = (noticeTitleX * u).dp, y = (noticeTitleY * u).dp),
                        fontSize = (noticeTitleSize * u).designSp(),
                        fontWeight = FontWeight.Bold,
                    )

                if (primaryAction != null)
                    Row(
                        Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                            .testTag("notice-action-strip")
                            .fillMaxWidth()
                            .height((noticeStripHeight.coerceAtLeast(0f) * u).dp)
                    ) {
                        if (onDismiss != null)
                            NoticeAction(
                                dismissText,
                                ((connected || controllerInteraction) && selectedAction == 0) || activatedAction == 0,
                                accent,
                                { activateAction(0) },
                                Modifier.weight(1f)
                                    .fillMaxHeight()
                                    .tileBounce(actionBounce, 0)
                                    .focusRequester(dismissFocus)
                                    .onFocusChanged { if (it.isFocused) selectedAction = 0 },
                            )
                        if (!connected && onDismiss != null)
                            Spacer(
                                Modifier.width((2 * u).dp)
                                    .fillMaxHeight()
                                    .background(
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = .18f)
                                    )
                            )
                        NoticeAction(
                            if (onConfirm == null) "Ocultar en segundo plano" else confirmText,
                            ((connected || controllerInteraction) && selectedAction == 2) || activatedAction == 2,
                            accent,
                            { activateAction(2) },
                            Modifier.weight(1f)
                                .fillMaxHeight()
                                .tileBounce(actionBounce, 2)
                                .focusRequester(entry)
                                .onFocusChanged { if (it.isFocused) selectedAction = 2 },
                        )
                    }
            }
        }
    }
}

// Botón compartido del aviso: el color solo aparece al navegar con mando o mientras se pulsa.
@Composable
private fun NoticeAction(
    text: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rounded: Boolean = false,
) {
    val u = designUnit()
    val buttonTextSize = 34f // Tamaño manual; los rótulos largos se ajustan solo si no caben.
    val buttonTextMinSize = 24f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val highlighted = selected || pressed
    val shape =
        if (rounded) RoundedCornerShape((14 * u).dp)
        else androidx.compose.ui.graphics.RectangleShape
    Box(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .then(
                if (highlighted)
                    Modifier.background(Brush.horizontalGradient(launcherAccentColors(accent)))
                else Modifier
            )
            .launcherClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = (22 * u).dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        BasicText(
            text,
            modifier = Modifier.fillMaxSize().wrapContentHeight(androidx.compose.ui.Alignment.CenterVertically),
            style =
                MaterialTheme.typography.bodyLarge.copy(
                    color = if (highlighted) Color.White else MaterialTheme.colorScheme.onSurface,
                    fontSize = (buttonTextSize * u).designSp(),
                    fontWeight = FontWeight.Normal,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified,
                    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                ),
            // Conserva el tamaño manual si cabe; ajusta solo los rótulos largos.
            autoSize =
                TextAutoSize.StepBased(
                    minFontSize = (buttonTextMinSize * u).designSp(),
                    maxFontSize = (buttonTextSize * u).designSp(),
                    stepSize = (1 * u).designSp(),
                ),
            maxLines = 2,
        )
    }
}
// endregion
