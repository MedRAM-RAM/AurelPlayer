package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.ui.theme.lalezar
import java.util.Locale
import kotlin.math.roundToInt

/** Where a rating comes from. The names are the sites' own and are not translated. */
internal enum class RatingSite(val label: String) { IMDB("IMDb"), TMDB("TMDB"), TOMATOES("Rotten Tomatoes") }

internal data class SiteRating(val site: RatingSite, val value: String, val fresh: Boolean = true)

/**
 * The server's community rating is TMDB's, as a Jellyfin server fills it unless told otherwise, and its critics' one is
 * that of Rotten Tomatoes. IMDb's is known only through Aurel Server.
 */
internal fun ratingsOf(page: TitlePage): List<SiteRating> {
    fun tenth(value: Float?) = value?.takeIf { it > 0 }?.let { "%.1f".format(Locale.ROOT, it) }
    return listOfNotNull(
        tenth(page.imdb)?.let { SiteRating(RatingSite.IMDB, it) },
        tenth(page.item.rating)?.let { SiteRating(RatingSite.TMDB, it) },
        page.item.critics?.takeIf { it > 0 }?.let { SiteRating(RatingSite.TOMATOES, "${it.roundToInt()}%", fresh = it >= 60) },
    )
}

@Composable
internal fun RatingNumber(value: String, size: TextUnit) = Text(
    value, color = Color.White, maxLines = 1,
    style = TextStyle(fontFamily = lalezar, fontSize = size, lineHeight = size, textDirection = TextDirection.Ltr,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
)

/** One site's rating, read out as one thing. */
internal fun Modifier.rating(rating: SiteRating) = clearAndSetSemantics { contentDescription = "${rating.site.label} ${rating.value}" }

/** The site's mark, drawn: a yellow plate for IMDb, a dark one for TMDB, a tomato or its splash for the critics. */
@Composable
internal fun SiteMark(rating: SiteRating, height: Dp, modifier: Modifier = Modifier) {
    when (rating.site) {
        RatingSite.IMDB -> Plate("IMDb", Color(0xFFF5C518), Color.Black, height, modifier)
        RatingSite.TMDB -> Plate("TMDB", Color(0xFF0D253F), Color(0xFF01B4E4), height, modifier)
        RatingSite.TOMATOES -> Tomato(rating.fresh, height, modifier)
    }
}

@Composable
private fun Plate(name: String, plate: Color, ink: Color, height: Dp, modifier: Modifier) {
    val size = with(LocalDensity.current) { (height * 0.74f).toSp() }
    Box(modifier.height(height).background(plate, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Text(name, color = ink, maxLines = 1,
            style = TextStyle(fontFamily = lalezar, fontSize = size, lineHeight = size, textDirection = TextDirection.Ltr,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
    }
}

@Composable
private fun Tomato(fresh: Boolean, height: Dp, modifier: Modifier) {
    // A round mark looks smaller than a plate of its height.
    Canvas(modifier.size(height * 1.15f)) {
        val s = this.size.minDimension
        fun path(vararg points: Float) = Path().apply {
            moveTo(points[0] * s, points[1] * s)
            for (i in 2 until points.size step 2) lineTo(points[i] * s, points[i + 1] * s)
            close()
        }
        if (fresh) {
            drawCircle(Color(0xFFFA320A), radius = 0.42f * s, center = center.copy(y = 0.57f * s))
            drawPath(path(0.5f, 0.24f, 0.3f, 0.08f, 0.46f, 0.12f, 0.53f, 0f, 0.6f, 0.13f, 0.78f, 0.1f, 0.62f, 0.23f, 0.7f, 0.34f, 0.5f, 0.28f, 0.34f, 0.34f), Color(0xFF00912D))
        } else drawPath(path(
            0.5f, 0.04f, 0.6f, 0.28f, 0.87f, 0.14f, 0.77f, 0.4f, 0.98f, 0.54f, 0.74f, 0.63f, 0.85f, 0.9f, 0.58f, 0.76f,
            0.46f, 0.98f, 0.37f, 0.74f, 0.11f, 0.86f, 0.23f, 0.6f, 0.02f, 0.46f, 0.26f, 0.37f, 0.16f, 0.12f, 0.4f, 0.27f,
        ), Color(0xFF0AC855))
    }
}
