package com.medram.aurelplayer

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Ability
import com.medram.aurelplayer.core.Device
import com.medram.aurelplayer.core.DeviceKind
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.NowPlaying
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.cast.Beam
import com.medram.aurelplayer.core.cast.CannotShow
import com.medram.aurelplayer.core.cast.Casting
import com.medram.aurelplayer.core.cast.Reel
import com.medram.aurelplayer.core.cast.Screen
import com.medram.aurelplayer.core.cast.Screens
import com.medram.aurelplayer.core.cast.Stage
import com.medram.aurelplayer.core.cast.Told
import com.medram.aurelplayer.core.cast.Tongue
import com.medram.aurelplayer.ui.Route
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Steering another device, and doing what another one asks. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ElsewhereTest {
    private val server = FakeServer()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val client = JellyfinClient(app, "Aurel Player", "test")
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private val shown = MutableStateFlow(true)
    private val user = UUID(0, 1)
    private val film = Item(UUID(0, 2), "Spring", ItemKind.MOVIE, runtimeMs = 6_000_000)
    private val tv = Device("tv", "Living room", "Aurel Player", DeviceKind.TV, "Ram", setOf(Ability.VOLUME))

    @Before fun signIn() {
        client.use(Session(server.url, "Home", user, "Ram", "secret", "server"))
        app.client.use(client.session)
        server.on("POST /Sessions/tv/Playing").on("POST /Sessions/tv/Command")
        listOf("Pause", "Unpause", "Seek", "Stop").forEach { server.on("POST /Sessions/tv/Playing/$it") }
    }

    @After fun close() {
        scope.cancel()
        app.client.use(null)
        server.close()
    }

    private fun session(playing: String = "") = """[{"Id":"tv","DeviceId":"other","DeviceName":"Living room","Client":"Aurel Player","UserId":"$user","UserName":"Ram","LastActivityDate":"2026-12-22T10:00:00Z",
        "LastPlaybackCheckIn":"2026-12-22T10:00:00Z","IsActive":true,"SupportsMediaControl":true,"SupportsRemoteControl":true,"HasCustomDeviceName":false,"PlayableMediaTypes":["Video"],"SupportedCommands":["SetVolume"]$playing}]"""

    private fun plays(paused: Boolean) = ""","PlayState":{"PositionTicks":600000000,"CanSeek":true,"IsPaused":$paused,"IsMuted":false,"VolumeLevel":40,"RepeatMode":"RepeatNone","PlaybackOrder":"Default"},
        "NowPlayingItem":{"Id":"${film.id}","Name":"Spring","Type":"Movie","MediaType":"Video","RunTimeTicks":60000000000}"""

    /** Lets time go by in steps, with room for the server's threads to answer, until [done]. */
    private fun until(what: String, stepMs: Long = 100, limitMs: Long = 40_000, done: () -> Boolean) {
        var gone = 0L
        while (!done()) {
            check(gone <= limitMs) { "Never came to pass: $what" }
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idleFor(stepMs, TimeUnit.MILLISECONDS)
            gone += stepMs
        }
    }

    private fun elsewhere(television: Boolean = false) = Elsewhere(client, shown, scope, television).also { it.start() }

    @Test fun aFilmGoesOnBetweenTwoAnswers() {
        val seen = Seen(tv.copy(playing = NowPlaying(film, 60_000, paused = false)), Contact.HERE, at = 1_000)
        assertEquals(64_000, seen.positionMs(now = 5_000))
        assertEquals("never past its end", 6_000_000, seen.positionMs(now = 50_000_000))
        val paused = seen.after(Order.Pause, now = 5_000)
        assertEquals(64_000, paused.positionMs(now = 90_000))
        assertEquals(10_000, paused.after(Order.Seek(10_000), now = 90_000).positionMs(now = 95_000))
        assertTrue(seen.after(Order.Mute(null), 5_000).device.playing!!.muted)
        assertNull(seen.after(Order.Stop, 5_000).device.playing)
    }

    @Test fun aPhoneFindsWhatTheTelevisionPlaysAndLetsGoOfIt() {
        server.on("GET /Sessions", session(plays(paused = true)))
        val far = elsewhere()
        until("the television is found") { far.seen.value?.device?.playing != null }
        assertEquals("Spring", far.seen.value!!.device.playing!!.item.name)
        assertEquals(60_000, far.seen.value!!.positionMs())
        far.leave()
        shown.value = false
        until("the app has gone") { !shown.value }
        shown.value = true
        // Hidden once, the same film is not offered again.
        val asked = server.asked.size
        until("it was looked for again") { server.asked.size > asked + 1 }
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        assertNull(far.seen.value)
    }

    @Test fun aTelevisionDoesNotLookForOthers() {
        server.on("GET /Sessions", session(plays(paused = true)))
        val far = elsewhere(television = true)
        shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)
        Thread.sleep(100)
        assertNull(far.seen.value)
        assertTrue(server.asked.isEmpty())
    }

    @Test fun ordersShowAtOnceAndArriveInTurn() {
        server.on("GET /Sessions", session(plays(paused = true)))
        val far = elsewhere(television = true)
        far.follow(tv)
        until("the television told what it plays") { far.seen.value?.device?.playing != null }
        far.send(Order.Resume)
        assertFalse(far.seen.value!!.device.playing!!.paused)
        far.step(up = true)
        far.step(up = true)
        assertEquals(50, far.seen.value!!.device.playing!!.volume)
        far.send(Order.Pause)
        until("everything was sent") { server.asked.count { it.method == "POST" } == 4 }
        assertEquals(listOf("Unpause", "Command", "Command", "Pause"), server.asked.filter { it.method == "POST" }.map { it.path.substringAfterLast('/') })
        assertFalse(far.refused.value)
    }

    @Test fun aRefusedOrderIsTakenBack() {
        server.on("GET /Sessions", session(plays(paused = true)))
        val far = elsewhere(television = true)
        far.follow(tv)
        until("the television told what it plays") { far.seen.value?.device?.playing != null }
        far.send(Order.Next)
        until("the server refused") { far.refused.value }
        far.send(Order.Resume)
        until("the next one went well") { !far.refused.value }
    }

    @Test fun aTitleOpensThereBeforeTheDeviceSaysSo() {
        server.on("GET /Sessions", session())
        val far = elsewhere(television = true)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { far.play(tv, film, Order.Play(listOf(film.id), positionMs = 5_000)) }
        until("it was asked for") { far.seen.value != null }
        assertEquals("50000000", server.last("/Sessions/tv/Playing").one("startpositionticks"))
        assertEquals(Contact.WAITING, far.seen.value!!.contact)
        // The device still tells that it plays nothing; the film stays on the strip meanwhile.
        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
        assertNotNull(far.seen.value!!.device.playing)
        server.on("GET /Sessions", session(plays(paused = false)))
        until("the device plays it") { far.seen.value?.contact == Contact.HERE }
        assertEquals("Spring", far.seen.value!!.device.playing!!.item.name)
        // Once it has long stopped, the strip goes.
        server.on("GET /Sessions", session())
        until("the strip is gone", limitMs = 60_000) { far.seen.value == null }
    }

    /** A screen without the app that does whatever it is told. */
    private inner class Obedient : Beam {
        var told = Told(Stage.WAITING)
        val sent = mutableListOf<Reel>()
        var closed = false
        var refuses = false
        override suspend fun load(reel: Reel) { sent += reel; told = Told(if (refuses) Stage.FAILED else Stage.PLAYING, reel.startMs, 50) }
        override suspend fun told() = told
        override suspend fun play() { told = told.copy(stage = Stage.PLAYING) }
        override suspend fun pause() { told = told.copy(stage = Stage.PAUSED) }
        override suspend fun stop() { told = told.copy(stage = Stage.GONE) }
        override suspend fun seek(positionMs: Long) { told = told.copy(positionMs = positionMs) }
        override suspend fun volume(percent: Int) { told = told.copy(volume = percent) }
        override suspend fun mute(on: Boolean) { told = told.copy(muted = on) }
        override suspend fun lines(index: Int?) = true
        override fun close() { closed = true }
    }

    private val beam = Obedient()
    private val salon = Screen("cast:1", "Salon", Tongue.CAST, "127.0.0.1", 8009, "Chromecast")
    private val screens = Screens(app, client.networks).apply { learn(salon) }
    private val casting = Casting(client, client.networks, scope, { PlayerSettings() }, { Picks() }) { beam }

    private fun library() {
        server.on("GET /Sessions", "[]").on("GET /Items/${film.id}", FakeServer.item(film.id, "Spring", more = "\"RunTimeTicks\":60000000000"))
        listOf("", "/Progress", "/Stopped").forEach { server.on("POST /Sessions/Playing$it") }
        server.on(
            "POST /Items/${film.id}/PlaybackInfo",
            """{"MediaSources":[{"Id":"a","Protocol":"File","Type":"Default","Container":"mp4","IsRemote":false,"ReadAtNativeFramerate":false,"IgnoreDts":false,"IgnoreIndex":false,"GenPtsInput":false,"SupportsTranscoding":true,
            "SupportsDirectStream":true,"SupportsDirectPlay":true,"IsInfiniteStream":false,"RequiresOpening":false,"RequiresClosing":false,"RequiresLooping":false,"SupportsProbing":true,"HasSegments":false,
            "UseMostCompatibleTranscodingProfile":false,"TranscodingSubProtocol":"hls","TranscodingUrl":"/videos/x/master.m3u8?a=b","MediaStreams":[]}],"PlaySessionId":"s"}""",
        )
    }

    @Test fun changingTargetsStopsAndClosesThePreviousScreenBeforeConnecting() {
        library()
        server.on("GET /Sessions", session())
        val far = Elsewhere(client, shown, scope, false, screens, casting).also { it.start() }
        val change = scope.async {
            far.play(salon.device, film, Order.Play(listOf(film.id)))
            far.connect(tv)
        }
        until("switched") { change.isCompleted }
        change.getCompleted()
        assertEquals(Stage.GONE, beam.told.stage)
        assertTrue(beam.closed)
        assertNull(casting.now.value)
        assertEquals(tv, far.target.value)
        far.disconnect()
        assertNull(far.target.value)
    }

    @Test fun theRemoteKeepsTimingAndOnlyWritesToTheFocusedField() {
        val order = Order.Play(listOf(film.id), positionMs = 2915000L, picks = Picks("a", 1, 3,
            com.medram.aurelplayer.core.CaptionClock(500, 1.02)))
        assertEquals(order, RemoteWire.decode(RemoteWire.encode(order)))
        val link = TvLink(client, scope, true)
        val key = UUID.randomUUID().toString()
        fun send(type: String, id: String) = link.receive(org.json.JSONObject().put("key", key).put("type", type)
            .put("id", id).put("reply", "tv").put("text", "مرحبا").toString())
        var text = ""
        link.focus("one") { text = it }
        send("write", "one")
        assertEquals("", text)
        send("claim", "")
        send("write", "one")
        assertEquals("مرحبا", text)
        link.focus("two") { text = "wrong" }
        send("write", "one")
        send("release", "")
        send("write", "two")
        assertEquals("مرحبا", text)
    }

    @Test fun aScreenCanBeSelectedBeforeAnythingPlays() {
        val far = Elsewhere(client, shown, scope, false, screens, casting).also { it.start() }
        val selected = scope.async(start = CoroutineStart.UNDISPATCHED) { far.connect(salon.device) }
        until("screen checked") { selected.isCompleted }
        selected.getCompleted()
        assertEquals(salon.id, far.target.value?.id)
        assertTrue(beam.sent.isEmpty())
        far.disconnect()
        assertNull(far.target.value)
    }

    @Test fun aChromecastIsSteeredLikeAnyOtherDevice() {
        library()
        val far = Elsewhere(client, shown, scope, false, screens, casting).also { it.start() }
        val opened = scope.async(start = CoroutineStart.UNDISPATCHED) { far.play(salon.device, film, Order.Play(listOf(film.id), positionMs = 5_000)) }
        until("it is on its way") { far.seen.value != null }
        assertEquals(Contact.WAITING, far.seen.value!!.contact)
        until("it opened") { opened.isCompleted }
        until("it plays") { far.seen.value!!.contact == Contact.HERE && !far.seen.value!!.device.playing!!.paused }
        assertTrue(beam.sent.single().url, beam.sent.single().url.startsWith("${server.url}/Videos/${film.id}/stream.mp4?"))
        far.send(Order.Pause)
        until("it rests") { beam.told.stage == Stage.PAUSED }
        far.step(up = true)
        until("it is louder") { beam.told.volume == 55 }
        // Only the strip goes when it is hidden, and does not come back for the same film.
        far.leave()
        shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.SECONDS)
        assertNull(far.seen.value)
        assertFalse(beam.closed)
        far.follow(salon.id, salon.name)
        until("its page knows it") { far.seen.value?.device?.playing?.item?.name == "Spring" }
        far.send(Order.Stop)
        until("it was let go") { beam.closed && casting.now.value == null }
        assertTrue(server.asked.any { it.path == "/Sessions/Playing/Stopped" })
    }

    @Test fun aScreenThatCannotSaysSo() {
        library()
        beam.refuses = true
        val far = Elsewhere(client, shown, scope, true, screens, casting).also { it.start() }
        val opened = scope.async(start = CoroutineStart.UNDISPATCHED) { runCatching { far.play(salon.device, film, Order.Play(listOf(film.id))) } }
        until("it gave up") { opened.isCompleted }
        assertTrue(opened.getCompleted().exceptionOrNull() is CannotShow)
        assertEquals("sent as it is, then made for it", 2, beam.sent.size)
        assertNull(far.seen.value)
    }

    @Test fun theNoteLivesAsLongAsTheFilm() {
        val service = Robolectric.buildService(CastService::class.java).create().startCommand(0, 1)
        assertTrue("nothing plays", shadowOf(service.get()).isStoppedBySelf)
        service.destroy()
    }

    private fun follow(order: Order) {
        val done = scope.async(start = CoroutineStart.UNDISPATCHED) { app.receiver.follow(order) }
        until("followed $order") { done.isCompleted }
        done.getCompletionExceptionOrNull()?.let { throw it }
    }

    @Test fun anotherDeviceOpensATitleHere() {
        server.on("GET /Items/${film.id}", FakeServer.item(film.id, "Spring"))
        val home = Robolectric.buildActivity(Activity::class.java).create()
        app.receiver.onActivityStarted(home.get())
        follow(Order.Play(listOf(film.id), positionMs = 7_000))
        val intent = shadowOf(home.get()).nextStartedActivity
        assertEquals(PlayerActivity::class.java.name, intent.component!!.className)
        assertEquals(film.id.toString(), intent.getStringExtra(PlayerActivity.EXTRA_ID))
        assertEquals(7_000, intent.getLongExtra("start", -1))
        app.receiver.onActivityStopped(home.get())
    }

    @Test fun aSeriesGoesOnWithTheEpisodeItIsAt() {
        val series = UUID(3, 1)
        val episodes = (1..3).map { UUID(4, it.toLong()) }
        server.on("GET /Items/$series", FakeServer.item(series, "Dailydweebs", "Series"))
        server.on("GET /Shows/$series/Episodes", FakeServer.list(*episodes.mapIndexed { i, id ->
            FakeServer.item(id, "Part ${i + 1}", "Episode", """"SeriesId":"$series","UserData":{"PlaybackPositionTicks":0,"PlayCount":0,"IsFavorite":false,"Played":${i == 0},"Key":"k","ItemId":"$id"}""")
        }.toTypedArray()))
        val home = Robolectric.buildActivity(Activity::class.java).create()
        app.receiver.onActivityStarted(home.get())
        follow(Order.Play(listOf(series)))
        val intent = shadowOf(home.get()).nextStartedActivity
        assertEquals(episodes[1].toString(), intent.getStringExtra(PlayerActivity.EXTRA_ID))
        assertEquals(episodes.drop(1).map { it.toString() }, intent.getStringArrayExtra("queue")!!.toList())
        app.receiver.onActivityStopped(home.get())
    }

    @Test fun anotherDeviceTurnsThePagesAndTheSound() {
        val page = scope.async(start = CoroutineStart.UNDISPATCHED) { app.receiver.pages.first() }
        follow(Order.Text("ربيع"))
        until("the search page is asked for") { page.isCompleted }
        assertEquals("ربيع", app.receiver.typed.value)
        assertEquals(Route.Search, page.getCompleted())
        app.receiver.typed.value = null
        val sound = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        follow(Order.Volume(100))
        assertEquals(sound.getStreamMaxVolume(AudioManager.STREAM_MUSIC), sound.getStreamVolume(AudioManager.STREAM_MUSIC))
        follow(Order.Volume(0))
        assertEquals(0, sound.getStreamVolume(AudioManager.STREAM_MUSIC))
    }
}
