package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `verify branding strings in resources`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Vid Load", context.getString(R.string.app_name))
        assertEquals("Powered by Waves IT", context.getString(R.string.powered_by_waves_it))
        assertEquals("Developer: Chameera Dinesh", context.getString(R.string.developer_credit))
    }

    @Test
    fun `home and settings screens display required developer branding`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("waves_it_footer").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("about_developer_name", useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithText("Developer: Chameera Dinesh", substring = true)
            .assertExists()
        composeRule.onNodeWithTag("waves_it_footer").assertIsDisplayed()
    }
}
