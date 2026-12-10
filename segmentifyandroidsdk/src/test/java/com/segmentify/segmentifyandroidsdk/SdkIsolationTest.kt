package com.segmentify.segmentifyandroidsdk

import android.os.Looper
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.controller.KeyController
import com.segmentify.segmentifyandroidsdk.model.BasketModel
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * What [SdkIsolation] is for, played out inside one test: a first part that
 * leaves a key request unanswered and events waiting, and a second part that
 * must not notice.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SdkIsolationTest {
    private val server = MockWebServer()
    private val events = CopyOnWriteArrayList<JsonObject>()
    private val keyRequests = CopyOnWriteArrayList<String>()

    /** While set, key requests are not answered until it opens. */
    @Volatile
    private var keyGate: CountDownLatch? = null

    private var loaded = 0
    private val errors = mutableListOf<SegmentifyException>()
    private val callback = object : SegmentifyCallback<ArrayList<RecommendationModel>> {
        override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
            loaded++
        }

        override fun onError(error: SegmentifyException) {
            errors.add(error)
        }
    }

    @Before
    fun startServer() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                if (path.startsWith("/get/key")) {
                    keyRequests.add(path)
                    keyGate?.await(10, TimeUnit.SECONDS)
                    return MockResponse().setBody("[\"user-${keyRequests.size}\",\"session-${keyRequests.size}\"]")
                }
                events.add(JsonParser.parseString(request.body.readUtf8()).asJsonObject)
                return MockResponse().setBody("{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}")
            }
        }
        server.start()
    }

    @After
    fun stopServer() {
        keyGate?.countDown()
        SdkIsolation.leaveNothingBehind()
        server.shutdown()
    }

    private fun configure() {
        SegmentifyManager.config(
            RuntimeEnvironment.getApplication(), "test-api-key", server.url("/").toString().removeSuffix("/"), "segmentify-sdk.test"
        )
    }

    private fun sendPageView(category: String) {
        val page = PageModel()
        page.category = category
        SegmentifyManager.sendPageView(page, callback)
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what; errors: ${errors.map { it.message }}, events: $events", condition())
    }

    @Test
    fun whatATestLeftBehindDoesNotReachTheNextOne() {
        // The first test: its key request gets no answer, so its events wait.
        val gate = CountDownLatch(1)
        keyGate = gate
        configure()
        sendPageView("Left Behind")
        val basket = BasketModel()
        basket.step = "add"
        basket.productId = "left-behind"
        basket.quantity = 1.0
        SegmentifyManager.sendAddOrRemoveBasket(basket)
        await("the key request to reach the server") { keyRequests.size == 1 }
        assertTrue("an id request is running", KeyController.pendingEvents.isRequesting)

        SdkIsolation.leaveNothingBehind()

        assertFalse("an id request is still running", KeyController.pendingEvents.isRequesting)

        // The next test, with a server that answers.
        keyGate = null
        gate.countDown()
        loaded = 0
        errors.clear()
        configure()
        sendPageView("Next Test")

        await("the next test's page view") { loaded == 1 }
        assertEquals("the next test asks for ids itself: $keyRequests", 2, keyRequests.size)
        assertEquals(
            "only the next test's event: $events",
            listOf("Next Test"),
            events.map { it.get("category")?.asString ?: it.get("productId")?.asString ?: it.toString() }
        )
        assertEquals("user-2", events.single().get("userId").asString)
        assertTrue("errors of the next test: ${errors.map { it.message }}", errors.isEmpty())
    }
}
