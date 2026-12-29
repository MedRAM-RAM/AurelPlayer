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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.TitleDesign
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
    @Test fun wallEpisodePage() = episodePage(Look.WALL)
    @Test fun indexEpisodePage() = episodePage(Look.INDEX)

    @Test fun customEpisodeCardsKeepPlayTarget() = episodePage(Look.CLASSIC, TitleDesign(TitleLayout.PANORAMA, cards = true))

    private fun episodePage(look: Look, design: TitleDesign? = null) {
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
            AurelTheme(look, parts = AppParts(details = design)) {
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
        SampleLibrary.shoot(rule, if (design == null) "${look.name.lowercase()}-siblings" else "detail-siblings")
        rule.onNodeWithText(first.name).performClick()
        rule.onNodeWithText("1. الرسالة").assertIsDisplayed()
        rule.onNodeWithText("تشغيل").performScrollTo().performClick()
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
    @Test fun plainClassicDoesNotFloat() = scrollTitle(false)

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
        if (living) {
            capsule.assertIsDisplayed().assertTextEquals(series.name)
            SampleLibrary.shoot(rule, "classic-floating-title")
            repeat(3) { rule.onRoot().performTouchInput { swipeDown() } }
        }
        capsule.assertDoesNotExist()
    }

    @Test fun customCinema() = titleLayout(TitleLayout.CINEMA, Look.CLASSIC)
    @Test fun customGlass() = titleLayout(TitleLayout.GLASS, Look.INDEX)
    @Test fun customPanorama() = titleLayout(TitleLayout.PANORAMA, Look.WALL)
    @Test @Config(qualifiers = TV) fun customPanoramaTv() = titleLayout(TitleLayout.PANORAMA, Look.CLASSIC, tv = true)
    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi", fontScale = 1.25f)
    fun customGlassSmall() = titleLayout(TitleLayout.GLASS, Look.CLASSIC)

    private fun titleLayout(layout: TitleLayout, look: Look, tv: Boolean = false) {
        val design = TitleDesign(layout, logo = layout != TitleLayout.GLASS)
        val name = if (dir != null) logo() else null
        val item = movie.copy(logoUrl = name)
        var played: UUID? = null
        val stack = BackStack(mutableStateListOf(Route.Home, Route.Detail(item.id.toString())))
        rule.setContent {
            AurelTheme(look, parts = AppParts(details = design)) {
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
        SampleLibrary.shoot(rule, "detail-${layout.name}-${look.name}" + if (tv) "-tv" else "")
        if (!design.logo) rule.onNodeWithText(item.name).assertIsDisplayed()
        val play = if (layout == TitleLayout.GLASS) rule.onNodeWithContentDescription("تشغيل") else rule.onNodeWithText("تشغيل")
        if (tv) play.assertIsFocused()
        play.assertIsDisplayed()
        if (layout == TitleLayout.GLASS) play.performTouchInput { click(Offset(center.x, height * 0.24f)) }
        else play.performClick()
        rule.runOnIdle { assertEquals(item.id, played) }
    }

    @Test @Config(qualifiers = "en-w840dp-h420dp-land-mdpi")
    fun customCinemaLandscapeKeepsOnePlay() {
        val film = movie.copy(positionMs = 180_000)
        rule.setContent {
            AurelTheme(parts = AppParts(details = TitleDesign(TitleLayout.CINEMA, pin = true))) {
                Surface {
                    DetailContent(Loaded(Load.Ok(film)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {}, sources())
                }
            }
        }
        rule.onNodeWithText("Resume from 3:00").assertIsDisplayed()
        rule.onNodeWithTag("play-dock").assertIsDisplayed()
        SampleLibrary.shoot(rule, "cinema-landscape")
    }

    @Test fun customPanoramaShowsAvailableTrailers() {
        val preview = Trailer("مقدمة", "https://example.invalid/trailer")
        val film = movie.copy(trailers = listOf(preview))
        rule.setContent {
            AurelTheme(parts = AppParts(details = TitleDesign(TitleLayout.PANORAMA))) {
                Surface {
                    DetailContent(Loaded(Load.Ok(film)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {}, sources())
                }
            }
        }
        rule.onNodeWithContentDescription("الإعلان الدعائي").performScrollTo().performClick()
        rule.onNodeWithText(preview.name).assertIsDisplayed()
    }

    @Test fun customPinnedSeriesKeepsOnePlayAndRestartWhileScrolling() {
        val series = movie.copy(kind = ItemKind.SERIES, runtimeMs = null, backdropUrl = art("series"))
        val episodes = List(15) { Item(UUID.randomUUID(), "حلقة", ItemKind.EPISODE, parentIndex = 1,
            positionMs = if (it == 0) 99_000 else 0, runtimeMs = 1_293_000, index = it + 1) }
        val plays = mutableListOf<Pair<UUID, Boolean>>()
        val stack = BackStack(mutableStateListOf(Route.Home, Route.Detail(series.id.toString())))
        rule.setContent {
            AurelTheme(parts = AppParts(details = TitleDesign(TitleLayout.GLASS, pin = true))) {
                val ground = Aurel.bg
                Surface {
                    Footed(stack, { ground }) {
                        DetailContent(Loaded(Load.Ok(series)) {}, Actions({}, { i, reset -> plays += i.id to reset }, { _, _ -> }), {},
                            sources(episodes = { _, _ -> episodes }))
                    }
                }
            }
        }
        SampleLibrary.shoot(rule, "detail-pinned")
        val play = rule.onNodeWithText("متابعة", substring = true)
        play.assertIsDisplayed()
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(8)
        rule.onNodeWithText("7. حلقة").assertIsDisplayed()
        rule.onNodeWithTag("play-dock").assertIsDisplayed()
        play.assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("التشغيل من البداية").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(listOf(episodes[0].id to false, episodes[0].id to true), plays) }
        SampleLibrary.shoot(rule, "detail-pinned-scrolled")
    }

    @Test fun movie() = render(movie.copy(logoUrl = logo()), "تشغيل", "movie-ar")

    @Test fun series() = render(movie.copy(kind = ItemKind.SERIES, runtimeMs = null), "تشغيل \u2068S1:E1\u2069", "series-ar")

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
                Surface {
                    DetailContent(
                        Loaded(Load.Ok(item)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {},
                        sources(seasons = { seasons }, episodes = { _, _ -> episodes }),
                    )
                }
            }
        }
        rule.onNodeWithText(label).assertIsDisplayed()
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
