package com.galaxyswitchos.com

import androidx.compose.runtime.Composable

// region APARTADO DE ÁLBUM
@Composable
internal fun AlbumScreen(onBack: () -> Unit) {
    DockSectionScreen("Álbum", "album-screen", onBack)
}
// endregion
