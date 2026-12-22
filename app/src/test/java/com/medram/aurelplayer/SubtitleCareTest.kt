package com.medram.aurelplayer

import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.FakeServer.Companion.item
import com.medram.aurelplayer.core.FakeServer.Companion.list
import com.medram.aurelplayer.core.MadeUpSound
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.player.PlayRequest
import com.medram.aurelplayer.player.PlayerViewModel
import com.medram.aurelplayer.player.Sync
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Subtitles the player remembers and brings in time by itself, and intros it finds. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SubtitleCareTest {
    private val server = FakeServer()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    /** Somebody new each time: what was remembered for the others stays in the settings. */
    private val me = UUID.randomUUID()
    private val film = UUID(0, 2)
    private val length = 40 * 60_000L
    private val lines = MadeUpSound.lines(1, length)
    private val players = mutableListOf<PlayerViewModel>()

    private fun player(id: UUID = film) = PlayerViewModel(app, app.client, app.settings, app.http, app.together).also { players += it; it.start(PlayRequest(id)) }

    private fun stream(index: Int, type: String, more: String) =
        """{"Index":$index,"Type":"$type","VideoRange":"SDR","VideoRangeType":"SDR","AudioSpatialFormat":"None","IsInterlaced":false,"IsDefault":false,"IsForced":false,"IsHearingImpaired":false,"IsOriginal":false,
            "IsTextSubtitleStream":${type == "Subtitle"},"SupportsExternalStream":true,$more}"""

    private fun text(id: UUID, index: Int, language: String, title: String, external: Boolean) = stream(
        index, "Subtitle", """"Codec":"subrip","Language":"$language","DisplayTitle":"$title","IsExternal":$external,"DeliveryMethod":"External","DeliveryUrl":"/Videos/$id/source/Subtitles/$index/0/Stream.srt"""",
    )

    /** Offers a title with the sound of [talk], and the subtitles [streams]. */
    private fun offer(id: UUID, name: String, type: String = "Movie", more: String = "", streams: List<String> = emptyList()) {
        val source = """{"Id":"${id.toString().replace("-", "")}","Name":"$name","Path":"/a.mkv","Protocol":"File","Type":"Default","IsRemote":false,"RunTimeTicks":${length * 10_000},"SupportsTranscoding":true,"SupportsDirectStream":true,"SupportsDirectPlay":true,
            "ReadAtNativeFramerate":false,"IgnoreDts":false,"IgnoreIndex":false,"GenPtsInput":false,"IsInfiniteStream":false,"RequiresOpening":false,"RequiresClosing":false,"RequiresLooping":false,"SupportsProbing":true,"HasSegments":false,"TranscodingSubProtocol":"http",
            "Container":"mkv","MediaStreams":[${(listOf(stream(1, "Audio", """"Codec":"aac","Language":"eng","Channels":2,"IsExternal":false""")) + streams).joinToString(",")}]}"""
        server.on("GET /Items/$id", item(id, name, type, """"RunTimeTicks":${length * 10_000},"MediaSources":[$source]$more"""))
        server.on("POST /Items/$id/PlaybackInfo", """{"MediaSources":[$source],"PlaySessionId":"$name"}""")
    }

    private fun subtitles(id: UUID, index: Int, lines: List<LongRange>) = server.on(
        "GET /Videos/$id/source/Subtitles/$index/0/Stream.srt",
        lines.withIndex().joinToString("\n\n") { (i, l) -> "${i + 1}\n${time(l.first)} --> ${time(l.last)}\nLine $i" },
    )

    private fun time(ms: Long) = String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)

    private fun List<LongRange>.moved(ms: Long) = map { it.first + ms..it.last + ms }.filter { it.first >= 0 }

    @Before fun signIn() {
        app.client.use(Session(server.url, "Home", me, "Me", "k".repeat(32), "server"))
        offer(film, "Spring", streams = listOf(text(film, 2, "eng", "English", external = false), text(film, 3, "ara", "Arabic", external = true), text(film, 4, "fre", "French", external = true)))
        subtitles(film, 2, lines)
        subtitles(film, 3, lines.moved(-4_200))
        subtitles(film, 4, lines)
        server.reply("GET /Audio/$film/stream.wav") { ask -> FakeServer.Reply(200, MadeUpSound.bytes(MadeUpSound.talk(lines, ask.one("starttimeticks")!!.toLong() / 10_000, 121_000))) }
    }

    @After fun close() {
        players.forEach { ViewModelStore().apply { put("player", it) }.clear() }
        aside { app.settings.updatePlayer { it.copy(syncSubtitles = true) } }
        app.client.use(null)
        server.close()
        File(app.cacheDir, "sound").deleteRecursively()
    }

    /** Works on the settings while the main thread goes on, which has things of its own to write there. */
    private fun <T> aside(work: suspend () -> T): T {
        val job = CoroutineScope(Dispatchers.IO).async { work() }
        until("the settings are done") { job.isCompleted }
        return runBlocking { job.await() }
    }

    private fun until(what: String, done: () -> Boolean) {
        repeat(900) {
            if (done()) return
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
        }
        error("Never came to pass: $what; ${players.lastOrNull()?.state?.value?.copy(stream = null)}, asked ${server.asked.map { it.method + " " + it.path }.distinct()}")
    }

    private fun PlayerViewModel.opened() = apply { until("the film opens") { state.value.subtitles.size == 3 } }

    private fun listened() = server.asked.count { it.path.startsWith("/Audio/") }

    @Test fun subtitlesThatComeTooEarlyAreMovedAtOnceAndStaySo() {
        val vm = player().opened()
        assertNull("The sound is in the language of the app", vm.state.value.subtitleKey)
        vm.selectSubtitle("s:3")
        until("the subtitles are in time") { vm.state.value.sync == Sync.MOVED }
        val moved = vm.state.value.subtitleOffsetMs
        assertTrue("$moved", abs(moved - 4_200) < 150)
        assertEquals(1.0, vm.state.value.subtitleStretch, 0.0)
        assertTrue("The viewer is told", vm.state.value.syncNotice)
        until("only for a moment") { !vm.state.value.syncNotice }
        assertEquals("Two parts of the film were enough", 2, listened())

        val again = player().opened()
        until("the same subtitles come back") { again.state.value.subtitleKey == "s:3" && !again.state.value.subtitleLoading }
        assertEquals("with their timing", moved, again.state.value.subtitleOffsetMs)
        until("a while passes") { again.cues.value.isNotEmpty() }
        assertEquals("and nobody listens again", 2, listened())
    }

    @Test fun subtitlesThatFitAreLeftAsTheyAre() {
        val vm = player().opened()
        vm.selectSubtitle("s:4")
        until("they were looked after") { vm.state.value.sync == Sync.RIGHT }
        assertEquals(0, vm.state.value.subtitleOffsetMs)
        assertFalse(vm.state.value.syncNotice)
        // Those inside the file were made for it.
        vm.selectSubtitle("s:2")
        until("the others are shown") { vm.cues.value.isNotEmpty() }
        assertEquals(Sync.NONE, vm.state.value.sync)
    }

    @Test fun switchedOffNothingIsListenedToUntilItIsAskedFor() {
        aside { app.settings.updatePlayer { it.copy(syncSubtitles = false) } }
        val vm = player().opened()
        vm.selectSubtitle("s:3")
        until("they are shown") { vm.cues.value.isNotEmpty() }
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS) }
        assertEquals(0, listened())
        vm.shiftSubtitles(1_000)
        vm.syncSubtitles()
        until("they are in time") { vm.state.value.sync == Sync.MOVED }
        assertTrue(abs(vm.state.value.subtitleOffsetMs - 4_200) < 150)
        vm.resetSubtitleOffset()
        assertEquals(0L to Sync.NONE, vm.state.value.let { it.subtitleOffsetMs to it.sync })
    }

    @Test fun aServerThatSendsNoSoundLeavesTheOtherSubtitlesOfTheFilm() {
        server.reply("GET /Audio/$film/stream.wav") { FakeServer.Reply(500) }
        val vm = player().opened()
        vm.selectSubtitle("s:3")
        until("they are in time") { vm.state.value.sync == Sync.MOVED }
        assertTrue("${vm.state.value.subtitleOffsetMs}", abs(vm.state.value.subtitleOffsetMs - 4_200) < 150)
    }

    @Test fun whatIsChosenByHandIsTheLastWord() {
        val vm = player().opened()
        vm.selectSubtitle("s:3")
        vm.shiftSubtitles(-500)
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS) }
        assertEquals(-500, vm.state.value.subtitleOffsetMs)
        vm.selectSubtitle(null)
        until("it is written down") { aside { app.settings.subtitled(me, film) }?.isNone == true }
        val again = player().opened()
        until("nothing is chosen for them") { again.state.value.title == "Spring" }
        assertNull(again.state.value.subtitleKey)
        again.selectSubtitle("s:3")
        until("they are shown") { again.cues.value.isNotEmpty() }
    }

    @Test fun theIntroOfAnEpisodeIsFoundWhileItPlays() {
        val (series, season) = UUID(0, 8) to UUID(0, 9)
        val episodes = List(2) { UUID(3, it.toLong()) }
        val more = episodes.indices.map { ""","SeriesId":"$series","SeasonId":"$season","IndexNumber":${it + 1}""" }
        episodes.forEachIndexed { i, id ->
            offer(id, "Episode $i", "Episode", more[i])
            val all = MadeUpSound.music(50 + i, 610_000).also { MadeUpSound.music(1, 45_000).copyInto(it, (i + 1) * 30 * MadeUpSound.RATE) }
            server.reply("GET /Audio/$id/stream.wav") { ask -> FakeServer.Reply(200, if (ask.one("starttimeticks") == "0") MadeUpSound.bytes(all) else MadeUpSound.bytes(MadeUpSound.music(70 + i, 430_000))) }
        }
        server.on("GET /Shows/$series/Episodes", list(*episodes.mapIndexed { i, id -> item(id, "Episode $i", "Episode", """"RunTimeTicks":${length * 10_000}${more[i]}""") }.toTypedArray()))
        val vm = player(episodes[0])
        until("the intro is known") { vm.state.value.stream?.segments.orEmpty().isNotEmpty() }
        val intro = vm.state.value.stream!!.segments.single()
        assertEquals(SegmentType.INTRO, intro.type)
        assertTrue("$intro", abs(intro.startMs - 30_000) < 700 && abs(intro.endMs - 75_000) < 700)
    }
}
