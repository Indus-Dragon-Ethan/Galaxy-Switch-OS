package com.galaxyswitchos.com

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// region VENTANA DE CONTROLES
@Composable
internal fun ControlsWindow(onDismiss: () -> Unit) {
    val u = designUnit()
    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        ImmersiveDialogChrome(playWindowSound = false)
        Surface(
            Modifier.fillMaxSize()
                .padding(horizontal = (86 * u).dp, vertical = (80 * u).dp)
                .testTag("controls-window")
                .controllerKeyInput { event ->
                    if (
                        event.type == KeyEventType.KeyDown &&
                            event.key in setOf(Key.ButtonB, Key.Back, Key.Escape)
                    ) {
                        onDismiss()
                        true
                    } else false
                }
                .controllerEntryFocus(),
            shape = RoundedCornerShape((24 * u).dp),
            color = MaterialTheme.colorScheme.background,
        ) {
            Box(Modifier.fillMaxSize()) {
                Text(
                    "Controles",
                    Modifier.align(Alignment.TopStart)
                        .padding(start = (54 * u).dp, top = (48 * u).dp),
                    style = MaterialTheme.typography.headlineMedium,
                )
                ControllerHints(
                    listOf("B" to "Cerrar"),
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = (40 * u).dp, bottom = (32 * u).dp),
                ) {
                    if (it == "B") onDismiss()
                }
            }
        }
    }
}
// endregion
