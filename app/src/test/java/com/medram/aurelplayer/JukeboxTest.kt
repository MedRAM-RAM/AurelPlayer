package com.medram.aurelplayer

import android.os.Looper
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.Track
import com.medram.aurelplayer.player.Jukebox
import com.medram.aurelplayer.player.Repeat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The music player with its real engine and a server of prepared songs. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class JukeboxTest {
    private val server = FakeServer()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private val token = "m".repeat(32)
    private var shown: MediaSession? = null
    private val box by lazy { Jukebox(app, app.client, app.http, scope, { null }) { shown = it } }
    private val songs = List(4) { Item(UUID(5, it.toLong()), "Song $it", ItemKind.SONG, index = it + 1, runtimeMs = 3_000, track = Track("Rima Said", album = "Harbour Lights", gain = -6f)) }

    @Before fun signIn() {
        app.client.use(Session(server.url, "Home", UUID(0, 1), "Ram", token, "server"))
        listOf("", "/Progress", "/Stopped").forEach { server.on("POST /Sessions/Playing$it") }
        songs.forEach { serve(it, wave(3)) }
    }

    @After fun close() {
        box.stop()
        shadowOf(Looper.getMainLooper()).idle()
        server.asked.forEach { ask -> assertFalse(ask.path, token in ask.path || ask.query.values.flatten().any { token in it }) }
        app.client.use(null)
        scope.cancel()
        server.close()
    }

    private fun serve(song: Item, bytes: ByteArray, status: Int = 200) = server.reply("GET /Audio/${song.id}/stream") { FakeServer.Reply(status, bytes, mapOf("Content-Type" to "audio/wav")) }

    /** Silence of that many [seconds] as a WAV file. */
    private fun wave(seconds: Int): ByteArray {
        val size = seconds * 8_000 * 2
        return ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(8_000).putInt(16_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(size).array()
    }

    private fun until(what: String, done: () -> Boolean) {
        repeat(1_500) {
            if (done()) return
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
        }
        error("Never came to pass: $what. Now ${box.now.value} at ${box.positionMs}. Asked ${server.asked.map { it.path }}")
    }

    private fun told(what: String) = server.asked.filter { it.path == "/Sessions/Playing$what" }.map { UUID.fromString(JSONObject(it.body).getString("ItemId")) }
    private fun names() = box.now.value!!.songs.map { it.name.last().digitToInt() }

    @Test fun songsFollowEachOtherAndTheServerHearsOfThem() {
        box.play(songs.take(2), songs[0])
        assertNotNull(shown)
        until("the first song is heard") { told("") == listOf(songs[0].id) }
        until("the second follows by itself") { box.now.value!!.at == 1 && told("").size == 2 }
        until("the end") { !box.now.value!!.on }
        until("both are over for the server too") { told("/Stopped") == listOf(songs[0].id, songs[1].id) }
        assertTrue(server.asked.filter { "/Audio/" in it.path }.all { token in it.auth.orEmpty() })
        // Playing on after the end begins again.
        box.toggle()
        until("the first song again") { box.now.value!!.at == 0 && box.now.value!!.on }
    }

    @Test fun theQueueCanBeChangedWhileItPlays() {
        box.play(songs.take(3), songs[1])
        assertEquals(1, box.now.value!!.at)
        box.add(listOf(songs[3]), end = false)
        assertEquals(listOf(0, 1, 3, 2), names())
        box.move(2, 3)
        box.remove(0)
        assertEquals(listOf(1, 2, 3), names())
        assertEquals("Song 1", box.now.value!!.song.name)
        box.jump(2)
        assertEquals("Song 3", box.now.value!!.song.name)
        repeat(3) { box.remove(0) }
        assertNull(box.now.value)
        assertNull(shown)
    }

    @Test fun mixingKeepsTheSongAndCanBeUndone() {
        box.play(songs, songs[2])
        box.shuffle(true)
        assertEquals("Song 2", box.now.value!!.song.name)
        assertEquals(setOf(0, 1, 2, 3), names().toSet())
        assertTrue(box.now.value!!.shuffled)
        box.shuffle(false)
        assertEquals(listOf(0, 1, 2, 3), names())
        assertEquals(2, box.now.value!!.at)
        assertFalse(box.now.value!!.shuffled)
        box.repeat(Repeat.ALL)
        assertEquals(Repeat.ALL, box.now.value!!.repeat)
    }

    @Test fun aKindOfFileThisDeviceCannotReadIsConverted() {
        serve(songs[0], ByteArray(4_000) { 7 })
        box.play(songs.take(1))
        until("the server is asked to convert it") { server.asked.any { it.path == "/Audio/${songs[0].id}/universal" } }
        assertEquals("aac", server.last("/Audio/${songs[0].id}/universal").one("audiocodec"))
    }

    @Test fun aSongThatIsGoneIsSkipped() {
        serve(songs[0], ByteArray(0), 404)
        box.play(songs.take(2))
        until("the next song is heard") { told("") == listOf(songs[1].id) }
        assertFalse(box.now.value!!.failed)
    }

    @Test fun withoutAnySongItSaysSo() {
        songs.take(2).forEach { serve(it, ByteArray(0), 404) }
        box.play(songs.take(2))
        until("it gives up") { box.now.value!!.failed }
        assertFalse(box.now.value!!.on)
        // Long, so that it cannot be over before the server has heard of it.
        serve(songs[1], wave(30))
        box.toggle()
        until("it plays once the server has it again") { box.now.value!!.on && told("") == listOf(songs[1].id) }
        assertFalse(box.now.value!!.failed)
    }

    @Test fun theSleepTimerEndsTheMusic() {
        box.play(songs)
        box.repeat(Repeat.ALL)
        box.sleep(8_000)
        assertNotNull(box.now.value!!.sleepAt)
        until("silence") { !box.now.value!!.on }
        assertNull(box.now.value!!.sleepAt)
        box.sleep(0)
        box.play()
        val at = box.now.value!!.at
        until("it stops with the song") { !box.now.value!!.on }
        assertTrue(box.now.value!!.at in at..at + 1)
        assertNull(box.now.value!!.sleepAt)
    }
}
