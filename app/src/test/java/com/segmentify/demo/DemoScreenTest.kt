package com.segmentify.demo

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.segmentify.demo.ui.DemoScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shell on a simulated device: it composes, the tabs switch and the
 * developer drawer opens.
 *
 * It runs with a plain Application, so the SDK is not configured and nothing
 * is sent to the playground account. The home page's call therefore fails,
 * which is what the last test relies on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DemoScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theFourTabsAreShownAndHomeIsFirst() {
        compose.setContent { DemoScreen() }

        for (tab in listOf("Search", "Basket", "Account")) {
            compose.onNodeWithText(tab).assertIsDisplayed()
        }
        compose.onNodeWithText("Vela Market").assertIsDisplayed()
    }

    @Test
    fun aTabThatIsNotBuiltYetSaysWhenItArrives() {
        compose.setContent { DemoScreen() }

        compose.onNodeWithText("Basket").performClick()

        compose.onNodeWithText("step 2", substring = true).assertIsDisplayed()
    }

    @Test
    fun theDeveloperDrawerShowsTheAccountAndTheCallsTheAppMade() {
        compose.setContent { DemoScreen() }

        compose.onNodeWithText("Developer").performClick()

        // The sheet opens half way, so its lower rows exist without being on
        // screen. The log belongs to the process: earlier tests added to it.
        compose.onNodeWithText("API key: ${DemoConfig.API_KEY}").assertExists()
        // The calls are in a lazy list under the fold: a row exists once it is scrolled to.
        compose.onNodeWithTag("developer-drawer").performScrollToNode(hasText("Page view · Home Page"))
        compose.onAllNodesWithText("Page view · Home Page").onFirst().assertExists()
    }

    @Test
    fun aHomePageWithoutRecommendationsSaysWhatIsMissing() {
        compose.setContent { DemoScreen() }

        compose.onNodeWithText("No recommendations came back", substring = true).assertIsDisplayed()
    }
}
