package com.galaxyswitchos.com

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

// region ESTRUCTURA COMPARTIDA DE LOS APARTADOS
@Composable
internal fun DockSectionScreen(title: String, tag: String, onBack: () -> Unit) {
    val u = designUnit()
    Box(Modifier.fillMaxSize().testTag(tag)) {
        Text(
            title,
            Modifier.align(Alignment.TopStart).padding(start = (54 * u).dp, top = (48 * u).dp),
            style = MaterialTheme.typography.headlineMedium,
        )
        PageControllerHints(
            listOf("B" to "Atrás"),
            Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) {
            if (it == "B") onBack()
        }
    }
}
// endregion
