package com.medram.aurelplayer.stats

import android.content.Context
import androidx.compose.material3.Surface
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.AurelApp
import com.medram.aurelplayer.PHONE
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.SettingsScreen
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UsageTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private var now = 1_798_000_000_000L
    private val log = WatchLog(app.getSharedPreferences("test-log", Context.MODE_PRIVATE)) { now }

    private fun JSONArray.rows() = List(length()) { getJSONObject(it) }.map { listOf(it.getLong("m"), it.getInt("p"), it.getInt("f"), it.getInt("c")).map { n -> n.toInt() } }

    @Test fun `a title is counted once, and only what plays counts as time`() {
        val counter = WatchCounter(log)
        repeat(20) { counter.tick(5_000, "a", running = false, converted = false, error = false) }
        assertEquals(0, log.days().length())
        repeat(30) { counter.tick(5_000, "a", running = true, converted = true, error = false) }
        repeat(6) { counter.tick(5_000, "a", running = false, converted = true, error = false) }
        repeat(6) { counter.tick(5_000, "b", running = true, converted = false, error = false) }
        counter.flush()
        assertEquals(listOf(listOf(3, 2, 0, 1)), log.days().rows())
    }

    @Test fun `a title that fails is a start and one failure, tried again or not`() {
        val counter = WatchCounter(log)
        repeat(3) { counter.tick(5_000, "a", running = false, converted = false, error = true) }
        counter.tick(5_000, "a", running = true, converted = false, error = false)
        counter.tick(5_000, "a", running = false, converted = false, error = true)
        counter.tick(5_000, null, running = false, converted = false, error = true)
        assertEquals(listOf(listOf(0, 1, 1, 0)), log.days().rows())
    }

    @Test fun `eight days are kept and broken ones are forgotten`() {
        repeat(12) { log.add(ms = 60_000, plays = 1); now += 86_400_000L }
        now -= 86_400_000L
        assertEquals(8, log.days().length())
        app.getSharedPreferences("test-log", Context.MODE_PRIVATE).edit().putString("days", "{").commit()
        log.add(plays = 1)
        assertEquals(listOf(listOf(0, 1, 0, 0)), log.days().rows())
    }

    @Test fun `a report names no server, account or title`() = runBlocking<Unit> {
        app.client.use(Session("http://192.168.1.20:8096", "HomeServer", UUID(7, 7), "Salma", "secret-token", "server-id"))
        val text = app.usage.report().also {
            assertEquals("player", it.getString("app"))
            assertEquals(36, it.getString("id").length)
            assertEquals(it.getString("id"), app.usage.report().getString("id"))
            assertEquals(
                setOf("app", "id", "vc", "vn", "sdk", "rel", "patch", "abi", "cores", "model", "brand", "code", "ram", "disk", "dfree", "scr", "dpi", "tv", "lang", "theme", "srv", "acc", "eng", "mode", "feat", "days"),
                it.keys().asSequence().toSet() + "srv",
            )
        }.toString()
        for (secret in listOf("192.168", "HomeServer", "Salma", "secret-token", "server-id", UUID(7, 7).toString())) assertFalse(secret, secret in text)
        app.client.use(null)
        assertEquals("none", app.usage.report().getString("srv"))
    }

    @Test fun `the switch in settings stops it and forgets what was counted`() {
        app.usage.log.add(plays = 1)
        rule.setContent { AurelTheme(Look.STAGE) { Surface { SettingsScreen(Actions({}, { _, _ -> }, { _, _ -> })) } } }
        val title = app.getString(R.string.set_usage)
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(title))
        rule.onNodeWithText(title).performClick()
        rule.waitForIdle()
        assertFalse(app.usage.on)
        assertEquals(0, app.usage.log.days().length())
        rule.onNodeWithText(title).performClick()
        rule.waitForIdle()
        assertTrue(app.usage.on)
    }
}
