package com.segmentify.minimumdependencies

import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.model.UserModel
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestObserver
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.CopyOnWriteArrayList

/**
 * SFY-29145: the SDK's public API, end to end, on the oldest Retrofit, OkHttp
 * and Gson the README lists. Only the backend is replaced, by a local server.
 *
 * This module sees the SDK as an app does: public API only, and none of the
 * SDK's own dependencies.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MinimumDependenciesTest {

    companion object {
        private val server = MockWebServer()
        private val events = CopyOnWriteArrayList<JsonObject>()

        /** Every request that reached the server, for the message of a wait that timed out. */
        private val received = CopyOnWriteArrayList<String>()

        /** How the SDK's requests ended, as it reports them; same use. */
        private val ended = CopyOnWriteArrayList<String>()

        @Volatile
        private var eventStatus = 200

        @Volatile
        private var eventBody = ""

        @BeforeClass
        @JvmStatic
        fun startServer() {
            server.setDispatcher(object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path ?: ""
                    received.add(path.substringBefore('?'))
                    if (path.startsWith("/get/key")) {
                        val keys = if (path.contains("count=2")) "[\"user-1\",\"session-1\"]" else "[\"session-1\"]"
                        return MockResponse().setBody(keys)
                    }
                    events.add(JsonParser.parseString(request.body.readUtf8()).asJsonObject)
                    return MockResponse().setResponseCode(eventStatus).setBody(eventBody)
                }
            })
            server.start()
        }

        @AfterClass
        @JvmStatic
        fun stopServer() {
            server.shutdown()
        }
    }

    private val loaded = mutableListOf<ArrayList<RecommendationModel>>()
    private val errors = mutableListOf<SegmentifyException>()

    private val callback = object : SegmentifyCallback<ArrayList<RecommendationModel>> {
        override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
            loaded.add(data)
        }

        override fun onError(error: SegmentifyException) {
            errors.add(error)
        }
    }

    @Before
    fun configure() {
        events.clear()
        received.clear()
        ended.clear()
        SegmentifyManager.setRequestObserver(SegmentifyRequestObserver { record ->
            val path = record.url.substringAfter("://").substringAfter('/').substringBefore('?')
            ended.add("/$path: ${record.httpStatus ?: record.error} after ${record.durationMillis} ms")
        })
        eventStatus = 200
        eventBody = fixture("add-events-success")
        val dataCenterUrl = server.url("/").toString().removeSuffix("/")
        SegmentifyManager.config(RuntimeEnvironment.getApplication(), "test-api-key", dataCenterUrl, "segmentify-sdk.test")
        // With bodies: the logging interceptor runs in full on every request.
        SegmentifyManager.logStatus(true, includeBodies = true)
    }

    @After
    fun stopListening() {
        SegmentifyManager.setRequestObserver(null)
    }

    private fun fixture(name: String): String {
        val stream = javaClass.classLoader!!.getResourceAsStream("contract/$name.json")
            ?: throw AssertionError("missing fixture contract/$name.json")
        return stream.reader().use { it.readText() }
    }

    /** Retrofit delivers callbacks on the main looper, which Robolectric only runs on request. */
    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        if (condition()) {
            return
        }
        // The wait has failed. What is gathered for the message lets more arrive; that must not turn it into a pass.
        val errorsSoFar = errors.map { it.message }
        fail("timed out waiting for $what; errors: $errorsSoFar; ${howRequestsEnded()}")
    }

    /**
     * What the server received and how the SDK says its requests ended. A
     * request waits fifteen seconds for its answer, as long as [await] does,
     * so one that got no answer is given a moment to be reported.
     */
    private fun howRequestsEnded(): String {
        val reported = ended.size
        val until = System.currentTimeMillis() + 3_000
        while (ended.size == reported && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        // What the SDK logged as an error: an event it could not send after its ids arrived is only logged.
        val logged = ShadowLog.getLogs().filter { it.type == Log.ERROR }.map { "${it.msg}${it.throwable?.let { cause -> " ($cause)" } ?: ""}" }
        return "the server received: $received; the SDK's requests ended: $ended; the SDK logged as errors: $logged; ${mainLooperState()}"
    }

    /**
     * Whether an answer is waiting on the main looper for a later time than
     * the simulated clock shows, which idle() does not run.
     */
    private fun mainLooperState(): String {
        val looper = shadowOf(Looper.getMainLooper())
        val state = "main looper idle: ${looper.isIdle}, clock: ${SystemClock.uptimeMillis()} ms, " +
            "next task at: ${looper.nextScheduledTaskTime.toMillis()} ms, last task at: ${looper.lastScheduledTaskTime.toMillis()} ms"
        looper.runToEndOfTasks()
        return "$state; after running the tasks scheduled for later: errors ${errors.size}, loaded ${loaded.size}, the server received $received"
    }

    private fun sendPageView(category: String) {
        val page = PageModel()
        page.category = category
        SegmentifyManager.sendPageView(page, callback)
    }

    /**
     * This test's events. The server is shared and the SDK retries failed
     * calls, so an earlier test's event can still arrive during this one.
     */
    private fun eventsWith(key: String, value: String): List<JsonObject> =
        events.filter { it.get(key)?.takeIf { field -> field.isJsonPrimitive }?.asString == value }

    @Test
    fun theTestsRunOnTheMinimumOkHttp() {
        assertEquals("okhttp/3.14.9", okhttp3.internal.Version.userAgent())
    }

    @Test
    fun aPageViewIsSentAndItsRecommendationIsRead() {
        sendPageView("Recommendation Page")

        await("the page view callback") { loaded.size == 1 || errors.isNotEmpty() }

        assertTrue("errors: ${errors.map { it.message }}", errors.isEmpty())
        val event = eventsWith("category", "Recommendation Page").single()
        assertEquals("PAGE_VIEW", event.get("name").asString)
        assertEquals("user-1", event.get("userId").asString)
        val recommendation = loaded.single().single()
        assertEquals("scn_contract_1", recommendation.instanceId)
        val productIds = recommendation.products!!.map { it.productId }
        assertTrue("$productIds", productIds.containsAll(listOf("s1", "p1")))
    }

    @Test
    fun aServerErrorReachesTheAppWithItsStatus() {
        eventStatus = 500
        eventBody = ""

        sendPageView("Server Error Page")

        await("the error callback") { errors.size == 1 || loaded.isNotEmpty() }

        assertEquals(500, errors.single().httpStatus)
        assertTrue(loaded.isEmpty())
    }

    @Test
    fun aRejectedEventReachesTheAppWithTheBackendsReason() {
        eventBody = fixture("add-events-rejected")

        sendPageView("Rejected Page")

        await("the error callback") { errors.size == 1 || loaded.isNotEmpty() }

        assertEquals("NO_USERID", errors.single().statusCode)
    }

    @Test
    fun aUserEventIsSentWithItsFields() {
        val user = UserModel()
        user.email = "user@example.com"
        user.mobilePhone = "+905550000000"
        SegmentifyManager.sendUserRegister(user)

        await("the user event") { eventsWith("name", "USER_OPERATIONS").isNotEmpty() }

        val event = eventsWith("name", "USER_OPERATIONS").first()
        assertEquals("user@example.com", event.get("email").asString)
        assertEquals("+905550000000", event.get("phone").asString)
    }
}
