package com.medram.aurelplayer

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.HomeContent
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ClassicShotTest {
    @get:Rule val rule = createComposeRule()

    @Test @Config(qualifiers = "en-w411dp-h891dp-xxhdpi") fun phone() = render("phone")
    @Test @Config(qualifiers = "ar-w411dp-h891dp-xxhdpi") fun arabic() = render("rtl")
    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi") fun tv() = render("tv")

    private fun render(name: String) {
        val sample = SampleLibrary.home
        // Keep featured titles eligible even when the optional stills aren't on disk.
        val home = sample.copy(latest = sample.latest.map { (library, items) ->
            library to items.map { it.copy(backdropUrl = it.backdropUrl ?: "file:///missing.jpg", logoUrl = null) }
        })
        val actions = Actions({}, { _, _ -> }, { _, _ -> })
        rule.setContent {
            CompositionLocalProvider(LocalSample provides true) {
                AurelTheme { HomeContent(Loaded(Load.Ok(home)) {}, actions) }
            }
        }
        rule.onAllNodesWithText(home.featured.first().name)[0].assertIsDisplayed()
        SampleLibrary.shoot(rule, "classic-$name")
    }
}
