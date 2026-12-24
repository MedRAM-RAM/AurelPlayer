package com.medram.aurelplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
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

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LoginScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun startsWithDiscoveryAndNoEmptyAddressPrompt() {
        rule.onNodeWithText("Local network").assertIsDisplayed()
        rule.onNodeWithText("Refresh").assertIsDisplayed()
        rule.onNodeWithText("Server address").assertDoesNotExist()
        rule.onNodeWithText("Advanced options").performScrollTo().performClick()
        rule.onNodeWithText("Server address").assertIsDisplayed()
        rule.onNodeWithText("Connect").assertIsNotEnabled()
        rule.onNodeWithText("Back").performClick()
        rule.onNodeWithText("Local network").assertIsDisplayed()
    }

    @Test fun languagePickerShowsNativeNamesAndScrollsToTheLastChoice() {
        rule.onNodeWithText("App language").performScrollTo().performClick()
        rule.onNodeWithText("English").assertExists()
        rule.onNodeWithText("العربية").assertExists()
        rule.onNodeWithText("বাংলা").assertExists()
        rule.onNodeWithText("简体中文").performScrollTo().assertIsDisplayed()
    }

    @Test fun rejectsAddressThatIsNotALink() {
        rule.onNodeWithText("Advanced options").performScrollTo().performClick()
        rule.onNodeWithText("Aurel link").performScrollTo().performClick()
        rule.onNodeWithText("Watch link").assertIsDisplayed()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("http://192.168.1.5:8096")
        rule.onNodeWithText("Connect").performScrollTo().performClick()
        rule.waitUntil(3_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("That is not an Aurel link", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "ar")
class LoginScreenArabicTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun arabicStrings() {
        rule.onNodeWithText("الشبكة المحلية").assertIsDisplayed()
        rule.onNodeWithText("الخيارات المتقدمة").performScrollTo().performClick()
        rule.onNodeWithText("رابط Aurel").performScrollTo().performClick()
        rule.onNodeWithText("اتصال").performScrollTo().assertIsDisplayed()
    }
}
