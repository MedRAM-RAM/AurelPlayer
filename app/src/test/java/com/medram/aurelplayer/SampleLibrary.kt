package com.medram.aurelplayer

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.medram.aurelplayer.core.Because
import com.medram.aurelplayer.core.Choices
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.MediaTech
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.core.Reason
import com.medram.aurelplayer.core.Rights
import com.medram.aurelplayer.core.TrackInfo
import com.medram.aurelplayer.core.Trailer
import com.medram.aurelplayer.core.Version
import com.medram.aurelplayer.core.VideoInfo
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.More
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.Sources
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers

/** A small library with the open films of Blender Studio. Their pictures come from SHOT_DIR when it is set. */
internal object SampleLibrary {
    val dir: File? = System.getenv("SHOT_DIR")?.let(::File)

    private fun art(name: String) = dir?.resolve(name)?.takeIf { it.isFile }?.let { Uri.fromFile(it).toString() }

    /** BlurHashes of the stills, as a Jellyfin server stores them. */
    private val hashes = mapOf(
        "charge" to "WD4DAIL}kpadtRRQogWAozV@kCfPMIt,aLozV@oyo~aKV@o|aKj]",
        "sintel" to "WwFWOJ\$\$\$\$NInQV]}XxYxYNInjaM-9fis-WDf8jIX5R+oJf8W;oL",
        "tears-of-steel" to "WiF\$eO%MtRjsjYof~Vt5j]j[WVf6%1RjWBayWWf6tRbHofkCj@ay",
        "cosmos-laundromat" to "W34Lax9ERP-=D~xw%iMwa\$xuM^o#jWWYj[oHR.t5s%S7j[nzS7oI",
        "spring" to "WOBCDZ0|ae-AJUR%={EMn\$t6R-WBxZNbxDS3R+xFoeR,s,S4WCs.",
        "hero" to "W35E%7WA9Dx^-:IT%Oo#NHngt6WFNGo#xZWANHt7R:j?xZW?M{s:",
        "singularity" to "W95YmXDgMc%Na_Rk%iMwjYo#WAWBISt8tRRjV@t8axogV@o#V@of",
        "wing-it" to "WCCitOS4B;Mxx^\$g1hW?+aXUR\$OY\$+IWx?W=XUnh-6IoTKt7v|ai",
        "sprite-fright" to "WF7B\$jI79D-Dt8OaNDsFt8NZV[t1D}s;%4SuadaKtAR%e+sqX9aP",
        "agent-327" to "WIBxTT0}E2-pbHRP5k\$*t7aKR*X8R*oKs:NaoJs:ahkBjsWBkCoe",
        "coffee-run" to "WBELmV4;9u-7xvN24UXVt3nNNLxt9Y-iN1xujWWB-.ITj]t8V@WA",
        "elephants-dream" to "WIB3E30L%L%1E2%M%LIoxaazIp%1Ip%1jYWWWVoKs:ayoKofR*of",
        "big-buck-bunny" to "WI9@YKOZNI~AI9IpW-xtxWV@WAs+NGoet6NIoft6k9a_WVj?oJWB",
        "dailydweebs" to "W4B34;ITI8}A0yWA?KwG=Eoy,pxHEQsoS1S#-BNZXKtRoNE1baw|",
        "caminandes-3" to "W74x_BM{8w.7yDD%tRadRPo}t7VsS2s.soNHfixYR+j[oJWBkCof",
    )

    private fun film(key: String, name: String, year: Int, minutes: Int, genre: String, story: String, seen: Float = 0f, kind: ItemKind = ItemKind.MOVIE) = Item(
        UUID.nameUUIDFromBytes(key.toByteArray()), name, kind, overview = story, year = year, runtimeMs = if (kind == ItemKind.SERIES) null else minutes * 60_000L,
        rating = 7.9f, critics = 92f, officialRating = "PG-13", genres = listOf(genre), positionMs = (minutes * 60_000L * seen).toLong(),
        posterUrl = art("poster-$key.jpg"), backdropUrl = art("bg-$key.jpg"), logoUrl = art("logo-$key.png"),
        tech = MediaTech("4K", "HDR10", "5.1", listOf("ara", "eng")), hash = hashes[key],
        people = listOf("Colin Levy", "Hjalti Hjálmarsson", "Beau Gerbrands", "Pablo Vazquez").mapIndexed { i, n -> Person(UUID(7, i.toLong()), n, listOf("إخراج", "تحريك", "إضاءة", "صوت")[i], null) },
    )

    val charge = film("charge", "شحنة", 2022, 104, "خيال علمي", "رجل يبحث عن بطاريات في مصنع مهجور، فيجد آلة تنتظره.", 0.62f)
    val sintel = film("sintel", "سينتل", 2010, 118, "مغامرة", "محاربة شابة تعبر الجبال والصحراء بحثًا عن تنينها الصغير.", 0.35f)
    val steel = film("tears-of-steel", "دموع من فولاذ", 2012, 124, "خيال علمي", "محاربون وعلماء يحاولون إصلاح ماضٍ دمّر أمستردام.", 0.21f)
    val laundromat = film("cosmos-laundromat", "مغسلة الكون", 2015, 109, "فانتازيا", "خروف يائس يلتقي بائعًا يعرض عليه حياة أخرى.", 0.84f)
    val spring = film("spring", "ربيع", 2019, 96, "فانتازيا", "راعية وكلبها يواجهان أرواحًا قديمة كي يعود الربيع.")
    val hero = film("hero", "بطل", 2018, 88, "أكشن", "عجوز وآلة طائرة ومطاردة لا تنتهي فوق الغيوم.")
    val singularity = film("singularity", "التفرّد", 2026, 132, "خيال علمي", "رحلة وحيدة إلى قلب كائن أكبر من الكواكب.")
    val wingIt = film("wing-it", "ارتجال", 2023, 90, "كوميديا", "قط وكلب يبنيان مركبة فضاء من الخردة.")
    val fright = film("sprite-fright", "رعب الجنيات", 2021, 101, "كوميديا رعب", "رحلة مدرسية إلى غابة تدافع عن نفسها.")
    val agent = film("agent-327", "العميل 327", 2017, 92, "أكشن كوميدي", "عميل سري يدخل دكان حلاقة ليس كما يبدو.")
    val coffee = film("coffee-run", "مشوار القهوة", 2020, 84, "رومانسي", "كوب قهوة يعيدها إلى كل ما كان بينهما.")
    val elephants = film("elephants-dream", "حلم الأفيال", 2006, 113, "خيال", "رجلان داخل آلة لا نهاية لها، وكل منهما يراها بعينه.")
    val bunny = film("big-buck-bunny", "الأرنب الكبير", 2008, 79, "عائلي", "أرنب طيّب يقرر أن يردّ على ثلاثة قوارض.")
    val dweebs = film("dailydweebs", "يوميات دويبز", 2017, 42, "كوميديا", "ديناصور أليف يكتشف الفناء الخلفي.", kind = ItemKind.SERIES)
    val llama = film("caminandes-3", "كامينانديس", 2016, 48, "كوميديا", "اللاما كورو والبطريق يتنافسان على آخر حبات التوت.", kind = ItemKind.SERIES)

    /** [charge] as its own page knows it: two files with their tracks, a trailer, an extra and a studio. */
    val chargeWhole = charge.copy(
        versions = listOf(
            Version(
                "a", "4K HDR", MediaTech("4K", "HDR10", "5.1", emptyList()), "mkv", 18_400_000_000, 23_600_000, "/media/films/Charge (2022)/Charge (2022) - 4K HDR.mkv", VideoInfo("hevc", 3840, 1608, 23.976f, 10, "HDR10", 22_100_000),
                listOf(TrackInfo(1, "العربية - AAC - Stereo", "ara", "aac"), TrackInfo(2, "English - TrueHD - 5.1", "eng", "truehd", default = true)),
                listOf(TrackInfo(3, "العربية - SUBRIP", "ara", "subrip"), TrackInfo(4, "English - PGSSUB", "eng", "pgssub")),
            ),
            Version("b", "1080p", MediaTech("1080p", null, "2.0", emptyList()), "mp4", 3_100_000_000, 4_000_000, "/media/films/Charge (2022)/Charge (2022) - 1080p.mp4", VideoInfo("h264", 1920, 804, 24f, 8, "SDR", 3_800_000), listOf(TrackInfo(1, "English - AAC - Stereo", "eng", "aac"))),
        ),
        trailers = listOf(Trailer("Official trailer", "https://www.youtube.com/watch?v=UXqq0ZvbOnk")), localTrailers = 0, extras = 1, studios = listOf("Blender Studio"), canDelete = true,
    )
    val making = Item(UUID(8, 1), "كيف صُنع الفيلم", ItemKind.VIDEO, runtimeMs = 9 * 60_000L, thumbUrl = art("bg-hero.jpg"))
    val saga = film("saga", "أفلام Blender", 2006, 0, "خيال", "أفلام الاستوديو المفتوحة من أولها إلى آخرها.", kind = ItemKind.COLLECTION).copy(posterUrl = art("poster-spring.jpg"), backdropUrl = art("bg-spring.jpg"), runtimeMs = null)
    val evening = Item(UUID(9, 1), "سهرة الخميس", ItemKind.PLAYLIST)
    val evenings = listOf(charge, spring, coffee, bunny).mapIndexed { i, item -> item.copy(entryId = "e$i") }

    val season = Item(UUID(3, 1), "الموسم 1", ItemKind.SEASON, seriesId = llama.id)
    val episodes = listOf("الحبة الأخيرة", "طريق الجنوب", "السياج", "عاصفة الثلج", "العودة").mapIndexed { i, name ->
        Item(
            UUID(4, i.toLong()), name, ItemKind.EPISODE, seriesId = llama.id, seriesName = llama.name, seasonId = season.id, index = i + 1, parentIndex = 1,
            runtimeMs = 48 * 60_000L, positionMs = if (i == 1) 14 * 60_000L else 0, played = i == 0, logoUrl = llama.logoUrl, backdropUrl = llama.backdropUrl,
            thumbUrl = listOf(art("bg-caminandes-3.jpg"), art("bg-caminandes-2.jpg"))[i % 2], posterUrl = llama.posterUrl, overview = llama.overview, hash = llama.hash,
        )
    }

    val choices = Choices(
        genres = listOf("أكشن", "خيال علمي", "دراما", "رعب", "رومانسي", "عائلي", "غموض", "فانتازيا", "كوميديا", "مغامرة", "وثائقي"), decades = listOf(2020, 2010, 2000, 1990),
        ratings = listOf("G", "PG", "PG-13", "R"), audio = listOf("ara" to "Arabic", "eng" to "English", "fre" to "French"), subtitles = listOf("ara" to "Arabic", "eng" to "English"),
    )

    val films = Library(UUID(1, 1), "الأفلام", "movies", art("bg-spring.jpg"))
    val shows = Library(UUID(1, 2), "المسلسلات", "tvshows", art("bg-caminandes-2.jpg"))
    val home = Home(
        resume = listOf(charge, sintel, steel, laundromat), nextUp = listOf(episodes[1]), libraries = listOf(films, shows),
        latest = listOf(films to listOf(singularity, wingIt, fright, agent, coffee, elephants, bunny, spring, hero, steel, sintel, charge), shows to listOf(llama, dweebs)),
        favorites = listOf(spring, sintel, agent),
    )

    /**
     * Fills the screens' cache, so every page draws without a server, and decodes pictures on the main thread: Robolectric's
     * native runtime aborts now and then when worker threads are the first to decode, and this way nothing has to be waited for.
     */
    fun seed() {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext()).coroutineContext(Dispatchers.Main.immediate).build())
        ScreenCache.clear()
        ScreenCache.put("home", home)
        ScreenCache.put("libraries", home.libraries)
        (home.latest.flatMap { it.second } + home.resume + episodes).forEach { ScreenCache.put("item:${it.id}", it) }
        listOf(llama, dweebs).forEach {
            ScreenCache.put("seasons:${it.id}", listOf(season))
            ScreenCache.put("next:${it.id}", episodes[1])
            ScreenCache.put("episodes:${it.id}:${season.id}", episodes)
        }
        ScreenCache.put("item:${charge.id}", chargeWhole)
        ScreenCache.put("extras:${charge.id}", listOf(making))
        ScreenCache.put("sets:${charge.id}", listOf(saga to listOf(elephants, bunny, sintel, steel, charge)))
        ScreenCache.put("item:${saga.id}", saga)
        ScreenCache.put("inside:${saga.id}", listOf(elephants, bunny, sintel, steel, charge))
        ScreenCache.put("item:${evening.id}", evening.copy(canDelete = true))
        ScreenCache.put("playlist:${evening.id}", evenings)
        ScreenCache.put("rights", Rights(admin = true, collections = true, delete = true, download = true, subtitles = true))
        ScreenCache.put("choices:library:${films.id}", choices)
        episodes.forEachIndexed { i, episode -> ScreenCache.put("following:${episode.id}", episodes.drop(i + 1)) }
        home.latest.flatMap { it.second }.forEach { ScreenCache.put("similar:${it.id}", listOf(spring, hero, agent, coffee, bunny, wingIt) - it) }
    }

    /** The home rows the server works out: why something is recommended, what fits, and what airs next. */
    val more: More
        get() {
            val today = LocalDate.now()
            val next = episodes.last().copy(missing = true, since = today.plusDays(1).toEpochDay())
            val coming = listOf(next, next.copy(id = UUID(4, 9), name = "المطر", seriesId = dweebs.id, seriesName = dweebs.name, since = today.plusDays(9).toEpochDay(), thumbUrl = dweebs.backdropUrl, backdropUrl = dweebs.backdropUrl, posterUrl = dweebs.posterUrl, logoUrl = dweebs.logoUrl, hash = dweebs.hash))
            return More(
                listOf(Because(Reason.WATCHED, sintel.name, listOf(spring, wingIt, hero, coffee)), Because(Reason.DIRECTOR, "Colin Levy", listOf(agent, sintel, charge))),
                listOf(bunny, elephants, singularity, fright, agent), coming,
            )
        }

    /**
     * Waits until the screen stops changing, then writes it to SHOT_DIR, with the texts that did not fit beside it. Does nothing without it.
     * A sheet is a [dialog] too: a window of its own.
     */
    fun shoot(rule: ComposeContentTestRule, name: String, dialog: Boolean = false) {
        val out = dir?.resolve("out")?.apply { mkdirs() } ?: return
        val until = System.currentTimeMillis() + 9000
        var last: Bitmap? = null
        var still = 0
        while (System.currentTimeMillis() < until && still < 2) {
            rule.mainClock.advanceTimeBy(700)
            rule.waitForIdle()
            val now = (if (dialog) rule.onNode(isDialog()) else rule.onRoot()).captureToImage().asAndroidBitmap()
            still = if (last?.sameAs(now) == true) still + 1 else 0
            last = now
        }
        out.resolve("$name.png").outputStream().use { last?.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.cutTexts().takeIf { it.isNotEmpty() }?.let { out.resolve("$name.cut.txt").writeText(it.joinToString("\n")) }
    }
}

/** A title page's answers without a server: nothing, except what a test gives. */
internal fun sources(
    seasons: suspend (UUID) -> List<Item> = { emptyList() }, episodes: suspend (UUID, UUID?) -> List<Item> = { _, _ -> emptyList() }, next: suspend (UUID) -> Item? = { null },
    similar: suspend (UUID) -> List<Item> = { emptyList() }, inside: suspend (UUID) -> List<Item> = { emptyList() }, extras: suspend (Item) -> List<Item> = { emptyList() },
) = Sources(ApplicationProvider.getApplicationContext<AurelApp>().client, seasons, episodes, next, similar, inside, { emptyList() }, extras)

/** Presses the remote's keys one after another: L, R, U, D for the arrows and O for OK. A [dialog] is a window of its own. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeContentTestRule.press(keys: String, dialog: Boolean = false) = keys.forEach { c ->
    val key = when (c) {
        'L' -> Key.DirectionLeft
        'R' -> Key.DirectionRight
        'U' -> Key.DirectionUp
        'D' -> Key.DirectionDown
        else -> Key.DirectionCenter
    }
    (if (dialog) onNode(isDialog()) else onRoot()).performKeyInput { pressKey(key) }
    waitForIdle()
}
