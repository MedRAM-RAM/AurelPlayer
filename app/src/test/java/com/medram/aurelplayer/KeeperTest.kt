package com.medram.aurelplayer

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Coming
import com.medram.aurelplayer.core.Download
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.Trouble
import com.medram.aurelplayer.downloads.DownloadJob
import com.medram.aurelplayer.downloads.DownloadNotes
import com.medram.aurelplayer.downloads.DownloadService
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
import org.robolectric.shadows.ShadowNetworkInfo

/** What brings titles here while nobody looks: the service, the job behind it, and what they tell. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "ar")
class KeeperTest {
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val server = FakeServer()
    private val film = UUID(0, 2)
    private val notes get() = app.getSystemService(NotificationManager::class.java)
    private val job get() = app.getSystemService(JobScheduler::class.java).getPendingJob(DownloadJob.ID)

    @Before fun allowNotes() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @After fun close() {
        server.close()
        runBlocking { app.client.downloads.remove(app.client.downloads.list.value.map { it.item.id }) }
        app.client.use(null)
    }

    private fun until(what: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!what() && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(what())
    }

    /** Asks the keeper for the film from a page, as it is done on the main thread. */
    private fun ask() {
        val dto = FakeServer.item(film, "Spring")
        server.on("GET /Items", FakeServer.list(dto)).on("GET /Items/$film", dto)
        app.client.use(Session(server.url, "Home", UUID(0, 1), "Ram", "secret", "server"))
        var done = false
        CoroutineScope(Dispatchers.Main).launch { app.keeper.keep(listOf(film)); done = true }
        until { done }
    }

    private fun text(id: Int, key: String) = shadowOf(notes).getNotification(id)?.extras?.getCharSequence(key)?.toString()

    @Test fun theServiceBringsATitleAndSaysSo() {
        server.reply("GET /Items/$film/Download") { FakeServer.Reply(200, ByteArray(50_000)) }
        ask()
        until { shadowOf(app).peekNextStartedService()?.component?.className == DownloadService::class.java.name }
        val service = Robolectric.buildService(DownloadService::class.java, shadowOf(app).nextStartedService).create().startCommand(0, 1)
        assertNotNull(shadowOf(service.get()).lastForegroundNotification)
        until { shadowOf(service.get()).isStoppedBySelf }
        assertEquals(Step.READY, app.client.downloads.list.value.single().step)
        assertEquals("Spring", text(7404, Notification.EXTRA_TEXT))
        assertEquals("جاهز للمشاهدة بلا إنترنت", text(7404, Notification.EXTRA_TITLE))
        assertNull(job)
        service.destroy()
    }

    @Test fun whatTheSystemCutsOffIsLeftToTheJob() {
        server.reply("GET /Items/$film/Download") { FakeServer.Reply(200, ByteArray(50_000), promised = 100_000).also { Thread.sleep(3_000) } }
        ask()
        val service = Robolectric.buildService(DownloadService::class.java, Intent(app, DownloadService::class.java)).create().startCommand(0, 1)
        until { app.client.downloads.active.value != null }
        service.get().onTimeout(1, 0)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        service.destroy()
        val left = job!!
        assertTrue(left.isPersisted)
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, left.networkType)
        // It may not come back before the app is opened again.
        assertTrue(app.keeper.spent)
        until { app.client.downloads.active.value == null }
    }

    @Suppress("DEPRECATION")
    @Test fun mobileDataIsLeftAloneUnlessItIsAllowed() {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        app.client.use(Session("https://films.example.com", "Home", UUID(0, 1), "Ram", "secret", "server"))
        shadowOf(cm).setActiveNetworkInfo(ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_MOBILE, 0, true, NetworkInfo.State.CONNECTED))
        assertTrue(cm.isActiveNetworkMetered)
        assertFalse(app.keeper.allowed())
        runBlocking { app.settings.updateKeep { it.copy(wifiOnly = false) } }
        until { app.keeper.allowed() }
        runBlocking { app.settings.updateKeep { it.copy(wifiOnly = true) } }
        until { !app.keeper.allowed() }
        // The way to a server on this device costs nothing.
        app.client.use(Session(server.url, "Home", UUID(0, 1), "Ram", "secret", "server"))
        assertTrue(app.keeper.allowed())
    }

    @Test fun theNotificationTellsHowFarItIs() {
        fun download(i: Int, step: Step, done: Long, trouble: Trouble? = null) =
            SampleLibrary.episodes[i].let { Download(it, "v", 900_000_000, done, step, trouble) }
        val all = listOf(download(0, Step.READY, 900_000_000), download(1, Step.WAITING, 378_000_000), download(2, Step.WAITING, 0), download(3, Step.WAITING, 0), download(4, Step.PAUSED, 0))
        val note = DownloadNotes.progress(app, all, Coming(SampleLibrary.episodes[1].id))
        fun said(key: String) = note.extras.getCharSequence(key)?.toString()
        assertEquals("كامينانديس S1:E2", said(Notification.EXTRA_TITLE))
        assertEquals("378\u00A0MB من 900\u00A0MB", said(Notification.EXTRA_TEXT))
        assertEquals("عنوانان آخران ينتظران", said(Notification.EXTRA_SUB_TEXT))
        assertEquals(42, note.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(listOf("إيقاف مؤقت"), note.actions.map { it.title.toString() })

        DownloadNotes.done(app, emptyList(), listOf(download(1, Step.FAILED, 0, Trouble.SPACE), download(2, Step.FAILED, 0, Trouble.SPACE)))
        assertEquals("لم يُنزَّل: كامينانديس S1:E2، كامينانديس S1:E3", text(7405, Notification.EXTRA_TITLE))
        assertEquals("لا مساحة كافية على هذا الجهاز", text(7405, Notification.EXTRA_TEXT))
    }
}
