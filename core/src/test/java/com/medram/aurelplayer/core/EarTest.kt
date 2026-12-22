package com.medram.aurelplayer.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.MadeUpSound.bytes
import com.medram.aurelplayer.core.MadeUpSound.music
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EarTest {
    @get:Rule val folder = TemporaryFolder()

    private val server = FakeServer()
    private val client = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")
    private val ear = Ear(client, OkHttpClient())
    private val film = UUID(0, 7)

    @Before fun signIn() = client.use(Session(server.url, "Home", UUID(0, 1), "Me", TOKEN, "server"))

    @After fun close() = server.close()

    /** The header ffmpeg writes when it does not know yet how long the sound will be, with the name of the encoder in it. */
    private fun header(): ByteArray = ByteArrayOutputStream().apply {
        fun int(v: Int) = write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun name(s: String) = write(s.toByteArray())
        name("RIFF"); int(-1); name("WAVE")
        name("fmt "); int(16); write(ByteArray(16))
        name("LIST"); int(5); write(ByteArray(6))
        name("data"); int(-1)
    }.toByteArray()

    private fun hear(fromMs: Long = 0, lengthMs: Long = 60_000): List<Short> = runBlocking {
        val out = ArrayList<Short>()
        ear.listen(film, "source", fromMs, lengthMs) { samples, count -> for (i in 0 until count) out += samples[i] }
        out
    }

    @Test
    fun hearsTheSamplesBehindAnyHeader() {
        val sound = ShortArray(30_001) { (it * 37 % 65_536 - 32_768).toShort() }
        for (head in listOf(header(), ByteArray(0))) {
            server.reply("GET /Audio/$film/stream.wav") { FakeServer.Reply(200, head + bytes(sound)) }
            assertEquals(sound.toList(), hear())
        }
    }

    @Test
    fun hearsNoMoreThanItWants() {
        server.reply("GET /Audio/$film/stream.wav") { FakeServer.Reply(200, header() + bytes(ShortArray(80_000) { 5 })) }
        assertEquals(2 * Sound.RATE, hear(lengthMs = 2_000).size)
    }

    @Test
    fun asksForPlainSoundWithoutAnythingSecretInTheAddress() {
        server.reply("GET /Audio/$film/stream.wav") { FakeServer.Reply(200, bytes(ShortArray(100))) }
        hear(fromMs = 90_000)
        val ask = server.last("/Audio/$film/stream.wav")
        assertEquals("900000000", ask.one("starttimeticks"))
        assertEquals(listOf("pcm_s16le", "1", "8000", "source"), listOf("audiocodec", "audiochannels", "audiosamplerate", "mediasourceid").map(ask::one))
        assertTrue(ask.auth!!.contains(TOKEN))
        assertFalse(ask.query.toString().contains(TOKEN))
        // The server is told to stop, by the name of this one encoding.
        val stop = server.last("/Videos/ActiveEncodings")
        assertEquals("DELETE", stop.method)
        assertEquals(ask.one("playsessionid"), stop.one("playsessionid"))
        assertTrue(stop.auth!!.contains(TOKEN))
        assertFalse(stop.query.toString().contains(TOKEN))
    }

    @Test
    fun aServerThatCannotIsAnErrorAndIsToldToStopAllTheSame() {
        try {
            hear()
            fail("It heard something")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("404"))
        }
        assertEquals("DELETE", server.asked.last().method)
    }

    // ---- Intros and credits

    private val series = UUID(0, 20)
    private val season = UUID(0, 21)
    private val episodes = List(4) { UUID(1, it.toLong()) }
    private val runtime = 10 * 60_000L

    /** An episode of its own sounds with the title music at [introAt] and that of the credits at the end, where it has them. */
    private fun sound(n: Int, introAt: Long?, credits: Boolean): ShortArray = music(100 + n, runtime).also { all ->
        introAt?.let { at -> music(1, 40_000).copyInto(all, (at * Sound.RATE / 1000).toInt()) }
        if (credits) music(2, 50_000).let { it.copyInto(all, all.size - it.size) }
    }

    private fun offer(n: Int, introAt: Long?, credits: Boolean = true) {
        val all = sound(n, introAt, credits)
        server.reply("GET /Audio/${episodes[n]}/stream.wav") { ask ->
            val from = (ask.one("starttimeticks")!!.toLong() / 10_000 * Sound.RATE / 1000).toInt()
            FakeServer.Reply(200, header() + bytes(all, from))
        }
    }

    private fun items(vararg n: Int, minutes: Int = 10) = n.map { i ->
        FakeServer.item(episodes[i], "Episode $i", "Episode", """"SeriesId":"$series","SeasonId":"$season","IndexNumber":${i + 1},"RunTimeTicks":${minutes * 600_000_000L}""")
    }

    private fun list(vararg n: Int, minutes: Int = 10) {
        server.on("GET /Shows/$series/Episodes", FakeServer.list(*items(*n, minutes = minutes).toTypedArray()))
    }

    private fun episode(n: Int, minutes: Long = 10) =
        Item(episodes[n], "Episode $n", ItemKind.EPISODE, runtimeMs = minutes * 60_000, seriesId = series, seasonId = season)

    private val told = mutableListOf<List<Segment>>()

    private fun look(n: Int, wanted: Set<SegmentType> = setOf(SegmentType.INTRO, SegmentType.OUTRO), minutes: Long = 10) =
        runBlocking { Recognizer(client, ear, folder.root).look(episode(n, minutes), wanted, told::add) }

    private fun known(n: Int) = runBlocking { Recognizer(client, ear, folder.root).known(episodes[n]) }

    private fun listened() = server.asked.count { it.path.endsWith("/stream.wav") }

    private fun assertPart(type: SegmentType, from: Long, to: Long, found: List<Segment>) {
        val part = found.first { it.type == type }
        assertTrue("$part, not $from..$to", abs(part.startMs - from) < 700 && abs(part.endMs - to) < 700)
    }

    @Test
    fun whatTwoEpisodesHaveInCommonIsTheirIntroAndTheirCredits() {
        offer(0, 20_000); offer(1, 95_000)
        list(0, 1)
        look(0)
        assertEquals("The intro is told before the credits are looked for", listOf(1, 2), told.map { it.size })
        assertPart(SegmentType.INTRO, 20_000, 60_000, told.last())
        assertPart(SegmentType.OUTRO, runtime - 50_000, runtime, told.last())
        assertEquals("The credits run to the very end", runtime, told.last().last().endMs)
        // The next episode is known by now, and nobody listens again.
        assertPart(SegmentType.INTRO, 95_000, 135_000, known(1))
        val before = listened()
        look(1)
        assertEquals(before, listened())
        assertEquals(known(1), told.last())
    }

    @Test
    fun onlyWhatIsWantedIsLookedFor() {
        offer(0, 20_000); offer(1, 95_000)
        list(0, 1)
        look(0, setOf(SegmentType.OUTRO))
        assertEquals(listOf(SegmentType.OUTRO), known(0).map { it.type })
        assertEquals(2, listened())
        assertTrue(server.asked.filter { it.path.endsWith("/stream.wav") }.all { it.one("starttimeticks") != "0" })
    }

    @Test
    fun anEpisodeWithoutAnIntroIsAskedAboutTwiceAndThenLeftAlone() {
        for (n in 0..3) offer(n, null, credits = false)
        list(0, 1, 2, 3)
        look(1)
        assertEquals(emptyList<List<Segment>>(), told)
        // Its own beginning and end, and those of the two beside it.
        assertEquals(6, listened())
        look(1)
        assertEquals(6, listened())
        assertEquals(emptyList<Segment>(), known(1))
    }

    @Test
    fun whatIsShortOrNoEpisodeIsNotListenedTo() {
        list(0, 1, minutes = 5)
        look(0, minutes = 5)
        runBlocking { Recognizer(client, ear, folder.root).look(Item(film, "Film", ItemKind.MOVIE, runtimeMs = runtime), setOf(SegmentType.INTRO), told::add) }
        assertEquals(0, listened())
    }

    @Test
    fun whatIsKeptStaysSmall() {
        repeat(620) { File(folder.root, "old$it").apply { writeText("x"); setLastModified(1_000L * it) } }
        offer(0, 20_000); offer(1, 95_000)
        list(0, 1)
        look(0)
        assertTrue("${folder.root.list()!!.size}", folder.root.list()!!.size <= 600)
        assertFalse(File(folder.root, "old0").exists())
        assertPart(SegmentType.INTRO, 20_000, 60_000, known(0))
    }

    private companion object {
        const val TOKEN = "a-secret-token"
    }
}
