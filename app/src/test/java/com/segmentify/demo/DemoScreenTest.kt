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
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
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

    private fun openDrawer() {
        compose.setContent { DemoScreen() }
        compose.onNodeWithText("Developer").performClick()
    }

    private fun pageViewRequest() = SegmentifyRequestRecord(
        "POST", "https://per2.segmentify.com/add/events/v1.json?apiKey=key",
        "{\"name\":\"PAGE_VIEW\",\"category\":\"Home Page\"}", 200, "{\"statusCode\":\"SUCCESS\"}", null, 120
    )

    @Test
    fun theDeveloperDrawerListsTheSdksHttpRequests() {
        Sdk.requests.add(pageViewRequest())

        openDrawer()

        compose.onNodeWithTag("developer-drawer").performScrollToNode(hasText("POST /add/events/v1.json · HTTP 200 · 120 ms"))
        compose.onAllNodesWithText("PAGE_VIEW").onFirst().assertExists()
    }

    @Test
    fun aTappedRequestShowsWhatWasSentAndWhatCameBack() {
        Sdk.requests.clear()
        Sdk.requests.add(pageViewRequest())
        openDrawer()
        compose.onNodeWithTag("developer-drawer").performScrollToNode(hasText("PAGE_VIEW"))

        compose.onNodeWithText("PAGE_VIEW").performClick()

        compose.onNodeWithTag("developer-drawer").performScrollToNode(hasText("\"category\":\"Home Page\"", substring = true))
        compose.onNodeWithText("\"statusCode\":\"SUCCESS\"", substring = true).assertExists()
    }

    @Test
    fun startingOverEmptiesBothLogs() {
        Sdk.requests.add(pageViewRequest())
        openDrawer()
        compose.onNodeWithTag("developer-drawer").performScrollToNode(hasText("Start over as a new user"))

        compose.onNodeWithText("Start over as a new user").performClick()

        compose.onNodeWithTag("developer-drawer").performScrollToNode(hasText("HTTP requests (0)"))
        // Its own item of the lazy list, so it exists once it is scrolled to.
        compose.onNodeWithTag("developer-drawer").performScrollToNode(hasText("SDK calls (0)"))
    }
}
