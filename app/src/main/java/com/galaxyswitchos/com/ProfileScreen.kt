package com.galaxyswitchos.com

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

// region APARTADO DE PERFIL
@Composable
internal fun ProfileScreen() {
    Box(Modifier.fillMaxSize().testTag("profile-screen"))
}
// endregion
