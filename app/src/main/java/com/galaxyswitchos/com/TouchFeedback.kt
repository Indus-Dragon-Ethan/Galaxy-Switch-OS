package com.galaxyswitchos.com

import androidx.compose.foundation.Indication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role

@Composable
internal fun touchAction(sound: LauncherSound, action: () -> Unit, fromPointer: (() -> Boolean)? = null): () -> Unit {
    val mode = LocalInputModeManager.current
    val context = LocalContext.current
    return {
        val touch = fromPointer?.invoke() ?: (mode.inputMode == InputMode.Touch)
        val before = LauncherAudio.actionVersion
        action()
        if (touch && before == LauncherAudio.actionVersion) LauncherAudio.play(context, sound)
    }
}

private class ClickSource(var touch: Boolean = false)

private fun Modifier.trackClickSource(source: ClickSource): Modifier =
    pointerInput(source) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            source.touch = down.type == PointerType.Touch || down.type == PointerType.Stylus
        }
    }.onPreviewKeyEvent { source.touch = false; false }

internal fun Modifier.launcherClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    sound: LauncherSound = LauncherSound.CONFIRM,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { ClickSource() }
    trackClickSource(source).clickable(enabled = enabled, onClickLabel = onClickLabel, role = role, onClick = touchAction(sound, onClick) { source.touch })
}

internal fun Modifier.launcherCombinedClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onLongClickLabel: String? = null,
    role: Role? = null,
    sound: LauncherSound = LauncherSound.CONFIRM,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
): Modifier = composed {
    val source = remember { ClickSource() }
    trackClickSource(source).combinedClickable(
        interactionSource = null,
        indication = null,
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = role,
        onLongClickLabel = onLongClickLabel,
        onLongClick = onLongClick,
        onClick = touchAction(sound, onClick) { source.touch },
    )
}

internal fun Modifier.launcherClickable(
    interactionSource: MutableInteractionSource?,
    indication: Indication?,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    sound: LauncherSound = LauncherSound.CONFIRM,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { ClickSource() }
    trackClickSource(source).clickable(interactionSource, indication, enabled, onClickLabel, role, touchAction(sound, onClick) { source.touch })
}
