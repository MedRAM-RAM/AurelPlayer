package com.medram.aurelplayer

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.SettingsScreen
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

    @Test fun introductionWaitsAndDoesNotReturn() = intro()

    @Test @Config(sdk = [30], qualifiers = TV) fun introductionOnOlderTv() = intro()

    private fun intro() {
        val over = androidx.compose.runtime.mutableStateOf(false)
        val key = androidx.compose.runtime.mutableStateOf(0)
        val label = app.getString(R.string.feedback_title)
        app.getSharedPreferences("updates", 0).edit().remove("intro_version").commit()
        rule.setContent {
            AurelTheme(Look.STAGE) {
                androidx.compose.runtime.key(key.value) {
                    Startup(over.value, true) {
                        if (LocalUpdatesAllowed.current) androidx.compose.material3.Text("update")
                    }
                }
            }
        }
        rule.onNodeWithContentDescription(label).assertDoesNotExist()
        rule.onNodeWithText("update").assertDoesNotExist()
        rule.runOnIdle { over.value = true }
        if (needsIntroduction(BuildConfig.VERSION_NAME, null)) {
            rule.onNodeWithContentDescription(label).assertIsDisplayed()
            rule.onNodeWithText("update").assertDoesNotExist()
            rule.onNodeWithText(app.getString(R.string.key_ok)).performClick()
            rule.runOnIdle { key.value++ }
            rule.onNodeWithContentDescription(label).assertDoesNotExist()
        }
        rule.onNodeWithText("update").assertIsDisplayed()
    }

    @Test fun shortReportStaysLocalAndReopensWithTheSelectedCategory() {
        rule.setContent { AurelTheme(Look.STAGE) { Surface { SettingsScreen(Actions({}, { _, _ -> }, { _, _ -> })) } } }
        fun open() = rule.onNodeWithContentDescription(app.getString(R.string.feedback_title)).performClick()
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
