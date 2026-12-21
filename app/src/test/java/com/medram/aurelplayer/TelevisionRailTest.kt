package com.medram.aurelplayer

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.ui.TelevisionRail
import com.medram.aurelplayer.ui.rememberBackStack
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TelevisionRailTest {
    @get:Rule val rule = createComposeRule()

    @Test fun arrowMovesFocusAndSelectChangesTab() {
        rule.setContent { AurelTheme { TelevisionRail(rememberBackStack()) } }
        rule.onNodeWithText("Home").assertIsSelected().assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText("Search").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText("Search").assertIsSelected()
    }
}
