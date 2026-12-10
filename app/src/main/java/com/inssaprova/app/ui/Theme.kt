package com.inssaprova.app.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Identidade visual nas cores tradicionais do INSS / Previdência Social. */
val InssBlue = Color(0xFF0072BC)
val InssGreen = Color(0xFF009739)
val InssYellow = Color(0xFFF9B233)

val InssLightColorScheme = lightColorScheme(
    primary = InssBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EAF8),
    onPrimaryContainer = Color(0xFF003A5D),
    secondary = InssGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9F0E0),
    onSecondaryContainer = Color(0xFF003D17),
    tertiary = InssYellow,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFFFDEBC8),
    onTertiaryContainer = Color.Black,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFEAF2F8),
    onSurfaceVariant = Color(0xFF333333),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

val InssDarkColorScheme = darkColorScheme(
    primary = Color(0xFF66B2E0),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF004A75),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF4CC26B),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF005C22),
    onSecondaryContainer = Color.White,
    tertiary = InssYellow,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF7A5410),
    onTertiaryContainer = Color.White,
    background = Color(0xFF0B1220),
    onBackground = Color.White,
    surface = Color(0xFF0B1220),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1B2A3D),
    onSurfaceVariant = Color(0xFFD6E4F0),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)
