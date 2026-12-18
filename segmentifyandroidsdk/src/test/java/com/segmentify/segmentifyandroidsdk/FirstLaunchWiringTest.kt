package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.network.NetworkCallback
import com.segmentify.segmentifyandroidsdk.network.SdkLogInterceptor
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.controller.SessionWindow
import android.os.Looper
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.model.BasketModel
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.model.NotificationType
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.CdpEventsPayload
import com.segmentify.segmentifyandroidsdk.model.UserModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.PushInteraction
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestObserver
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyUserAgent
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * End to end: the public API, the real controllers and Retrofit, with only the
 * backend replaced by a local server.
 *
 * The SDK is built from process-wide singletons and its HTTP client keeps the
 * first base URL it was configured with, so every scenario here shares one
 * server. Robolectric gives each test a fresh install (empty preferences), so
 * every scenario starts as a first launch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirstLaunchWiringTest {
    /** Nothing of the test before reaches this one, and nothing of this one the next. */
    @get:Rule
    val isolation = SdkIsolation()


    companion object {
        private val server = MockWebServer()
        private val keyRequests = CopyOnWriteArrayList<String>()
        private val events = CopyOnWriteArrayList<JsonObject>()
        private val userAgents = CopyOnWriteArrayList<String?>()

        /** How the SDK's requests ended, as it reports them; for the message of a wait that timed out. */
        private val ended = CopyOnWriteArrayList<String>()

        /** Status the server answers events with. */
        @Volatile
        private var eventStatus = 200

        /** Body the server answers events with. */
        @Volatile
        private var eventBody = "{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}"

        /** How many events the server still answers with HTTP 500 before it follows [eventStatus]. */
        private val eventsToFail = AtomicInteger(0)

        /** While set, key requests are not answered until it opens. */
        @Volatile
        private var keyGate: CountDownLatch? = null

        /** Status the server answers key requests with. */
        @Volatile
        private var keyStatus = 200

        private val productionRetryDelays = NetworkCallback.retryDelaysMillis

        @BeforeClass
        @JvmStatic
        fun startServer() {
            // Same number of retries as in production, without the seconds of waiting.
            NetworkCallback.retryDelaysMillis = productionRetryDelays.map { 1L }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path ?: ""
                    userAgents.add(request.getHeader("User-Agent"))
                    if (path.startsWith("/get/key")) {
                        keyRequests.add(path)
                        keyGate?.await(10, TimeUnit.SECONDS)
                        // A new session id for every key request: session-1, session-2, ...
                        val session = "session-${keyRequests.size}"
                        val keys = if (path.contains("count=2")) "[\"user-1\",\"$session\"]" else "[\"$session\"]"
                        return MockResponse().setResponseCode(keyStatus).setBody(keys)
                    }
                    events.add(JsonParser.parseString(request.body.readUtf8()).asJsonObject)
                    if (eventsToFail.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) {
                        return MockResponse().setResponseCode(500)
                    }
                    return MockResponse().setResponseCode(eventStatus).setBody(eventBody)
                }
            }
            server.start()
        }

        @AfterClass
        @JvmStatic
        fun stopServer() {
            server.shutdown()
            NetworkCallback.retryDelaysMillis = productionRetryDelays
        }
    }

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

    @After
    fun restoreClock() {
        SessionWindow.clock = { System.currentTimeMillis() }
        SegmentifyManager.setRequestObserver(null)
    }

    @Before
    fun reset() {
        ended.clear()
        SegmentifyManager.setRequestObserver(SegmentifyRequestObserver { record ->
            val path = record.url.substringAfter("://").substringAfter('/').substringBefore('?')
            ended.add("/$path: ${record.httpStatus ?: record.error} after ${record.durationMillis} ms")
        })
        keyRequests.clear()
        events.clear()
        userAgents.clear()
        eventStatus = 200
        eventBody = "{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}"
        keyStatus = 200
        eventsToFail.set(0)
        keyGate = null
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
        // What arrived instead says why: a failed key request gives the waiting event up with an error.
        // The queue's own state tells a key answer that never came back from one that came and sent nothing.
        val queue = com.segmentify.segmentifyandroidsdk.controller.KeyController.pendingEvents
        val state = "loaded: $loaded, errors: ${errors.map { it.message }}, key requests: $keyRequests, " +
            "id request running: ${queue.isRequesting}, events waiting for ids: ${queue.waitingCount}, " +
            "stored user id: ${SegmentifyManager.clientPreferences?.getUserId()}, events: $events"
        // A request waits fifteen seconds for its answer, as long as this wait:
        // one that got no answer is given a moment to be reported.
        val reported = ended.size
        val until = System.currentTimeMillis() + 3_000
        while (ended.size == reported && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        // What the SDK logged as an error: an event it could not send after its ids arrived is only logged.
        val logged = org.robolectric.shadows.ShadowLog.getLogs().filter { it.type == android.util.Log.ERROR }
            .map { "${it.msg}${it.throwable?.let { cause -> " ($cause)" } ?: ""}" }
        // Whether an answer is waiting on the main looper for a later time than the simulated clock shows, which idle() does not run.
        val looper = shadowOf(Looper.getMainLooper())
        val waiting = "main looper idle: ${looper.isIdle}, clock: ${android.os.SystemClock.uptimeMillis()} ms, " +
            "next task at: ${looper.nextScheduledTaskTime.toMillis()} ms, last task at: ${looper.lastScheduledTaskTime.toMillis()} ms"
        looper.runToEndOfTasks()
        // The wait has failed. What was gathered for the message let more arrive; that must not turn it into a pass.
        fail(
            "timed out waiting for $what; $state; the SDK's requests ended: $ended; the SDK logged as errors: $logged; $waiting; " +
                "after running the tasks scheduled for later the condition holds: ${condition()}"
        )
    }

    /** Gives requests that should not happen a chance to arrive. */
    private fun settle() {
        val until = System.currentTimeMillis() + 500
        while (System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun configureAndSendPageView() {
        val dataCenterUrl = server.url("/").toString().removeSuffix("/")
        SegmentifyManager.config(RuntimeEnvironment.getApplication(), "test-api-key", dataCenterUrl, "segmentify-sdk.test")
        val page = PageModel()
        page.category = "Home Page"
        SegmentifyManager.sendPageView(page, callback)
    }

    /** SFY-28787 */
    @Test
    fun pageViewSentRightAfterConfigOnFirstLaunchWaitsForTheIdsAndIsSentOnce() {
        configureAndSendPageView()

        await("the page view callback") { loaded == 1 }
        settle()

        assertEquals("key requests on first launch: $keyRequests", 1, keyRequests.size)
        assertTrue("asks for a user id and a session id: $keyRequests", keyRequests[0].contains("count=2"))
        assertEquals(1, events.size)
        assertEquals("PAGE_VIEW", events[0].get("name").asString)
        assertEquals("Home Page", events[0].get("category").asString)
        assertEquals("user-1", events[0].get("userId").asString)
        assertEquals("session-1", events[0].get("sessionId").asString)
        assertEquals(1, loaded)
        assertTrue(errors.isEmpty())
    }

    /** SFY-28788 */
    @Test
    fun serverErrorReachesTheHostAppThroughOnError() {
        eventStatus = 500

        configureAndSendPageView()

        await("the error callback") { errors.size == 1 }
        settle()

        assertEquals(1, errors.size)
        assertEquals(500, errors[0].httpStatus)
        assertEquals(0, loaded)
    }

    /** SFY-28788: the host learns why its event was given up. */
    @Test
    fun failedKeyRequestReachesTheHostAppWithItsStatus() {
        keyStatus = 503

        configureAndSendPageView()

        await("the error callback") { errors.size == 1 }
        settle()

        assertEquals(1, errors.size)
        assertEquals(503, errors[0].httpStatus)
        assertEquals(0, loaded)
        assertTrue("no event without ids: $events", events.isEmpty())
    }

    /** The backend rejects with HTTP 200; the host must still see an error. */
    @Test
    fun eventRejectedByTheBackendReachesTheHostAppWithTheReason() {
        eventBody = "{\"statusCode\":\"INVALID_EVENT\",\"timestamp\":1}"

        configureAndSendPageView()

        await("the error callback") { errors.size == 1 }
        settle()

        assertEquals("INVALID_EVENT", errors[0].statusCode)
        assertEquals(200, errors[0].httpStatus)
        assertEquals(0, loaded)
        assertEquals("a rejected event is not retried: $events", 1, events.size)
    }

    /** SFY-28912 */
    @Test
    fun keyAndEventRequestsCarryTheSdkUserAgent() {
        configureAndSendPageView()

        await("the page view callback") { loaded == 1 }

        val expected = SegmentifyUserAgent.current
        assertTrue(
            "unexpected header: $expected",
            Regex("^SegmentifySDK/" + Regex.escape(BuildConfig.SDK_VERSION) + " \\(android; Android [^;() ]+; [^;()]+\\) [^ /]+(/[^ /]+)?$").matches(expected)
        )
        assertEquals("one key request and one event: $userAgents", 2, userAgents.size)
        assertEquals(listOf<String?>(expected, expected), userAgents.toList())
    }

    /**
     * The logging interceptor must run after the one that adds the SDK's headers,
     * or the logged request shows neither User-Agent nor Origin.
     */
    @Test
    fun requestsAreLoggedWithTheHeadersTheSdkAdds() {
        configureAndSendPageView()
        await("the page view callback") { loaded == 1 }

        val interceptors = ConnectionManager.getSyncClient().interceptors

        assertTrue("logging interceptor: $interceptors", interceptors.last() is SdkLogInterceptor)
        assertEquals("one logging interceptor: $interceptors", 1, interceptors.count { it is SdkLogInterceptor })
    }

    // SFY-28789: the session ends sessionKeepSeconds after the last event.

    private var now = 1_700_000_000_000L
    private val keepMillis = 86_400_000L

    private fun useTestClock() {
        SessionWindow.clock = { now }
    }

    private fun sendPageViewAndWait(expectedEvents: Int) {
        val page = PageModel()
        page.category = "Home Page"
        SegmentifyManager.sendPageView(page, callback)
        await("event $expectedEvents") { events.size == expectedEvents }
    }

    @Test
    fun sessionIsReusedInsideTheWindowWithoutAKeyRequest() {
        useTestClock()
        configureAndSendPageView()
        await("the first event") { events.size == 1 }

        now += keepMillis - 1_000
        sendPageViewAndWait(2)
        settle()

        assertEquals("one key request: $keyRequests", 1, keyRequests.size)
        assertEquals("session-1", events[1].get("sessionId").asString)
    }

    @Test
    fun sessionIdleLongerThanTheWindowIsReplacedOnTheNextEvent() {
        useTestClock()
        configureAndSendPageView()
        await("the first event") { events.size == 1 }

        // No config() in between: an app that stays alive must rotate too.
        now += keepMillis + 1_000
        sendPageViewAndWait(2)

        assertEquals(listOf("/get/key?count=2", "/get/key?count=1"), keyRequests.map { it.replace("&", "") })
        assertEquals("session-2", events[1].get("sessionId").asString)
        assertEquals("user-1", events[1].get("userId").asString)
    }

    @Test
    fun everyEventKeepsTheSessionAlive() {
        useTestClock()
        configureAndSendPageView()
        await("the first event") { events.size == 1 }

        now += keepMillis * 8 / 10
        sendPageViewAndWait(2)
        now += keepMillis * 8 / 10
        sendPageViewAndWait(3)
        settle()

        assertEquals("one key request: $keyRequests", 1, keyRequests.size)
        assertEquals(listOf("session-1", "session-1", "session-1"), events.map { it.get("sessionId").asString })
    }

    /** Before the fix the session lasted twice the configured time, and only config() checked it. */
    @Test
    fun configAfterTheWindowStartsANewSession() {
        useTestClock()
        configureAndSendPageView()
        await("the first event") { events.size == 1 }

        now += keepMillis + 1_000
        configureAndSendPageView()
        await("the second event") { events.size == 2 }

        assertEquals("session-2", events[1].get("sessionId").asString)
    }

    @Test
    fun storedSessionWithoutAnEndIsNotUsed() {
        useTestClock()
        configureAndSendPageView()
        await("the first event") { events.size == 1 }
        SegmentifyManager.clientPreferences!!.setSavedDateforSession(0)

        sendPageViewAndWait(2)

        assertEquals("session-2", events[1].get("sessionId").asString)
    }

    /** SFY-28793: analytics calls give up within seconds, not a minute. */
    @Test
    fun requestsTimeOutAfterFifteenSeconds() {
        val client = ConnectionManager.getSyncClient()

        assertEquals(15_000, client.connectTimeoutMillis)
        assertEquals(15_000, client.readTimeoutMillis)
    }

    /** SFY-28793: includeBodies only takes effect while logging is on. */
    @Test
    fun bodiesAreLoggedOnlyWhenLoggingIsOnAndBodiesAreAskedFor() {
        SegmentifyManager.logStatus(true)
        assertFalse(SegmentifyManager.logBodies)

        SegmentifyManager.logStatus(true, includeBodies = true)
        assertTrue(SegmentifyManager.logBodies)

        SegmentifyManager.logStatus(false, includeBodies = true)
        assertFalse(SegmentifyManager.logBodies)
        SegmentifyManager.logStatus(false)
    }

    // SFY-28805: an event is what the app's model held when it was sent.

    private fun configure() {
        val dataCenterUrl = server.url("/").toString().removeSuffix("/")
        SegmentifyManager.config(RuntimeEnvironment.getApplication(), "test-api-key", dataCenterUrl, "segmentify-sdk.test")
    }

    private fun eventsNamed(name: String) = events.filter { it.get("name")?.asString == name }

    @Test
    fun anIdentityIsSentUnderTheNameTheBackendKnowsAsAnIdentify() {
        configure()

        SegmentifyManager.identityUser(CdpEventsPayload(email = "named-identity@segmentify-sdk.test"))

        await("the identity event: $events") { events.any { it.toString().contains("named-identity@segmentify-sdk.test") } }
        val event = events.single { it.toString().contains("named-identity@segmentify-sdk.test") }
        // The backend's event names have USER_IDENTIFY; any other name is read as a custom event.
        assertEquals("USER_IDENTIFY", event.get("name").asString)
    }

    @Test
    fun anEventSentAgainCarriesWhatItHeldWhenTheAppSentIt() {
        configure()
        eventsToFail.set(1)
        val page = PageModel()
        page.category = "Home Page"

        SegmentifyManager.sendPageView(page, callback)
        // The app reuses its model for the next screen.
        page.category = "Product Page"

        await("the page view callback") { loaded == 1 }
        val categories = eventsNamed("PAGE_VIEW").map { it.get("category").asString }
        assertEquals(listOf("Home Page", "Home Page"), categories)
    }

    @Test
    fun anEventThatWaitedForTheIdsCarriesWhatItHeldWhenTheAppSentIt() {
        val gate = CountDownLatch(1)
        keyGate = gate
        configure()
        val page = PageModel()
        page.category = "Home Page"

        SegmentifyManager.sendPageView(page, callback)
        page.category = "Product Page"
        settle()
        assertTrue("the event did not wait for the ids: $events", events.isEmpty())
        gate.countDown()

        await("the page view callback") { loaded == 1 }
        assertEquals(listOf("Home Page"), eventsNamed("PAGE_VIEW").map { it.get("category").asString })
    }

    @Test
    fun aBasketEventLeavesTheAppsModelAsItWas() {
        configure()
        val basket = BasketModel()
        basket.step = " ADD "
        basket.productId = "p1"
        basket.quantity = 1.0

        SegmentifyManager.sendAddOrRemoveBasket(basket)

        await("the basket event") { eventsNamed("BASKET_OPERATIONS").isNotEmpty() }
        assertEquals("add", eventsNamed("BASKET_OPERATIONS")[0].get("step").asString)
        assertEquals(" ADD ", basket.step)
    }

    @Test
    fun aUserEventLeavesTheAppsModelAsItWas() {
        configure()
        val user = UserModel()
        user.email = "user@example.com"
        user.birthDate = "1990-05-17"
        user.isRegistered = " TRUE "

        SegmentifyManager.sendUserUpdate(user)

        await("the user event") { eventsNamed("USER_OPERATIONS").isNotEmpty() }
        val sent = eventsNamed("USER_OPERATIONS")[0]
        assertEquals("17.05.1990", sent.get("birthDate").asString)
        assertEquals("true", sent.get("isRegistered").asString)
        assertEquals("1990-05-17", user.birthDate)
        assertEquals(" TRUE ", user.isRegistered)
    }

    // SFY-28805: push requests are what the app's model held when it was sent, too.

    private fun pushRequests() = events.filter { it.has("deviceToken") }

    @Test
    fun aPushSubscriptionSentAgainCarriesWhatItHeldWhenTheAppSentIt() {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))
        eventsToFail.set(1)
        val notification = NotificationModel()
        notification.type = NotificationType.PERMISSION_INFO
        notification.deviceToken = "device-token"

        SegmentifyManager.sendNotification(notification)
        // The app reuses its model.
        notification.deviceToken = "another-token"

        await("the subscription and its retry: $events") { pushRequests().size == 2 }
        assertEquals(listOf("device-token", "device-token"), pushRequests().map { it.get("deviceToken").asString })
    }

    @Test
    fun aPushRegistrationSendsTheSdkVersionWithoutWritingItToTheAppsModel() {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))
        val notification = NotificationModel()
        notification.type = NotificationType.PERMISSION_INFO
        notification.deviceToken = "registration-token"

        SegmentifyManager.sendNotification(notification)

        await("the registration: $events") { pushRequests().any { it.get("deviceToken").asString == "registration-token" } }
        val sent = pushRequests().single { it.get("deviceToken").asString == "registration-token" }
        assertEquals(BuildConfig.SDK_VERSION, sent.get("sdkVersion").asString)
        assertEquals(null, notification.sdkVersion)
    }

    // SFY-24754: what gimli stores for push buttons, as the server receives it.

    private fun register(token: String): JsonObject {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))
        val notification = NotificationModel()
        notification.type = NotificationType.PERMISSION_INFO
        notification.deviceToken = token
        SegmentifyManager.sendNotification(notification)
        await("the registration of $token: $events") { pushRequests().any { it.get("deviceToken").asString == token } }
        return pushRequests().single { it.get("deviceToken").asString == token }
    }

    @Test
    fun aRegistrationLeavesSupportsActionsOutUntilTheAppTurnsButtonsOn() {
        PushInteraction.pushActionsEnabled = null

        assertFalse(register("token-without-buttons").has("supportsActions"))
    }

    @Test
    fun aRegistrationAfterEnablePushActionsSendsSupportsActions() {
        try {
            SegmentifyManager.enablePushActions()
            assertTrue(register("token-with-buttons").get("supportsActions").asBoolean)

            SegmentifyManager.enablePushActions(false)
            assertFalse(register("token-buttons-off").get("supportsActions").asBoolean)
        } finally {
            PushInteraction.pushActionsEnabled = null
        }
    }

    @Test
    fun aButtonTapSendsItsActionIdAndABodyTapSendsNone() {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))
        fun push(instanceId: String) = SegmentifyPushPayload.from(
            mapOf(
                "instanceId" to instanceId,
                "actions" to """[{"action":"action0","title":"View","redirectUrl":"https://e.com/1"},{"action":"action1","title":"Shop","redirectUrl":"https://e.com/2"}]"""
            )
        )

        SegmentifyManager.handlePushClicked(push("push-button"), "action1")
        SegmentifyManager.handlePushClicked(push("push-body"), null)

        awaitPushAndClick("push-button")
        awaitPushAndClick("push-body")
        val button = requestsFor("push-button").single { !it.has("name") }
        assertEquals("CLICK", button.get("type").asString)
        assertEquals("action1", button.getAsJsonObject("params").get("actionId").asString)
        assertFalse(requestsFor("push-body").single { !it.has("name") }.has("params"))
        // The click event the panel counts is the same for both taps.
        assertEquals("push", requestsFor("push-button").single { it.get("name")?.asString == "INTERACTION" }.get("type").asString)
    }

    @Test
    fun aNotificationInteractionSentAgainCarriesWhatItHeldWhenTheAppSentIt() {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))
        eventsToFail.set(1)
        val notification = NotificationModel()
        notification.type = NotificationType.VIEW
        notification.instanceId = "push-1"
        notification.deviceToken = "device-token"

        SegmentifyManager.sendNotificationInteraction(notification)
        notification.instanceId = "push-2"

        await("the interaction and its retry: $events") { pushRequests().size == 2 }
        assertEquals(listOf("push-1", "push-1"), pushRequests().map { it.get("instanceId").asString })
    }

    // A clicked notification: three things happen, none of which had a test.

    private fun clicked(instanceId: String?): NotificationModel {
        val notification = NotificationModel()
        notification.type = NotificationType.CLICK
        notification.instanceId = instanceId
        notification.deviceToken = "device-token"
        return notification
    }

    /** What arrived for the campaign [instanceId]: the server and its list are shared by every test here. */
    private fun requestsFor(instanceId: String) = events.filter { it.get("instanceId")?.asString == instanceId }

    private fun awaitPushAndClick(instanceId: String) {
        await("the push interaction and the click event of $instanceId: $events") { requestsFor(instanceId).size == 2 }
    }

    // The click goes out as an interaction of type "push", not "click", so the
    // panel can tell push clicks apart (SFY-24163).
    @Test
    fun aClickedNotificationIsReportedToPushAndAsAPushInteractionOnItsCampaign() {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))

        SegmentifyManager.sendNotificationInteraction(clicked("push-9"))

        awaitPushAndClick("push-9")
        val push = requestsFor("push-9").single { it.has("deviceToken") }
        assertEquals("CLICK", push.get("type").asString)
        val click = requestsFor("push-9").single { it.get("name")?.asString == "INTERACTION" }
        assertEquals("push", click.get("type").asString)
        assertEquals("push-9", click.get("interactionId").asString)
    }

    @Test
    fun aClickedNotificationWithItsOwnInteractionIdSendsThatId() {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))
        val notification = clicked("push-11")
        notification.interactionId = "variant-2"

        SegmentifyManager.sendNotificationInteraction(notification)

        awaitPushAndClick("push-11")
        val click = requestsFor("push-11").single { it.get("name")?.asString == "INTERACTION" }
        assertEquals("push", click.get("type").asString)
        assertEquals("variant-2", click.get("interactionId").asString)
    }

    @Test
    fun aClickedNotificationIsRememberedAsTheCampaignThatBroughtTheUserIn() {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))

        SegmentifyManager.sendNotificationInteraction(clicked("push-10"))

        // Where the app reads it for its campaign links.
        assertEquals("push-10", SegmentifyManager.getTrackingParameters().utm_campaign)
        // So that nothing of this test arrives during the next one.
        awaitPushAndClick("push-10")
    }

    @Test
    fun aClickedNotificationWithoutItsCampaignSendsNothing() {
        configure()
        SegmentifyManager.setPushConfig(server.url("/").toString().removeSuffix("/"))
        val before = events.size
        val page = PageModel()
        page.category = "After The Click"

        SegmentifyManager.sendNotificationInteraction(clicked(null))
        // Requests are sent in order, so once this one arrived the click's would have too.
        SegmentifyManager.sendPageView(page, callback)

        await("the page view: $events") { events.any { it.get("category")?.asString == "After The Click" } }
        val arrived = events.drop(before)
        assertTrue(arrived.toString(), arrived.none { it.has("deviceToken") || it.get("name")?.asString == "INTERACTION" })
    }
}
