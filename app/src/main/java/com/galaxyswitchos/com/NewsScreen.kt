package com.galaxyswitchos.com

import androidx.compose.runtime.Composable

// region APARTADO DE NOTICIAS
@Composable
internal fun NewsScreen(onBack: () -> Unit) {
    DockSectionScreen("Noticias", "news-screen", onBack)
}
// endregion
