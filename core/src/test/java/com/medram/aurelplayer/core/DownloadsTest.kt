package com.medram.aurelplayer.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer.Reply
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Titles brought to the device, and what is left of the app without the server. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DownloadsTest {
    private val server = FakeServer()
    private val user = UUID(0, 1)
    private val film = UUID(0, 2)
    private val other = UUID(0, 3)
    private val series = UUID(0, 9)
    private val season = UUID(0, 10)
    private val client = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")
    private val http = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build()
    private val file = ByteArray(3_000_000) { (it * 31 + it / 977).toByte() }
    private val settings = PlayerSettings()

    @Before fun signIn() = client.use(Session(server.url, "Home", user, "Ram", "secret", "server"))

    @After fun close() = server.close()

    private fun <T> ask(block: suspend JellyfinClient.() -> T): T = runBlocking { withTimeout(20_000) { client.block() } }

    private fun transfer(allowed: () -> Boolean = { true }, spare: Long = 0) = Transfer(client, http, allowed, spare) { }

    private fun n(id: UUID) = id.toString().replace("-", "")

    private fun stream(index: Int, type: String, more: String) =
        """{"Index":$index,"Type":"$type","IsDefault":false,"IsForced":false,"IsExternal":false,"IsInterlaced":false,"IsTextSubtitleStream":false,"SupportsExternalStream":true,"IsHearingImpaired":false,"VideoRange":"Unknown","VideoRangeType":"Unknown","AudioSpatialFormat":"None","IsOriginal":false,$more}"""

    private fun files(id: UUID, size: Int = file.size) = """"RunTimeTicks":60000000000,"MediaSources":[{"Id":"${n(id)}","Protocol":"File","Type":"Default","Name":"1080p","Container":"mkv","Size":$size,
        "IsRemote":false,"ReadAtNativeFramerate":false,"IgnoreDts":false,"IgnoreIndex":false,"GenPtsInput":false,"SupportsTranscoding":true,"SupportsDirectStream":true,"SupportsDirectPlay":true,
        "IsInfiniteStream":false,"RequiresOpening":false,"RequiresClosing":false,"RequiresLooping":false,"SupportsProbing":true,"HasSegments":true,"UseMostCompatibleTranscodingProfile":false,"TranscodingSubProtocol":"http",
        "MediaStreams":[${stream(0, "Video", """"Codec":"h264","Width":1920,"Height":1080""")},${stream(1, "Audio", """"Codec":"aac","Language":"eng"""")},
        ${stream(2, "Subtitle", """"Codec":"subrip","Language":"ara","DisplayTitle":"Arabic"""")},${stream(3, "Subtitle", """"Codec":"pgssub","Language":"eng"""")}]}],
        "Trickplay":{"${n(id)}":{"320":{"Width":320,"Height":180,"TileWidth":10,"TileHeight":10,"ThumbnailCount":150,"Interval":10000,"Bandwidth":1000}}}"""

    private fun data(id: UUID, position: Long = 0, played: Boolean = false, at: String? = null) =
        """{"PlaybackPositionTicks":${position * 10_000},"PlayCount":0,"IsFavorite":false,"Played":$played,"Key":"$id","ItemId":"$id"${at?.let { ""","LastPlayedDate":"$it"""" }.orEmpty()}}"""

    /** A film the server has with all that belongs to it. */
    private fun offer(id: UUID = film, name: String = "Spring", more: String = "") {
        val dto = FakeServer.item(id, name, if (more.isEmpty()) "Movie" else "Episode", """"ImageTags":{"Primary":"p"},"BackdropImageTags":["b"],${files(id)},"UserData":${data(id, 60_000)}${if (more.isEmpty()) "" else ",$more"}""")
        offered += dto
        server.on("GET /Items", FakeServer.list(*offered.toTypedArray())).on("GET /Items/$id", dto).on("GET /UserItems/$id/UserData", data(id, 60_000))
        serve(id)
        server.reply("GET /Items/$id/Images/Primary") { Reply(200, "poster".toByteArray()) }.reply("GET /Items/$id/Images/Backdrop") { Reply(200, "backdrop".toByteArray()) }
        server.reply("GET /Videos/$id/${n(id)}/Subtitles/2/0/Stream.srt") { Reply(200, "1\n00:00:01,000 --> 00:00:02,000\nHello\n".toByteArray()) }
        repeat(2) { tile -> server.reply("GET /Videos/$id/Trickplay/320/$tile.jpg") { Reply(200, "tile $tile".toByteArray()) } }
        server.on("GET /MediaSegments/$id", """{"Items":[{"Id":"${UUID(5, 5)}","ItemId":"$id","Type":"Intro","StartTicks":0,"EndTicks":900000000}],"TotalRecordCount":1,"StartIndex":0}""")
    }

    private val offered = ArrayList<String>()

    private val parts = (1..4).map { UUID(1, it.toLong()) }

    /** A series of four parts the server has. */
    private fun offerSeries() {
        parts.forEachIndexed { i, id ->
            offer(id, "Part ${i + 1}", """"SeriesId":"$series","SeriesName":"Harbour","SeasonId":"$season","SeasonName":"Season 1","IndexNumber":${i + 1},"ParentIndexNumber":1""")
        }
        server.on("GET /Items/$series", FakeServer.item(series, "Harbour", "Series", """"Overview":"By the sea""""))
    }

    /** Serves the file the way the server does, with parts and the date it was changed. */
    private fun serve(id: UUID, bytes: ByteArray = file, date: String = "Tue, 01 Dec 2026 10:00:00 GMT") = server.reply("GET /Items/${n(id)}/Download") { ask ->
        val from = ask.headers["range"]?.takeIf { ask.headers["if-range"].let { it == null || it == date } }?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
        if (from == null) Reply(200, bytes, mapOf("Last-Modified" to date))
        else Reply(206, bytes.copyOfRange(from, bytes.size), mapOf("Last-Modified" to date, "Content-Range" to "bytes $from-${bytes.size - 1}/${bytes.size}"))
    }

    private val list get() = client.downloads.list.value

    @Test fun aTitleComesWithAllThatBelongsToIt() {
        offer()
        ask { keep(listOf(film)) }
        assertEquals(listOf(Step.WAITING to file.size.toLong()), list.map { it.step to it.bytes })
        assertEquals(Transfer.End.DONE, ask { transfer().run() })
        val kept = list.single()
        assertEquals(Step.READY, kept.step)
        assertEquals(1f, kept.progress)
        assertEquals(60_000L, kept.item.positionMs)
        assertEquals("backdrop", File(kept.item.backdropUrl!!.removePrefix("file://")).readText())
        assertEquals("poster", File(kept.item.posterUrl!!.removePrefix("file://")).readText())
        assertNull(client.downloads.active.value)

        val s = ask { stream(film, settings, forceTranscode = false) }
        assertTrue(s.local)
        assertEquals(PlayMethod.DIRECT_PLAY, s.method)
        assertArrayEquals(file, File(s.url.removePrefix("file://")).readBytes())
        assertEquals(listOf(true, false), s.subtitles.map { it.deliveryUrl != null })
        assertTrue(File(s.subtitles[0].deliveryUrl!!.removePrefix("file://")).readText().contains("Hello"))
        assertEquals(listOf(Segment(SegmentType.INTRO, 0, 90_000)), s.segments)
        assertEquals("tile 1", File(ask { preview(s, 1) }!!.removePrefix("file://")).readText())
        assertFalse(server.asked.any { it.path.endsWith("/PlaybackInfo") })
        // Another version, or one the server has to convert, is not the kept file.
        assertNull(ask { keptStream(film, Picks(version = "other")) })
    }

    @Test fun whatBrokeOffGoesOnWhereItWas() {
        offer()
        var first = true
        server.reply("GET /Items/${n(film)}/Download") { ask ->
            if (first) Reply(200, file.copyOf(2_000_000), mapOf("Last-Modified" to "Tue, 01 Dec 2026 10:00:00 GMT"), promised = file.size.toLong()).also { first = false }
            else serve(film).let { Reply(503) }
        }
        ask { keep(listOf(film)) }
        assertEquals(Transfer.End.DONE, ask { transfer().run() })
        val asked = server.asked.filter { it.path.endsWith("/Download") }
        assertNull(asked.first().headers["range"])
        // The last of what came is brought again.
        val from = asked.last().headers.getValue("range").removePrefix("bytes=").removeSuffix("-").toInt()
        assertTrue("$from", from in 1..2_000_000 - 1024 * 1024)
        assertEquals("Tue, 01 Dec 2026 10:00:00 GMT", asked.last().headers["if-range"])
        assertArrayEquals(file, File(ask { stream(film, settings, false) }.url.removePrefix("file://")).readBytes())
    }

    @Test fun aFileThatChangedStartsAfresh() {
        offer()
        var first = true
        val fresh = file.reversedArray().copyOf(2_500_000)
        server.reply("GET /Items/${n(film)}/Download") {
            if (first) Reply(200, file.copyOf(2_000_000), mapOf("Last-Modified" to "Tue, 01 Dec 2026 10:00:00 GMT"), promised = file.size.toLong()).also { first = false }
            else { serve(film, fresh, "Wed, 02 Dec 2026 10:00:00 GMT"); Reply(503) }
        }
        ask { keep(listOf(film)) }
        assertEquals(Transfer.End.DONE, ask { transfer().run() })
        assertArrayEquals(fresh, File(ask { stream(film, settings, false) }.url.removePrefix("file://")).readBytes())
        assertEquals(fresh.size.toLong(), list.single().bytes)
    }

    @Test fun oneThatCannotComeDoesNotHoldUpTheOthers() {
        offer()
        offer(other, "Winter")
        ask { keep(listOf(film, other)) }
        server.reply("GET /Items/${n(film)}/Download") { Reply(403) }
        assertEquals(Transfer.End.DONE, ask { transfer().run() })
        assertEquals(listOf(Step.FAILED to Trouble.REFUSED, Step.READY to null), list.map { it.step to it.trouble })
        server.reply("GET /Items/${n(film)}/Download") { Reply(500) }
        ask { downloads.resume(listOf(film)); transfer().run() }
        assertEquals(Trouble.SERVER, list.first().trouble)
        serve(film)
        ask { downloads.resume(listOf(film)); transfer().run() }
        assertEquals(listOf(Step.READY, Step.READY), list.map { it.step })
    }

    @Test fun aFullDeviceAndAnUnwantedNetworkStopIt() {
        offer()
        ask { keep(listOf(film)) }
        assertEquals(Transfer.End.LATER, ask { transfer(allowed = { false }).run() })
        assertEquals(Step.WAITING, list.single().step)
        assertEquals(Transfer.End.DONE, ask { transfer(spare = Long.MAX_VALUE / 2).run() })
        assertEquals(Trouble.SPACE, list.single().trouble)
        assertFalse(server.asked.any { it.path.endsWith("/Download") })
    }

    @Test fun aServerThatIsGoneIsWaitedFor() {
        offer()
        ask { keep(listOf(film)) }
        server.close()
        assertEquals(Transfer.End.LATER, ask { transfer().run() })
        assertEquals(Step.WAITING, list.single().step)
    }

    @Test fun takingATitleAwayStopsItAtOnce() {
        offer()
        ask { keep(listOf(film)) }
        // The server stops in the middle and does not close the connection.
        server.reply("GET /Items/${n(film)}/Download") { Reply(200, file.copyOf(1_500_000), promised = file.size.toLong()).also { Thread.sleep(200) } }
        runBlocking {
            withTimeout(10_000) {
                val run = async(Dispatchers.IO) { transfer().run() }
                client.downloads.active.first { it != null }
                client.downloads.remove(listOf(film))
                assertEquals(Transfer.End.DONE, run.await())
            }
        }
        assertTrue(list.isEmpty())
        val root = Places.roots(ApplicationProvider.getApplicationContext()).first()
        assertFalse(File(root, "$film").exists())
    }

    @Test fun whatIsKeptIsThereAgainAfterAStart() {
        offer()
        offer(other, "Winter")
        ask { keep(listOf(film, other)); downloads.pause(listOf(other)); transfer().run() }
        val again = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")
        again.use(client.session)
        runBlocking { again.downloads.open(user) }
        assertEquals(listOf("Spring" to Step.READY, "Winter" to Step.PAUSED), again.downloads.list.value.map { it.item.name to it.step })
        // Another user does not see them, but learns that they take space.
        runBlocking {
            again.downloads.open(UUID(0, 77))
            assertTrue(again.downloads.list.value.isEmpty())
            assertTrue(again.downloads.others() > file.size)
            again.downloads.removeOthers()
            again.downloads.open(user)
        }
        assertTrue(again.downloads.list.value.isEmpty())
    }

    @Test fun withoutTheServerTheDeviceAnswers() {
        offerSeries()
        ask { keep(parts - parts[2]); transfer().run() }
        server.close()
        ask {
            assertEquals("Part 1", item(parts[0]).name)
            assertEquals("By the sea", item(series).overview)
            assertEquals(3, item(series).unplayedCount)
            assertEquals(listOf("Season 1"), seasons(series).map { it.name })
            assertEquals(listOf(1, 2, 4), episodes(series, season).map { it.index })
            assertEquals(parts[1], nextEpisode(item(parts[0]))?.id)
            // The third one is not here, and skipping it would give it away.
            assertNull(runCatching { nextEpisode(item(parts[1])) }.getOrNull())
            assertEquals(parts[0], nextIn(series)?.id)
        }
        // Watching is noted here.
        val s = ask { stream(parts[0], settings, false) }
        ask { reportStart(s, 60_000); reportStop(s, 3_000_000) }
        assertEquals(3_000_000L, ask { item(parts[0]) }.positionMs)
        ask { reportStop(s, 5_900_000) }
        assertTrue(ask { item(parts[0]) }.played)
        assertEquals(parts[1], ask { nextIn(series) }?.id)
    }

    @Test fun whatIsHereMakesAHomePage() {
        offer()
        offerSeries()
        ask { keep(listOf(film) + parts); transfer().run() }
        server.close()
        ask {
            assertEquals("A series stands for its parts", listOf("Harbour", "Spring"), keptTitles().map { it.name }.sorted())
            parts.forEach { setPlayed(it, false) }
            assertEquals(listOf("Spring"), keptBegun().map { it.name })
            setPlayed(parts[0], true)
            assertTrue(item(parts[0]).played)
            assertEquals(listOf("Spring", "Part 2"), keptBegun().map { it.name })
            (parts + film).forEach { setPlayed(it, true) }
            assertTrue(keptBegun().isEmpty())
        }
        // What is not here cannot be marked without the server.
        assertTrue(runCatching { ask { setPlayed(other, true) } }.isFailure)
    }

    @Test fun theLaterOfTwoPlacesCounts() {
        offer()
        ask { keep(listOf(film)); transfer().run(); downloads.watched(film, 1_800_000) }
        server.on("POST /UserItems/$film/UserData", data(film))
        ask { settle() }
        val said = server.last("/UserItems/$film/UserData").body
        assertTrue(said, said.contains("18000000000"))
        // Told once, it is the server's turn: the film went on in the living room.
        server.on("GET /Items", FakeServer.list(FakeServer.item(film, "Spring", more = """"UserData":${data(film, 2_400_000)}""")))
        ask { settle() }
        assertEquals(2_400_000L, list.single().item.positionMs)
        assertEquals(1, server.asked.count { it.method == "POST" && it.path == "/UserItems/$film/UserData" })
        // What was seen elsewhere after it was seen here stays.
        ask { downloads.watched(film, 600_000) }
        server.on("GET /UserItems/$film/UserData", data(film, 3_000_000, at = Instant.now().plusSeconds(3600).toString()))
        ask { settle() }
        assertEquals(3_000_000L, list.single().item.positionMs)
        assertEquals(1, server.asked.count { it.method == "POST" && it.path == "/UserItems/$film/UserData" })
    }

    @Test fun whatWasWatchedOutlivesItsFile() {
        offer()
        offer(other, "Autumn")
        ask { keep(listOf(film, other)); transfer().run() }
        server.close()
        client.downloads.tidy = true
        val s = ask { stream(film, settings, false) }
        ask { reportStop(s, 1_800_000) }
        assertEquals("Not seen to its end yet", 2, list.size)
        ask { reportStop(s, 5_900_000) }
        assertEquals(listOf(other), list.map { it.item.id })
        ask { downloads.watched(other, 1_200_000); downloads.remove(listOf(other)) }
        assertTrue(list.isEmpty())

        // Back home, on a server with the same titles.
        FakeServer().use { home ->
            val again = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")
            again.use(Session(home.url, "Home", user, "Ram", "secret", "server"))
            home.on("GET /UserItems/$film/UserData", data(film)).on("POST /UserItems/$film/UserData", data(film))
            runBlocking { again.settle() }
            val said = home.last("/UserItems/$film/UserData").body
            assertTrue(said, said.contains("\"Played\":true"))
            // The other one is not on the server any more, and nothing is said twice.
            assertEquals(1, home.asked.count { it.path == "/UserItems/$other/UserData" })
            home.asked.clear()
            runBlocking { again.settle() }
            assertTrue(home.asked.toString(), home.asked.isEmpty())
        }
    }

    @Test fun placesFollowTheServersRules() {
        assertEquals(0L to false, Downloads.place(60_000, 6_000_000))
        assertEquals(600_000L to false, Downloads.place(600_000, 6_000_000))
        assertEquals(0L to true, Downloads.place(5_700_000, 6_000_000))
        assertEquals(600_000L to false, Downloads.place(600_000, null))
    }
}
