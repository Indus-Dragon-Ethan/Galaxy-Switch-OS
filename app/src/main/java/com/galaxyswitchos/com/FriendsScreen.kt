package com.galaxyswitchos.com

import androidx.compose.runtime.Composable

// region APARTADO DE AMIGOS
@Composable
internal fun FriendsScreen(onBack: () -> Unit) {
    DockSectionScreen("Amigos", "friends-screen", onBack)
}
// endregion
