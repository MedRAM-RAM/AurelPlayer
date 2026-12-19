package dev.jdtech.jellyfin.presentation.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

private val bg = Color(0xFF07081A)
private val accent = Color(0xFF9D88FF)
private val card = Color(0xFF111329)
private val cardHigh = Color(0xFF1A1D3A)
private val line = Color(0xFF2A2E57)
private val text = Color(0xFFECEDFA)
private val textDim = Color(0xFFA6A9C9)

/** Aurel site palette: bg #07081a, accent #9d88ff. Card and line shades are approximations. */
val aurelScheme =
    darkColorScheme(
        primary = accent,
        onPrimary = Color(0xFF1B0F52),
        primaryContainer = Color(0xFF3A2F7A),
        onPrimaryContainer = Color(0xFFE6DFFF),
        secondary = Color(0xFFB9ADF5),
        onSecondary = Color(0xFF211A4D),
        secondaryContainer = cardHigh,
        onSecondaryContainer = text,
        tertiary = Color(0xFF7FD6C2),
        onTertiary = Color(0xFF00382F),
        tertiaryContainer = Color(0xFF1D4F46),
        onTertiaryContainer = Color(0xFFBDF2E6),
        error = Color(0xFFFF8A8A),
        onError = Color(0xFF4A0808),
        errorContainer = Color(0xFF6B1A1A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = bg,
        onBackground = text,
        surface = bg,
        onSurface = text,
        surfaceVariant = cardHigh,
        onSurfaceVariant = textDim,
        outline = line,
        outlineVariant = Color(0xFF1F2245),
        scrim = Color.Black,
        inverseSurface = text,
        inverseOnSurface = bg,
        inversePrimary = Color(0xFF5B45C8),
        surfaceTint = accent,
        surfaceBright = Color(0xFF1F2245),
        surfaceDim = bg,
        surfaceContainerLowest = Color(0xFF04050F),
        surfaceContainerLow = Color(0xFF0C0E22),
        surfaceContainer = card,
        surfaceContainerHigh = cardHigh,
        surfaceContainerHighest = Color(0xFF22264A),
    )
