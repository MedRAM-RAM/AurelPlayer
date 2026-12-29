package com.medram.aurelplayer

import androidx.compose.ui.test.onNodeWithContentDescription
import android.os.Looper
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.Transfer
import com.medram.aurelplayer.core.keep
import com.medram.aurelplayer.ui.screens.HERE
import com.medram.aurelplayer.ui.screens.ScreenCache
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the app shows of the titles on this device once the server they came from is gone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineTest : LookTest(Look.STAGE) {
    private val app get() = ApplicationProvider.getApplicationContext<AurelApp>()
    private val server = FakeServer()
    private val film = UUID(0, 2)
    private val series = UUID(0, 9)
    private val season = UUID(0, 10)
    private val picture = SampleLibrary.dir?.resolve("bg-spring.jpg")?.takeIf { it.isFile }?.readBytes()

    @After fun close() {
        server.close()
        runBlocking { app.client.downloads.remove(app.client.downloads.list.value.map { it.item.id }) }
        app.client.use(null)
    }

    private fun n(id: UUID) = id.toString().replace("-", "")

    private fun title(id: UUID, name: String, position: Int = 0, more: String? = null) = FakeServer.item(
        id, name, if (more == null) "Movie" else "Episode",
        """"RunTimeTicks":36000000000,"ProductionYear":2019,"BackdropImageTags":["b"],"ImageTags":{"Primary":"p"},"MediaSources":[{"Id":"${n(id)}","Protocol":"File","Type":"Default","Name":"1080p","Container":"mkv","Size":4000,
        "IsRemote":false,"ReadAtNativeFramerate":false,"IgnoreDts":false,"IgnoreIndex":false,"GenPtsInput":false,"SupportsTranscoding":true,"SupportsDirectStream":true,"SupportsDirectPlay":true,
        "IsInfiniteStream":false,"RequiresOpening":false,"RequiresClosing":false,"RequiresLooping":false,"SupportsProbing":true,"HasSegments":false,"UseMostCompatibleTranscodingProfile":false,"TranscodingSubProtocol":"http","MediaStreams":[]}],
        "UserData":{"PlaybackPositionTicks":${position * 600_000_000L},"PlayCount":0,"IsFavorite":false,"Played":false,"Key":"$id","ItemId":"$id"}${more?.let { ",$it" }.orEmpty()}""",
    )

    /** Brings a film and two episodes to this device, then turns the server off. */
    private fun keepAndLose() {
        fun episode(i: Int) = """"SeriesId":"$series","SeriesName":"المرفأ","SeasonId":"$season","SeasonName":"الموسم 1","IndexNumber":$i,"ParentIndexNumber":1"""
        val all = mapOf(film to title(film, "ربيع", 24), UUID(1, 1) to title(UUID(1, 1), "الرصيف", 0, episode(1)), UUID(1, 2) to title(UUID(1, 2), "المدّ", 0, episode(2)))
        server.on("GET /Items", FakeServer.list(*all.values.toTypedArray()))
        server.on("GET /Items/$series", FakeServer.item(series, "المرفأ", "Series", """"ProductionYear":2024""")).on("GET /Items/$season", FakeServer.item(season, "الموسم 1", "Season", """"SeriesId":"$series""""))
        all.forEach { (id, dto) ->
            server.on("GET /Items/$id", dto).reply("GET /Items/${n(id)}/Download") { FakeServer.Reply(200, ByteArray(4000)) }
            picture?.let { art -> server.reply("GET /Items/$id/Images/Backdrop") { FakeServer.Reply(200, art) } }
        }
        app.client.use(Session(server.url, "البيت", UUID(0, 1), "Ram", "secret", "server"))
        runBlocking(Dispatchers.IO) {
            withTimeout(20_000) {
                app.client.keep(all.keys.toList())
                Transfer(app.client, app.http, { true }, 0) { }.run()
            }
        }
        assertEquals(List(3) { Step.READY }, app.client.downloads.list.value.map { it.step })
        server.close()
        ScreenCache.clear()
    }

    /** Lets the page's own requests run into nothing. */
    private fun settled(text: String) = rule.waitUntil(20_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodes(hasText(text, substring = true) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun homeShowsWhatIsHere() {
        keepAndLose()
        open()
        settled("التنزيلات")
        rule.onAllNodesWithText("ربيع").onFirst().assertExists()
        // The titles may stand here before the server has been given up on.
        rule.waitUntil(20_000) {
            shadowOf(Looper.getMainLooper()).idle()
            ScreenCache.get("home") != null
        }
        rule.mainClock.advanceTimeBy(4_000)
        rule.onNodeWithText("الخادم غير متاح. ما نُزِّل على هذا الجهاز يعمل.").assertExists()
        shoot("offline-phone")
    }

    @Test
    fun theLibraryStillLeadsToTheDownloads() {
        keepAndLose()
        open()
        settled("التنزيلات")
        rule.runOnIdle { stack.push(com.medram.aurelplayer.ui.Route.Library(HERE.toString(), "التنزيلات")) }
        rule.waitForIdle()
        rule.onNode(hasText("المرفأ")).assertExists()
        shoot("offline-downloads-phone")
        rule.onNode(hasText("الرصيف", substring = true)).performClick()
        rule.runOnIdle { assertEquals(listOf("الرصيف"), played) }
    }

    @Test
    fun aTitleLeavesThisDeviceFromItsPage() {
        keepAndLose()
        open()
        settled("التنزيلات")
        rule.runOnIdle { stack.push(com.medram.aurelplayer.ui.Route.Detail(film.toString())) }
        settled("على الجهاز")
        shoot("offline-title-phone")
        rule.onNodeWithContentDescription("على الجهاز").performClick()
        rule.waitForIdle()
        shoot("offline-keep-phone", dialog = true)
        rule.onNodeWithText("حذف من هذا الجهاز").performClick()
        rule.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            app.client.downloads.list.value.none { it.item.id == film }
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("على الجهاز").assertDoesNotExist()
    }

    @Test
    fun aServerThatRefusesIsReported() {
        open()
        openPage(SampleLibrary.sintel)
        settled("تنزيل")
        rule.onNodeWithContentDescription("تنزيل").performClick()
        settled("لم يجب الخادم، أو رفض ذلك.")
        shoot("keep-refused-phone", dialog = true)
    }

    @Test
    @Config(qualifiers = TV)
    fun homeShowsWhatIsHereOnTelevision() {
        keepAndLose()
        open()
        settled("ربيع")
        rule.mainClock.advanceTimeBy(4_000)
        shoot("offline-tv")
    }
}
