package com.medram.aurelplayer

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Query
import com.medram.aurelplayer.core.Shelf
import com.medram.aurelplayer.core.albumsOf
import com.medram.aurelplayer.core.createPlaylist
import com.medram.aurelplayer.core.favoritesOf
import com.medram.aurelplayer.core.mix
import com.medram.aurelplayer.core.playlist
import com.medram.aurelplayer.core.shelf
import com.medram.aurelplayer.core.songsOf
import com.medram.aurelplayer.core.words
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The music of a real Jellyfin server, with the same settings as the core's TogetherServerTest. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MusicServerTest {
    private val address = System.getenv("AUREL_TEST_SERVER").orEmpty()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val scope = CoroutineScope(Dispatchers.Main + Job())

    private fun until(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "Never came to pass: $what. Now ${app.jukebox.now.value?.copy(songs = emptyList())}" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.MILLISECONDS)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> run(what: String, block: suspend () -> T): T {
        val answer = CompletableDeferred<T>()
        scope.launch { runCatching { block() }.fold(answer::complete, answer::completeExceptionally) }
        until(what) { answer.isCompleted }
        return answer.getCompleted()
    }

    @Test fun everySongOfTheLibraryPlays() {
        assumeTrue(address.isNotEmpty())
        val client = app.client
        client.use(run("signed in") { client.login(address, System.getenv("AUREL_TEST_USERS").orEmpty().substringBefore(','), System.getenv("AUREL_TEST_PASSWORD").orEmpty(), "") })
        val library = run("the libraries") { client.libraries() }.single { it.type == "music" }
        fun shelf(shelf: Shelf): List<Item> = run("$shelf") { client.shelf(shelf, Query(library.id)) }.items.also { println("$shelf ${it.map { i -> i.name }}") }
        val songs = shelf(Shelf.SONGS)
        val albums = shelf(Shelf.ALBUMS)
        val artist = shelf(Shelf.ARTISTS).first()
        assertTrue(songs.isNotEmpty() && albums.isNotEmpty())
        assertTrue(songs.all { it.track?.artist != null && it.posterUrl != null && it.track?.albumId in albums.map { a -> a.id } })
        assertEquals(songs.map { it.id }.toSet(), albums.flatMap { run("its songs") { client.songsOf(it) } }.map { it.id }.toSet())
        println("${artist.name}: ${run("albums") { client.albumsOf(artist.id) }.map { "${it.name} ${it.year}" }}, all ${run("songs") { client.songsOf(artist) }.map { it.name }}")
        println("words: " + songs.filter { it.track!!.words }.associate { it.name to run("words") { client.words(it.id) }.take(2) })
        println("mix: ${run("a mix") { client.mix(songs.first().id) }.map { it.name }}")
        val made = run("a playlist") { client.createPlaylist("Evening ${UUID.randomUUID()}", songs.take(2).map { it.id }, music = true) }
        println("playlist $made")
        val list = shelf(Shelf.PLAYLISTS).last { it.name.startsWith("Evening") }
        assertEquals(songs.take(2).map { it.id }, run("what is in it") { client.playlist(list.id) }.map { it.id })

        val box = app.jukebox
        box.play(songs)
        songs.forEachIndexed { i, song ->
            if (i > 0) box.jump(i)
            until("${song.name} is heard") { box.now.value!!.at == i && !box.now.value!!.waiting && box.positionMs > 100 }
            assertTrue(!box.now.value!!.failed)
        }
        run("the server was told") { box.stop()?.join() }
        val most = run("the most played") { client.favoritesOf(artist.id) }
        println("most played: ${most.map { it.name }}")
        assertTrue(most.isNotEmpty())
        scope.cancel()
        client.use(null)
    }
}
