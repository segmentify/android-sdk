package com.segmentify.segmentifyandroidsdk

import android.os.Looper
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.network.NetworkCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestObserver
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * SFY-28805: two things an app could not do. See the SDK's HTTP requests
 * (for a request log in a test build), and make the SDK forget its user.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RequestObserverAndResetTest {
    /** Nothing of the test before reaches this one, and nothing of this one the next. */
    @get:Rule
    val isolation = SdkIsolation()


    companion object {
        private val server = MockWebServer()
        private val productionRetryDelays = NetworkCallback.retryDelaysMillis

        /** What the server does with the next events; "ok" once it is empty. */
        private val script = CopyOnWriteArrayList<String>()
        private val keyRequests = AtomicInteger(0)
        private val eventBodies = CopyOnWriteArrayList<String>()

        @BeforeClass
        @JvmStatic
        fun startServer() {
            NetworkCallback.retryDelaysMillis = productionRetryDelays.map { 1L }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path ?: ""
                    if (path.startsWith("/get/key")) {
                        // A new user and session for every key request.
                        val n = keyRequests.incrementAndGet()
                        val both = "[\"user-$n\",\"session-$n\"]"
                        return MockResponse().setBody(if (path.contains("count=2")) both else "[\"session-$n\"]")
                    }
                    eventBodies.add(request.body.readUtf8())
                    return when (if (script.isEmpty()) "ok" else script.removeAt(0)) {
                        "500" -> MockResponse().setResponseCode(500).setBody("{\"error\":\"down\"}")
                        else -> MockResponse().setBody("{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}")
                    }
                }
            }
            server.start()
        }

        @AfterClass
        @JvmStatic
        fun stopServer() {
            NetworkCallback.retryDelaysMillis = productionRetryDelays
            server.shutdown()
        }
    }

    private val records = CopyOnWriteArrayList<SegmentifyRequestRecord>()
    private var loaded = 0
    private val errors = CopyOnWriteArrayList<SegmentifyException>()

    private val callback = object : SegmentifyCallback<ArrayList<RecommendationModel>> {
        override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
            loaded++
        }

        override fun onError(error: SegmentifyException) {
            errors.add(error)
        }
    }

    @Before
    fun configure() {
        script.clear()
        eventBodies.clear()
        val dataCenterUrl = server.url("/").toString().removeSuffix("/")
        // Before config(): the key request that config() starts is observed too.
        SegmentifyManager.setRequestObserver(SegmentifyRequestObserver { records.add(it) })
        SegmentifyManager.config(RuntimeEnvironment.getApplication(), "test-api-key", dataCenterUrl, "segmentify-sdk.test")
    }

    @After
    fun removeObserver() {
        SegmentifyManager.setRequestObserver(null)
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what; records: ${records.map { it.method + " " + it.url + " " + it.httpStatus }}", condition())
    }

    private fun sendPageView(category: String) {
        val page = PageModel()
        page.category = category
        SegmentifyManager.sendPageView(page, callback)
    }

    /**
     * The records of the page view for [category]. Each test looks for its
     * own: the SDK is one object for the whole test run, and a request of an
     * earlier test can still end while a later one is running.
     */
    private fun events(category: String) = records.filter {
        it.url.contains("/add/events") && it.requestBody?.contains("\"$category\"") == true
    }

    // The observer

    @Test
    fun anEventIsReportedWithWhatWasSentAndWhatCameBack() {
        sendPageView("Observed Page")

        await("the page view callback") { loaded == 1 }
        await("the event's record") { events("Observed Page").size == 1 }
        val record = events("Observed Page").single()
        assertEquals("POST", record.method)
        assertTrue(record.url, record.url.contains("apiKey=test-api-key"))
        assertEquals("Observed Page", JsonParser.parseString(record.requestBody).asJsonObject.get("category").asString)
        assertEquals(200, record.httpStatus)
        assertTrue(record.responseBody, record.responseBody!!.contains("SUCCESS"))
        assertNull(record.error)
        assertTrue(record.durationMillis >= 0)
    }

    @Test
    fun everyAttemptOfAnEventThatIsSentAgainIsReported() {
        script.addAll(listOf("500", "500"))

        sendPageView("Retried Page")

        await("the page view callback") { loaded == 1 }
        await("three records") { events("Retried Page").size == 3 }
        assertEquals(listOf(500, 500, 200), events("Retried Page").map { it.httpStatus })
        assertTrue(events("Retried Page")[0].responseBody, events("Retried Page")[0].responseBody!!.contains("down"))
    }

    @Test
    fun anObserverThatThrowsDoesNotBreakTheEvent() {
        SegmentifyManager.setRequestObserver(SegmentifyRequestObserver { throw IllegalStateException("observer bug") })

        sendPageView("Throwing Observer")

        await("the page view callback") { loaded == 1 }
        assertTrue(errors.toString(), errors.isEmpty())
    }

    @Test
    fun aRemovedObserverHearsNothingMore() {
        sendPageView("Before Removal")
        await("the first record") { events("Before Removal").size == 1 }

        SegmentifyManager.setRequestObserver(null)
        sendPageView("After Removal")

        await("the second page view") { loaded == 2 }
        assertTrue(events("After Removal").isEmpty())
    }

    @Test
    fun theKeyRequestIsReportedToo() {
        // The SDK is one object for the whole test run. A key request that an
        // earlier test started can end before this test's observer is set and
        // hand over its ids only now, on the main looper; config() and a reset
        // then start no request of their own. So: wait until the SDK has ids,
        // then make it ask for new ones.
        sendPageView("Before New Keys")
        await("the first page view") { loaded == 1 }

        SegmentifyManager.resetIdentity()
        sendPageView("After New Keys")

        await("the second page view") { loaded == 2 }
        await("the key request's record") { records.any { it.url.contains("/get/key") } }
        val record = records.last { it.url.contains("/get/key") }
        assertEquals("GET", record.method)
        assertNull(record.requestBody)
        assertEquals(200, record.httpStatus)
        assertTrue(record.responseBody, record.responseBody!!.contains("session-"))
    }

    // Reset

    @Test
    fun afterAResetTheNextEventBelongsToANewUser() {
        sendPageView("First User")
        await("the first page view") { loaded == 1 }
        val preferences = SegmentifyManager.clientPreferences!!
        val firstUser = preferences.getUserId()
        assertTrue("no user id was stored", firstUser.isNotEmpty())

        SegmentifyManager.resetIdentity()
        sendPageView("Second User")

        await("the second page view") { loaded == 2 }
        val second = eventBodies.map { JsonParser.parseString(it).asJsonObject }.first { it.get("category")?.asString == "Second User" }
        assertTrue("still the first user: $firstUser", second.get("userId").asString != firstUser)
        assertEquals(second.get("userId").asString, preferences.getUserId())
        assertTrue(second.get("sessionId").asString.isNotEmpty())
    }

    @Test
    fun aResetForgetsTheBannersTheUserClicked() {
        val banner = com.segmentify.segmentifyandroidsdk.model.BannerOperationsModel()
        banner.title = "Sale"
        banner.group = "hero"
        banner.order = 1
        SegmentifyManager.sendBannerClickEvent(banner)
        assertEquals(1, SegmentifyManager.clickedBanners.size)

        SegmentifyManager.resetIdentity()

        assertTrue(SegmentifyManager.clickedBanners.isEmpty())
    }
}
