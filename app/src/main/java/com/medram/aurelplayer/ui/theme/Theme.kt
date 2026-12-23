package com.medram.aurelplayer.ui.theme

import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.ReadOnlyComposable
import com.medram.aurelplayer.core.AppParts
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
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
import com.medram.aurelplayer.core.Face
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.family
import com.medram.aurelplayer.player.LocalLook

/** The pieces chosen for the pages, the bar and the libraries. */
val LocalAppParts = staticCompositionLocalOf { AppParts() }

/** What everything stands on: the page, and what is raised a little and a little more from it. */
internal class Grounds(val bg: Color, val low: Color, val card: Color, val card2: Color, val top: Color) {
    companion object {
        val Plain = Grounds(Color(0xFF09090B), Color(0xFF0C0C0F), Color(0xFF141417), Color(0xFF1C1C20), Color(0xFF232328))

        fun of(chosen: Long?): Grounds {
            val bg = Color(chosen ?: return Plain)
            fun up(by: Float) = lerp(bg, Color.White, by)
            return Grounds(bg, up(0.012f), up(0.045f), up(0.078f), up(0.105f))
        }
    }
}

private val LocalGrounds = staticCompositionLocalOf { Grounds.Plain }

/** True-dark canvas, one raised surface, neutral text; the violet accent is kept for small marks only. */
object Aurel {
    val bg: Color @Composable @ReadOnlyComposable get() = LocalGrounds.current.bg
    val card: Color @Composable @ReadOnlyComposable get() = LocalGrounds.current.card
    val card2: Color @Composable @ReadOnlyComposable get() = LocalGrounds.current.card2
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
private fun scheme(g: Grounds) = darkColorScheme(
    // Monochrome first: solid white actions with black text; the accent stays for small marks.
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = g.card2,
    onPrimaryContainer = Aurel.text,
    inversePrimary = Color(0xFF5B47C9),
    secondary = Aurel.muted,
    onSecondary = Aurel.accentInk,
    secondaryContainer = g.card2,
    onSecondaryContainer = Aurel.text,
    tertiary = Aurel.ok,
    onTertiary = Color(0xFF00281A),
    tertiaryContainer = Color(0xFF0E3B2C),
    onTertiaryContainer = Color(0xFFB6F5DA),
    background = g.bg,
    onBackground = Aurel.text,
    surface = g.bg,
    onSurface = Aurel.text,
    surfaceVariant = g.card2,
    onSurfaceVariant = Aurel.muted,
    surfaceTint = Color.Transparent,
    inverseSurface = Aurel.text,
    inverseOnSurface = g.bg,
    error = Aurel.danger,
    onError = Color(0xFF3B0808),
    errorContainer = Color(0xFF4A1515),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Aurel.line2,
    outlineVariant = Aurel.line,
    scrim = Color.Black,
    surfaceBright = g.card2,
    surfaceDim = g.bg,
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = g.low,
    surfaceContainer = g.card,
    surfaceContainerHigh = g.card2,
    surfaceContainerHighest = g.top,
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

private val zain = FontFamily(Font(R.font.zain_bold, FontWeight.Bold), Font(R.font.zain_extrabold, FontWeight.ExtraBold))
private val lalezar = FontFamily(Font(R.font.lalezar, FontWeight.Normal))
private fun alexandriaWeight(w: FontWeight) = Font(R.font.alexandria, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
private val alexandria = FontFamily(alexandriaWeight(FontWeight.Normal), alexandriaWeight(FontWeight.Medium), alexandriaWeight(FontWeight.SemiBold), alexandriaWeight(FontWeight.Bold))

/** The index's large face, for a sketch of it drawn inside another look. */
internal val indexFace = TextStyle(fontFamily = lalezar)

/** Figures that must not jump while they count: clock times and end times. */
val figures = TextStyle(fontFamily = inter, fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold)

private fun typography(family: FontFamily, look: Look, own: FontFamily?): Typography {
    val base = Typography()
    val body = own ?: if (look == Look.TONIGHT) alexandria else family
    fun TextStyle.f() = copy(fontFamily = body)
    // Zain and Lalezar are drawn small on their em, so their sizes go up to match the text beside them.
    fun TextStyle.title() = when (look.takeIf { own == null }) {
        Look.WALL -> copy(fontFamily = zain, fontWeight = FontWeight.ExtraBold, fontSize = fontSize * 1.16f, letterSpacing = 0.sp)
        Look.INDEX -> copy(fontFamily = lalezar, fontWeight = FontWeight.Normal, fontSize = fontSize * 1.28f, lineHeight = lineHeight * 1.2f, letterSpacing = 0.sp)
        else -> copy(fontFamily = body, fontWeight = FontWeight.SemiBold)
    }
    return Typography(
        displayLarge = base.displayLarge.title(), displayMedium = base.displayMedium.title(), displaySmall = base.displaySmall.title(),
        headlineLarge = base.headlineLarge.title(),
        headlineMedium = base.headlineMedium.title(),
        headlineSmall = base.headlineSmall.title(),
        titleLarge = base.titleLarge.title(),
        titleMedium = if (look == Look.INDEX && own == null) base.titleMedium.f().copy(fontWeight = FontWeight.SemiBold) else base.titleMedium.title(),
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

/** [face] is the viewer's own font; without one each design brings its own. */
@Composable
fun AurelTheme(look: Look = Look.CLASSIC, face: Face? = null, parts: AppParts = LocalAppParts.current, content: @Composable () -> Unit) {
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    val type = remember(arabic, look, face) { typography(if (arabic) plexArabic else inter, look, face?.family) }
    val grounds = remember(parts.ground) { Grounds.of(parts.ground) }
    val colors = remember(grounds) { scheme(grounds) }
    CompositionLocalProvider(LocalLook provides look, LocalAppParts provides parts, LocalGrounds provides grounds) {
        MaterialTheme(colorScheme = colors, typography = type, shapes = shapes, content = content)
    }
}
