package com.medram.aurelplayer

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Language
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.ui.TelevisionRail
import com.medram.aurelplayer.ui.rememberBackStack
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TelevisionRailTest {
    @get:Rule val rule = createComposeRule()

    @After fun forget() = Language.choose(app, if (app.isTelevision()) Language.ARABIC else Language.SYSTEM)

    private val app get() = ApplicationProvider.getApplicationContext<AurelApp>()

    @Test fun arrowMovesFocusAndSelectChangesTab() {
        rule.setContent { AurelTheme { TelevisionRail(rememberBackStack()) } }
        // A television starts in Arabic, whatever language it was set up in.
        rule.onNodeWithText("الرئيسية").assertIsSelected().assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText("البحث").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText("البحث").assertIsSelected()
    }

    @Test fun anotherLanguageCanBeChosen() {
        assertEquals(Language.ARABIC, Language.of(app))
        Language.choose(app, Language.ENGLISH)
        assertEquals("Home", app.getString(R.string.tab_home))
        Language.choose(app, Language.ARABIC)
        assertEquals("الرئيسية", app.getString(R.string.tab_home))
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun aPhoneFollowsItsOwnLanguage() {
        assertEquals(Language.SYSTEM, Language.of(app))
        assertEquals("Home", app.getString(R.string.tab_home))
    }
}
