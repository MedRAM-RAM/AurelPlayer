package com.medram.aurelplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Starts the real app with no saved session: the sign-in page must appear and validate links. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LoginScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun showsSignInWithAurelLinkFirst() {
        rule.onNodeWithText("Aurel link").assertIsDisplayed()
        rule.onNodeWithText("Watch link").assertIsDisplayed()
        rule.onNodeWithText("Connect").assertIsDisplayed()
    }

    @Test
    fun rejectsAddressThatIsNotALink() {
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("http://192.168.1.5:8096")
        rule.onNodeWithText("Connect").performClick()
        rule.waitUntil(3_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("That is not an Aurel link", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun accountTabShowsServerFields() {
        rule.onNodeWithText("Account").performClick()
        rule.onNodeWithText("Server address").assertIsDisplayed()
        rule.onNodeWithText("Sign in").performScrollTo().assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "ar")
class LoginScreenArabicTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun arabicStrings() {
        rule.onNodeWithText("رابط Aurel").assertIsDisplayed()
        rule.onNodeWithText("اتصال").assertIsDisplayed()
    }
}
