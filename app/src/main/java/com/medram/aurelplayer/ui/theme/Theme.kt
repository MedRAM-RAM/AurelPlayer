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

/** True-dark canvas, one raised surface, neutral text; the violet accent is kept for small marks only. */
object Aurel {
    val bg = Color(0xFF09090B)
    val bg2 = Color(0xFF0C0C0F)
    val card = Color(0xFF141417)
    val card2 = Color(0xFF1C1C20)
    val line = Color(0x14FFFFFF)
    val line2 = Color(0x24FFFFFF)
    val text = Color(0xFFFFFFFF)
    val muted = Color(0xFFA1A1AA)
    val dim = Color(0xFF71717A)
    val accent = Color(0xFF9D88FF)
    val accentInk = Color(0xFF0B0D24)
    val ok = Color(0xFF34D399)
    val danger = Color(0xFFF87171)
}

// Every Material 3 role is set so the library's default purple never shows.
private val scheme = darkColorScheme(
    // Monochrome first: solid white actions with black text; the accent stays for small marks.
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Aurel.card2,
    onPrimaryContainer = Aurel.text,
    inversePrimary = Color(0xFF5B47C9),
    secondary = Aurel.muted,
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
    surfaceTint = Color.Transparent,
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
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Aurel.bg2,
    surfaceContainer = Aurel.card,
    surfaceContainerHigh = Aurel.card2,
    surfaceContainerHighest = Color(0xFF232328),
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
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

@Composable
fun AurelTheme(content: @Composable () -> Unit) {
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    MaterialTheme(colorScheme = scheme, typography = typography(if (arabic) plexArabic else inter), shapes = shapes, content = content)
}
