package com.medram.aurelplayer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R

/** Values from the Aurel site (Aurel-Dashboard/src/styles.css). */
object Aurel {
    val bg = Color(0xFF07081A)
    val bg2 = Color(0xFF0A0C22)
    val card = Color(0xFF0E1028)
    val card2 = Color(0xFF141737)
    val line = Color(0x17C4C8FF) // rgba(196,200,255,.09)
    val line2 = Color(0x2BC4C8FF) // rgba(196,200,255,.17)
    val text = Color(0xFFECEEFC)
    val muted = Color(0xFF9CA1CF)
    val dim = Color(0xFF5D6296)
    val accent = Color(0xFF9D88FF)
    val accentInk = Color(0xFF0B0D24)
    val ok = Color(0xFF34D399)
    val danger = Color(0xFFF87171)
}

// Every Material 3 role is set so the library's default purple never shows.
private val scheme = darkColorScheme(
    primary = Aurel.accent,
    onPrimary = Aurel.accentInk,
    primaryContainer = Color(0xFF2A2463),
    onPrimaryContainer = Color(0xFFE4DEFF),
    inversePrimary = Color(0xFF5B47C9),
    secondary = Color(0xFFB8ADF5),
    onSecondary = Aurel.accentInk,
    secondaryContainer = Aurel.card2,
    onSecondaryContainer = Aurel.text,
    tertiary = Aurel.ok,
    onTertiary = Color(0xFF00281A),
    tertiaryContainer = Color(0xFF0E3B2C),
    onTertiaryContainer = Color(0xFFB6F5DA),
    background = Aurel.bg,
    onBackground = Aurel.text,
    surface = Aurel.bg,
    onSurface = Aurel.text,
    surfaceVariant = Aurel.card2,
    onSurfaceVariant = Aurel.muted,
    surfaceTint = Aurel.accent,
    inverseSurface = Aurel.text,
    inverseOnSurface = Aurel.bg,
    error = Aurel.danger,
    onError = Color(0xFF3B0808),
    errorContainer = Color(0xFF4A1515),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Aurel.line2,
    outlineVariant = Aurel.line,
    scrim = Color.Black,
    surfaceBright = Aurel.card2,
    surfaceDim = Aurel.bg,
    surfaceContainerLowest = Color(0xFF05061A),
    surfaceContainerLow = Aurel.bg2,
    surfaceContainer = Aurel.card,
    surfaceContainerHigh = Aurel.card2,
    surfaceContainerHighest = Color(0xFF1B1F45),
)

// Inter is one variable file: each weight picks its axis value (Android 8+; older phones show Regular).
private fun interWeight(w: FontWeight) = Font(R.font.inter, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
private val inter = FontFamily(interWeight(FontWeight.Normal), interWeight(FontWeight.Medium), interWeight(FontWeight.SemiBold), interWeight(FontWeight.Bold))
private val plexArabic = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal),
    Font(R.font.plex_arabic_medium, FontWeight.Medium),
    Font(R.font.plex_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.plex_arabic_bold, FontWeight.Bold),
)

private fun typography(family: FontFamily): Typography {
    val base = Typography()
    fun TextStyle.f() = copy(fontFamily = family)
    return Typography(
        displayLarge = base.displayLarge.f(), displayMedium = base.displayMedium.f(), displaySmall = base.displaySmall.f(),
        headlineLarge = base.headlineLarge.f().copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.f().copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.f().copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.f().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.f().copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.f(),
        bodyLarge = base.bodyLarge.f(), bodyMedium = base.bodyMedium.f(), bodySmall = base.bodySmall.f(),
        labelLarge = base.labelLarge.f().copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        labelMedium = base.labelMedium.f(), labelSmall = base.labelSmall.f(),
    )
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AurelTheme(content: @Composable () -> Unit) {
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    MaterialTheme(colorScheme = scheme, typography = typography(if (arabic) plexArabic else inter), shapes = shapes, content = content)
}
