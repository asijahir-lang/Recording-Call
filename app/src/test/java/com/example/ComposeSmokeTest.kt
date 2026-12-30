package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComposeSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun allPrimaryTabsRenderWithoutCrashing() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_recordings").assertExists()
        composeRule.onNodeWithTag("nav_tab_record").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("record_timer_text").assertExists()
        composeRule.onNodeWithTag("start_recording_button").assertExists()
        composeRule.onNodeWithTag("nav_tab_device").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_backup").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_recordings").performClick()
        composeRule.waitForIdle()
    }
}
