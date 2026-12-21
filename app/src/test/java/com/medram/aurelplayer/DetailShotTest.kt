package com.medram.aurelplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.DetailContent
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.io.File
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Optional local artwork in SHOT_DIR lets the same checks run without network access. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-w390dp-h844dp-xhdpi")
class DetailShotTest {
    @get:Rule val rule = createComposeRule()
    private val dir = System.getenv("SHOT_DIR")?.let(::File)

    private fun art(name: String) = dir?.resolve("$name.jpg")?.takeIf { it.isFile }?.let { Uri.fromFile(it).toString() }

    private val movie = Item(
        UUID.randomUUID(), "خلف القمة", ItemKind.MOVIE, year = 2026, rating = 8.4f,
        runtimeMs = 6_480_000, officialRating = "PG", genres = listOf("مغامرة", "غموض", "دراما"),
        overview = "تعود ليلى إلى قريتها الجبلية بعد غياب طويل. تقودها خريطة قديمة عبر ممرّ ثلجي بحثًا عن شقيقها الذي اختفى قبل عشر سنوات.",
        posterUrl = art("portrait"), backdropUrl = art("landscape"),
        people = listOf("ندى عادل", "سليم ناصر", "مريم حسن", "آدم عمر").mapIndexed { index, name ->
            Person(UUID.randomUUID(), name, listOf("ليلى", "سامي", "نور", "يونس")[index], art("cast-$index"))
        },
    )

    // A transparent logo exercises the same file decoder as server artwork without a server.
    private fun logo(): String {
        val image = Bitmap.createBitmap(640, 180, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 96f
            typeface = Typeface.DEFAULT_BOLD
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
        }
        Canvas(image).drawText("خـلـف الـقـمّـة", 320f, 125f, paint)
        val file = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "sample-title.png")
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file).toString()
    }

    @Test fun movie() = render(movie.copy(logoUrl = logo()), "تشغيل", "movie-ar")

    @Test fun series() = render(movie.copy(kind = ItemKind.SERIES, runtimeMs = null), "تشغيل S1:E1", "series-ar")

    @Test
    @Config(qualifiers = "w840dp-h420dp-land-mdpi")
    fun landscapeResume() = render(movie.copy(positionMs = 180_000), "Resume from 3:00", "resume-landscape")

    private fun render(item: Item, label: String, name: String) {
        val seasons = listOf("الموسم الأول", "الموسم الثاني").map { Item(UUID.randomUUID(), it, ItemKind.SEASON) }
        val episodes = listOf("العودة", "الرسالة", "العبور").mapIndexed { index, title ->
            Item(UUID.randomUUID(), title, ItemKind.EPISODE, index = index + 1, parentIndex = 1, thumbUrl = art("landscape"), runtimeMs = 2_850_000)
        }
        rule.setContent {
            AurelTheme {
                DetailContent(
                    Loaded(Load.Ok(item)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {},
                    seasonsFor = { seasons }, episodesFor = { _, _ -> episodes }, similarFor = { emptyList() },
                )
            }
        }
        rule.onNodeWithContentDescription(label).assertIsDisplayed()
        if (item.logoUrl != null) {
            rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription(item.name).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(item.name).assertDoesNotExist()
            rule.onNodeWithContentDescription(item.name).assertIsDisplayed()
        } else {
            rule.onNodeWithText(item.name).assertIsDisplayed()
        }
        dir?.resolve("$name.png")?.outputStream()?.use {
            if (item.backdropUrl != null) {
                rule.waitUntil(5_000) {
                    val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
                    val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 4)
                    Color.red(pixel) + Color.green(pixel) + Color.blue(pixel) > 90
                }
            }
            if (item.logoUrl != null) {
                // Coil can still be fading in the white sample logo after decode succeeds.
                rule.waitUntil(5_000) {
                    val logo = rule.onNodeWithContentDescription(item.name).captureToImage().asAndroidBitmap()
                    (0 until logo.height step 4).any { y ->
                        (0 until logo.width step 4).any { x -> logo.getPixel(x, y) == Color.WHITE }
                    }
                }
            }
            rule.waitForIdle()
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
