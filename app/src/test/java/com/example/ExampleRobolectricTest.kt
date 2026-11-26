package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `read app name from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("AYNOX Library", appName)
  }

  @Test
  fun `five-tab navigation switches cleanly across home, explore, library, aynox ai, profile, and downloads`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("home_header").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_explore").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("discover_search_input").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_library").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("import_book_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_ai").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_assistant_screen").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_settings").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_screen").assertIsDisplayed()

    composeTestRule.onNodeWithTag("settings_open_downloads_btn").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("downloads_screen").assertIsDisplayed()
  }

  @Test
  fun `switching interface language to arabic updates ui localization`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_settings").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("lang_ar"))
    composeTestRule.onNodeWithTag("lang_ar").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5000L) {
      composeTestRule.onAllNodesWithText("حسابي").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("settings_screen").performScrollToNode(hasText("الملف الشخصي والإعدادات"))

    composeTestRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("lang_en"))
    composeTestRule.onNodeWithTag("lang_en").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5000L) {
      composeTestRule.onAllNodesWithText("Profile").fetchSemanticsNodes().isNotEmpty()
    }
  }
}
