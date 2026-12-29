package com.medram.aurelplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.core.Trailer
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Footed
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.DetailContent
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun loading() {
        rule.setContent {
            AurelTheme { DetailContent(Loaded(Load.Loading) {}, Actions({}, { _, _ -> }, { _, _ -> }), {}, sources()) }
        }
        rule.onNodeWithTag("title-loading").assertIsDisplayed()
        dir?.resolve("classic-loading.png")?.outputStream()?.use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun episodeOpensItsSeasonAndKeepsItsPlayTarget() = episodePage(Look.CLASSIC)
    @Test fun wallEpisodePage() = episodePage(Look.STAGE)
    @Test fun indexEpisodePage() = episodePage(Look.STAGE)

    @Test fun customEpisodeCardsKeepPlayTarget() = episodePage(Look.CLASSIC, TitleLayout.SHEET)

    private fun episodePage(look: Look, layout: TitleLayout = TitleLayout.COVER) {
        val series = UUID.randomUUID()
        val first = Item(UUID.randomUUID(), "الموسم الأول", ItemKind.SEASON, index = 1)
        val second = Item(UUID.randomUUID(), "الموسم الثاني", ItemKind.SEASON, index = 2)
        val episode = Item(UUID.randomUUID(), "العبور", ItemKind.EPISODE, seriesId = series,
            seasonId = second.id, parentIndex = 2, index = 2, seriesName = "خلف القمة")
        val previous = episode.copy(id = UUID.randomUUID(), index = 1, name = "العودة", played = true, thumbUrl = art("landscape"))
        val later = previous.copy(id = UUID.randomUUID(), index = 3, name = "الفجر", played = false, thumbUrl = art("series"))
        val another = previous.copy(id = UUID.randomUUID(), name = "الرسالة", seasonId = first.id, parentIndex = 1)
        var opened: UUID? = null
        var played: UUID? = null
        val actions = Actions({ opened = it.id }, { it, _ -> played = it.id }, { _, _ -> })
        rule.setContent {
            AurelTheme(look, parts = AppParts(layout = layout)) {
                Surface {
                    DetailContent(Loaded(Load.Ok(episode)) {}, actions, {}, sources(
                        seasons = { assertEquals(series, it); listOf(first, second) },
                        episodes = { id, season ->
                            assertEquals(series, id)
                            if (season == second.id) listOf(previous, episode, previous, later) else listOf(another)
                        },
                    ))
                }
            }
        }
        rule.onNodeWithText(second.name).assertIsSelected()
        rule.onNodeWithText("2. العبور").assertDoesNotExist()
        rule.onNodeWithText("1. العودة").performScrollTo().assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(previous.id, opened) }
        SampleLibrary.shoot(rule, "${look.name.lowercase()}-${layout.name.lowercase()}-siblings")
        rule.onNodeWithText(first.name).performClick()
        rule.onNodeWithText("1. الرسالة").assertIsDisplayed()
        rule.onNodeWithContentDescription("تشغيل").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(episode.id, played) }
    }

    @Test fun episodesWithoutSeasonFolders() {
        val series = UUID.randomUUID()
        val current = Item(UUID.randomUUID(), "العبور", ItemKind.EPISODE, seriesId = series, index = 1)
        val other = current.copy(id = UUID.randomUUID(), name = "العودة", index = 2)
        rule.setContent {
            AurelTheme {
                DetailContent(Loaded(Load.Ok(current)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {},
                    sources(seasons = { emptyList() }, episodes = { id, season ->
                        assertEquals(series, id)
                        assertEquals(null, season)
                        listOf(current, other)
                    }))
            }
        }
        rule.onNodeWithText("1. العبور").assertDoesNotExist()
        rule.onNodeWithText("2. العودة").assertIsDisplayed()
    }

    @Test fun titleReturnsOnScroll() = scrollTitle(true)
    @Test fun titleReturnsWithoutMovementToo() = scrollTitle(false)

    private fun scrollTitle(living: Boolean) {
        val series = movie.copy(kind = ItemKind.SERIES)
        val episodes = List(18) { Item(UUID.randomUUID(), "حلقة", ItemKind.EPISODE, index = it + 1) }
        rule.setContent {
            AurelTheme(parts = AppParts(living = living)) {
                Surface {
                    DetailContent(Loaded(Load.Ok(series)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {},
                        sources(episodes = { _, _ -> episodes }))
                }
            }
        }
        val capsule = rule.onNodeWithTag("floating-title")
        capsule.assertDoesNotExist()
        rule.onRoot().performTouchInput { swipeUp() }
        capsule.assertIsDisplayed().assertTextEquals(series.name)
        SampleLibrary.shoot(rule, if (living) "classic-floating-title" else "plain-floating-title")
        // From below the strip, which is not part of the page.
        repeat(4) { rule.onRoot().performTouchInput { swipeDown(startY = height * 0.3f) } }
        capsule.assertDoesNotExist()
    }

    @Test fun customCover() = titleLayout(TitleLayout.COVER, Look.CLASSIC)
    @Test fun customSheet() = titleLayout(TitleLayout.SHEET, Look.STAGE)
    @Test @Config(qualifiers = TV) fun customSheetTv() = titleLayout(TitleLayout.SHEET, Look.CLASSIC, tv = true)
    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi", fontScale = 1.25f)
    fun customCoverSmall() = titleLayout(TitleLayout.COVER, Look.CLASSIC, small = true)

    private fun titleLayout(layout: TitleLayout, look: Look, tv: Boolean = false, small: Boolean = false) {
        val name = if (dir != null) logo() else null
        val item = movie.copy(logoUrl = name)
        var played: UUID? = null
        val stack = BackStack(mutableStateListOf(Route.Home, Route.Detail(item.id.toString())))
        rule.setContent {
            AurelTheme(look, parts = AppParts(layout = layout)) {
                val ground = Aurel.bg
                Surface {
                    Footed(stack, { ground }, bar = !tv) {
                        DetailContent(Loaded(Load.Ok(item)) {}, Actions({}, { start, _ -> played = start.id }, { _, _ -> }), {},
                            sources())
                    }
                }
            }
        }
        rule.onNodeWithTag("layout-${layout.name}").assertIsDisplayed()
        SampleLibrary.shoot(rule, "detail-${layout.name}-${look.name}" + if (tv) "-tv" else if (small) "-small" else "")
        val play = rule.onNodeWithContentDescription("تشغيل")
        if (tv) play.assertIsFocused()
        play.assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(item.id, played) }
    }

    @Test @Config(qualifiers = "en-w840dp-h420dp-land-mdpi")
    fun customCoverLandscapeKeepsOnePlay() {
        val film = movie.copy(positionMs = 180_000)
        rule.setContent {
            AurelTheme(parts = AppParts()) {
                Surface {
                    DetailContent(Loaded(Load.Ok(film)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {}, sources())
                }
            }
        }
        rule.onNodeWithContentDescription("Resume from 3:00").assertIsDisplayed()
        SampleLibrary.shoot(rule, "cover-landscape")
    }

    @Test fun customSheetShowsAvailableTrailers() {
        val preview = Trailer("مقدمة", "https://example.invalid/trailer")
        val film = movie.copy(trailers = listOf(preview))
        rule.setContent {
            AurelTheme(parts = AppParts(layout = TitleLayout.SHEET)) {
                Surface {
                    DetailContent(Loaded(Load.Ok(film)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {}, sources())
                }
            }
        }
        rule.onNodeWithContentDescription("الإعلان الدعائي").performScrollTo().performClick()
        rule.onNodeWithText(preview.name).assertIsDisplayed()
    }

    /** Every layout in every design keeps what the title is above what can be done with it. */
    @Test fun factsStandAbovePlayEverywhere() {
        val look = mutableStateOf(Look.CLASSIC)
        val layout = mutableStateOf(TitleLayout.COVER)
        rule.setContent {
            AurelTheme(look.value, parts = AppParts(layout = layout.value)) {
                Surface { DetailContent(Loaded(Load.Ok(movie)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {}, sources()) }
            }
        }
        for (l in Look.entries) for (t in TitleLayout.entries) {
            rule.runOnIdle { look.value = l; layout.value = t }
            rule.waitForIdle()
            val facts = rule.onNodeWithText("2026", substring = true).getUnclippedBoundsInRoot()
            val play = rule.onNodeWithContentDescription("تشغيل").getUnclippedBoundsInRoot()
            assertTrue("$l $t: $facts $play", facts.bottom <= play.top)
            val rated = rule.onNodeWithContentDescription("TMDB 8.4").getUnclippedBoundsInRoot()
            assertTrue("$l $t: $rated $play", rated.bottom <= play.top)
            SampleLibrary.shoot(rule, "unified-${l.name}-${t.name}")
        }
    }

    // One shows the title's logo; without one the name is written in its place, which the other two here check.
    @Test fun movie() = render(movie.copy(logoUrl = logo()), "تشغيل", "movie-ar", TitleLayout.SHEET)

    @Test fun series() = render(movie.copy(kind = ItemKind.SERIES, runtimeMs = null), "تشغيل \u2068S1:E1\u2069", "series-ar")

    @Test
    @Config(qualifiers = "w840dp-h420dp-land-mdpi")
    fun landscapeResume() = render(movie.copy(positionMs = 180_000), "Resume from 3:00", "resume-landscape")

    private fun render(item: Item, label: String, name: String, layout: TitleLayout = TitleLayout.COVER) {
        val seasons = listOf("الموسم الأول", "الموسم الثاني").map { Item(UUID.randomUUID(), it, ItemKind.SEASON) }
        val episodes = listOf("العودة", "الرسالة", "العبور").mapIndexed { index, title ->
            Item(UUID.randomUUID(), title, ItemKind.EPISODE, index = index + 1, parentIndex = 1, thumbUrl = art("landscape"), runtimeMs = 2_850_000)
        }
        rule.setContent {
            AurelTheme(parts = AppParts(layout = layout)) {
                Surface {
                    DetailContent(
                        Loaded(Load.Ok(item)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {},
                        sources(seasons = { seasons }, episodes = { _, _ -> episodes }),
                    )
                }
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
