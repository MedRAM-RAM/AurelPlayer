package com.medram.aurelplayer

import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.DetailContent
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Each site's rating stands on a title's page under its own mark; IMDb's comes from Aurel Server. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-w390dp-h844dp-xhdpi")
class TitleRatingsTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val server = FakeServer()
    private val key = "k".repeat(32)

    @Before fun signIn() {
        server.on("GET /aurel/hello", """{"Service":"Aurel Server","Name":"Home","Id":"server","Version":"5.3.02","Api":2}""")
        server.on("GET /k/$key/aurel/api/info", """{"userId":"${UUID(0, 1)}","userName":"Ram","version":"5.3.02","api":2,"request":true,"manage":false}""")
        server.on("GET /k/$key/aurel/api/title", """{"imdb":"tt0000001","type":"movie","name":"Sintel","rating":"7.4"}""")
        app.client.use(Session("${server.url}/k/$key", "Home", UUID(0, 1), "Ram", AurelLink.PLACEHOLDER_TOKEN, "server"))
        runBlocking { app.aurel.look() }
    }

    @After fun close() {
        server.close()
        app.client.use(null)
    }

    @Test fun eachRatingStandsUnderItsSitesMark() {
        val layout = mutableStateOf(TitleLayout.COVER)
        val item = SampleLibrary.sintel.copy(imdb = "tt0000001")
        rule.setContent {
            AurelTheme(parts = AppParts(layout = layout.value)) {
                Surface { DetailContent(Loaded(Load.Ok(item)) {}, Actions({}, { _, _ -> }, { _, _ -> }), {}, sources()) }
            }
        }
        for (shown in TitleLayout.entries) {
            rule.runOnIdle { layout.value = shown }
            rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("IMDb 7.4").fetchSemanticsNodes().isNotEmpty() }
            for (rating in listOf("IMDb 7.4", "TMDB 7.9", "Rotten Tomatoes 92%")) rule.onNodeWithContentDescription(rating).assertIsDisplayed()
            SampleLibrary.shoot(rule, "ratings-${shown.name}")
        }
    }
}
