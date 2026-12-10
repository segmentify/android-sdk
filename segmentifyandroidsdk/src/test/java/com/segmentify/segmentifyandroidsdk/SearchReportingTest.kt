package com.segmentify.segmentifyandroidsdk

import android.os.Looper
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.model.SearchPageModel
import com.segmentify.segmentifyandroidsdk.model.SearchResponseModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedPageModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedResponseModel
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What the backend's search reports are built from, checked against how
 * frodo reads it (10 December 2026):
 *
 * - The views of a search answer belong to the campaign that answered:
 *   BEFORE_SEARCH for the box before a query, SEARCH for the results of one.
 * - A faceted search whose trigger is "page" or "filter" is left out of the
 *   Insights tables, so a new search must not be sent as "page".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchReportingTest {
    @get:Rule
    val isolation = SdkIsolation()

    private val server = MockWebServer()
    private val events = CopyOnWriteArrayList<JsonObject>()

    /** What the server puts into "search" of its answer to a SEARCH event. */
    @Volatile
    private var searchAnswer = "{}"

    private var answered = 0
    private val searchCallback = object : SegmentifyCallback<SearchResponseModel> {
        override fun onDataLoaded(data: SearchResponseModel) {
            answered++
        }

        override fun onError(error: SegmentifyException) {
            answered++
        }
    }

    @Before
    fun startServerAndConfigure() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                if (path.startsWith("/get/key")) {
                    return MockResponse().setBody("[\"user-1\",\"session-1\"]")
                }
                val event = JsonParser.parseString(request.body.readUtf8()).asJsonObject
                events.add(event)
                return if (event.get("name")?.asString == "SEARCH") {
                    MockResponse().setBody("{\"statusCode\":\"SUCCESS\",\"search\":[[$searchAnswer]]}")
                } else {
                    MockResponse().setBody("{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}")
                }
            }
        }
        server.start()
        SegmentifyManager.config(
            RuntimeEnvironment.getApplication(), "test-api-key", server.url("/").toString().removeSuffix("/"), "segmentify-sdk.test"
        )
    }

    @After
    fun stopServer() {
        SdkIsolation.leaveNothingBehind()
        server.shutdown()
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what; received: $events", condition())
    }

    private fun search(query: String) {
        val page = SearchPageModel()
        page.query = query
        SegmentifyManager.sendSearchPageView(page, searchCallback)
        await("the answer to the search '$query'") { answered == 1 }
    }

    private fun interactions() = events.filter { it.get("name")?.asString == "INTERACTION" }

    /** "type instanceId interactionId" of every interaction the SDK sent on its own. */
    private fun views() = interactions().map {
        "${it.get("type")?.asString} ${it.get("instanceId")?.asString} ${it.get("interactionId")?.asString}"
    }.sorted()

    // Which campaign the views of an answer are reported for

    @Test
    fun theViewsOfTheBoxBeforeAQueryBelongToTheBeforeSearchCampaign() {
        searchAnswer = "{\"campaign\":{\"instanceId\":\"BEFORE_SEARCH\"},\"products\":[]}"

        search("")

        await("the impression and the widget view") { interactions().size == 2 }
        assertEquals(listOf("impression BEFORE_SEARCH static", "widget-view BEFORE_SEARCH static"), views())
    }

    @Test
    fun theViewsOfTheResultsOfAQueryBelongToTheSearchCampaign() {
        searchAnswer = "{\"campaign\":{\"instanceId\":\"SEARCH\"},\"products\":[]}"

        search("shoes")

        await("the impression and the widget view") { interactions().size == 2 }
        assertEquals(listOf("impression SEARCH static", "widget-view SEARCH static"), views())
    }

    @Test
    fun anAnswerWithoutACampaignReportsNoViews() {
        searchAnswer = "{\"products\":[]}"

        search("shoes")
        // Requests are sent in order: once this page view arrived, a view would have too.
        val page = PageModel()
        page.category = "After The Search"
        SegmentifyManager.sendPageView(page, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {}
            override fun onError(error: SegmentifyException) {}
        })

        await("the page view") { events.any { it.get("category")?.asString == "After The Search" } }
        assertTrue("no campaign answered, so nothing was seen: ${views()}", interactions().isEmpty())
    }

    @Test
    fun anAnswerWithABlankCampaignIdReportsNoViews() {
        searchAnswer = "{\"campaign\":{\"instanceId\":\"\"},\"products\":[]}"

        search("shoes")
        val page = PageModel()
        page.category = "After The Search"
        SegmentifyManager.sendPageView(page, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {}
            override fun onError(error: SegmentifyException) {}
        })

        await("the page view") { events.any { it.get("category")?.asString == "After The Search" } }
        assertTrue(views().toString(), interactions().isEmpty())
    }

    // What kind of faceted search an event says it is

    private fun facetedSearch(change: (SearchFacetedPageModel) -> Unit = {}): JsonObject {
        val page = SearchFacetedPageModel()
        page.query = "shoes"
        change(page)
        SegmentifyManager.sendFacetedSearchPageView(page, object : SegmentifyCallback<SearchFacetedResponseModel> {
            override fun onDataLoaded(data: SearchFacetedResponseModel) {}
            override fun onError(error: SegmentifyException) {}
        })
        await("the faceted search") { events.any { it.get("type")?.asString == "faceted" } }
        return events.first { it.get("type")?.asString == "faceted" }
    }

    @Test
    fun aFacetedSearchIsANewSearchUnlessTheAppSaysOtherwise() {
        assertEquals("keyword", facetedSearch().get("trigger").asString)
    }

    @Test
    fun anAppCanSayThatASearchIsAFilterChangeOrTheNextPage() {
        assertEquals("filter", facetedSearch { it.trigger = "filter" }.get("trigger").asString)
    }
}
