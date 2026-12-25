package com.medram.aurelplayer

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.SettingsPartScreen
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
class FeedbackDialogTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()

    @Test fun shortReportStaysLocalAndReopensWithTheSelectedCategory() {
        rule.setContent { AurelTheme(Look.STAGE) { Surface { SettingsPartScreen("APP", Actions({}, { _, _ -> }, { _, _ -> })) {} } } }
        fun open() = rule.onNodeWithText(app.getString(R.string.feedback_title)).performScrollTo().performClick()
        open()
        rule.onNodeWithText(app.getString(R.string.feedback_bug)).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("short")
        rule.onNodeWithText(app.getString(R.string.remote_send)).performClick()
        rule.onNodeWithText(app.getString(R.string.feedback_length)).assertIsDisplayed()
        rule.onNodeWithText(app.getString(R.string.cancel)).performClick()
        open()
        rule.onNodeWithText(app.getString(R.string.feedback_bug)).assertIsSelected()
        rule.onNodeWithText("short").assertExists()
    }
}
