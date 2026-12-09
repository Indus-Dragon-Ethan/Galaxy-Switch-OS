package com.galaxyswitchos.com.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.galaxyswitchos.com.R

private val DMSans = FontFamily(
    Font(R.font.dm_sans_regular, FontWeight.Normal),
    Font(R.font.dm_sans_medium, FontWeight.Medium),
    Font(R.font.dm_sans_bold, FontWeight.Bold)
)

private val BaseTypography = Typography()

val GalaxySwitchTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = DMSans),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = DMSans),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = DMSans),

    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = DMSans),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = DMSans),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = DMSans),

    titleLarge = BaseTypography.titleLarge.copy(fontFamily = DMSans),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = DMSans),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = DMSans),

    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = DMSans),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = DMSans),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = DMSans),

    labelLarge = BaseTypography.labelLarge.copy(fontFamily = DMSans),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = DMSans),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = DMSans)
)