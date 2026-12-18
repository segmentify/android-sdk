package com.segmentify.segmentifyandroidsdk

import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.controller.CouponController
import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult
import com.segmentify.segmentifyandroidsdk.model.CouponCampaign
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.network.NetworkCallback
import com.segmentify.segmentifyandroidsdk.network.RequestObserverInterceptor
import com.segmentify.segmentifyandroidsdk.network.SdkLogInterceptor
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestObserver
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

/**
 * SFY-28188: the coupon campaigns of event answers, and claiming a coupon,
 * end to end through the public API with only the backend replaced.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClaimCouponTest {
    /** Nothing of the test before reaches this one, and nothing of this one the next. */
    @get:Rule
    val isolation = SdkIsolation()

    /** One request to a coupon endpoint as the server received it. */
    class CouponRequest(val path: String, val body: JsonObject, val origin: String?, val userAgent: String?)

    companion object {
        private const val ORIGIN = "segmentify-sdk.test"
        private const val API_KEY = "test-api-key"

        private val server = MockWebServer()
        private val productionRetryDelays = NetworkCallback.retryDelaysMillis

        private val couponRequests = CopyOnWriteArrayList<CouponRequest>()

        /** The answers to the next coupon requests, in order; LOSE once it is empty. */
        private val couponAnswers = CopyOnWriteArrayList<MockResponse>()

        /** While set, every coupon request is cut off without an answer. */
        @Volatile
        private var dropCouponRequests = false

        /** Body the server answers events with. */
        @Volatile
        private var eventBody = "{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}"

        /** While set, key requests are not answered until it opens. */
        @Volatile
        private var keyGate: CountDownLatch? = null

        @BeforeClass
        @JvmStatic
        fun startServer() {
            NetworkCallback.retryDelaysMillis = productionRetryDelays.map { 1L }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path ?: ""
                    if (path.startsWith("/get/key")) {
                        keyGate?.await(10, TimeUnit.SECONDS)
                        return MockResponse().setBody(if (path.contains("count=2")) "[\"user-1\",\"session-1\"]" else "[\"session-1\"]")
                    }
                    if (path.startsWith("/coupon/")) {
                        couponRequests.add(
                            CouponRequest(
                                path,
                                JsonParser.parseString(request.body.readUtf8()).asJsonObject,
                                request.getHeader("Origin"),
                                request.getHeader("User-Agent")
                            )
                        )
                        if (dropCouponRequests) {
                            return MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                        }
                        return if (couponAnswers.isEmpty()) answer("{\"result\":\"LOSE\"}") else couponAnswers.removeAt(0)
                    }
                    request.body.readUtf8()
                    return MockResponse().setBody(eventBody)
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

        private fun answer(json: String) = MockResponse().setBody(json)
    }

    private val results = CopyOnWriteArrayList<ClaimCouponResult>()
    private val resultsOnMainThread = CopyOnWriteArrayList<Boolean>()
    private val heardCampaigns = CopyOnWriteArrayList<List<CouponCampaign>>()
    private var loaded = 0

    private val recommendations = object : SegmentifyCallback<ArrayList<RecommendationModel>> {
        override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
            loaded++
        }

        override fun onError(error: SegmentifyException) {}
    }

    @Before
    fun configure() {
        couponRequests.clear()
        couponAnswers.clear()
        dropCouponRequests = false
        eventBody = "{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}"
        keyGate = null
        ShadowLog.clear()
        val dataCenterUrl = server.url("/").toString().removeSuffix("/")
        SegmentifyManager.config(RuntimeEnvironment.getApplication(), API_KEY, dataCenterUrl, ORIGIN)
        SegmentifyManager.setCouponCampaignListener { heardCampaigns.add(it) }
        await("the user id and session id") {
            SegmentifyManager.clientPreferences?.getUserId() == "user-1" && SegmentifyManager.clientPreferences?.getSessionId() == "session-1"
        }
    }

    @After
    fun restore() {
        keyGate?.countDown()
        keyGate = null
        SegmentifyManager.setCouponCampaignListener(null)
        SegmentifyManager.setRequestObserver(null)
        SegmentifyManager.logStatus(false)
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what; coupon requests: ${couponRequests.map { it.path }}, results: $results", condition())
    }

    /** Gives requests and callbacks that should not happen a chance to arrive. */
    private fun settle() {
        val until = System.currentTimeMillis() + 500
        while (System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    /** Claims [token], waits for the one answer and returns it. */
    private fun claim(token: String = "claim-token-1"): ClaimCouponResult {
        SegmentifyManager.claimCoupon(token, "eng_1") { result ->
            resultsOnMainThread.add(Looper.myLooper() == Looper.getMainLooper())
            results.add(result)
        }
        await("the claim's answer") { results.isNotEmpty() }
        settle()
        assertEquals("one answer: $results", 1, results.size)
        return results[0]
    }

    private fun expired() = answer("{\"result\":\"UNAVAILABLE\",\"reason\":\"TOKEN_EXPIRED\"}")

    // The claim request.

    @Test
    fun aClaimIsOnePostWithTheTokenTheIdsTheOriginAndTheSdkUserAgent() {
        claim("claim-token-1")

        assertEquals(1, couponRequests.size)
        val request = couponRequests[0]
        assertEquals("/coupon/claim/v1.json?apiKey=$API_KEY", request.path)
        assertEquals("claim-token-1", request.body.get("token").asString)
        assertEquals("user-1", request.body.get("userId").asString)
        assertEquals("session-1", request.body.get("sessionId").asString)
        assertEquals("only token, userId and sessionId: ${request.body}", 3, request.body.size())
        assertEquals(ORIGIN, request.origin)
        assertTrue("user agent: ${request.userAgent}", request.userAgent?.startsWith("SegmentifySDK/") == true)
        assertEquals(listOf(true), resultsOnMainThread.toList())
    }

    @Test
    fun aWinCarriesTheCoupon() {
        couponAnswers.add(
            answer(
                "{\"result\":\"WIN\",\"sliceId\":\"slice-2\",\"code\":\"WIN-CODE-1\",\"couponUrl\":\"https://shop.example.com/c\"," +
                    "\"description\":\"10% off\",\"expiresAt\":1767225599000}"
            )
        )

        val result = claim()

        assertEquals(ClaimCouponResult.WIN, result.result)
        assertEquals("slice-2", result.sliceId)
        assertEquals("WIN-CODE-1", result.code)
        assertEquals("https://shop.example.com/c", result.couponUrl)
        assertEquals("10% off", result.description)
        assertEquals(1767225599000L, result.expiresAt)
        assertNull(result.fallbackText)
    }

    @Test
    fun aLoseCarriesNoCoupon() {
        couponAnswers.add(answer("{\"result\":\"LOSE\"}"))

        val result = claim()

        assertEquals(ClaimCouponResult.LOSE, result.result)
        assertNull(result.code)
        assertNull(result.sliceId)
        assertNull(result.couponUrl)
        assertNull(result.description)
        assertNull(result.expiresAt)
        assertNull(result.fallbackText)
    }

    @Test
    fun unavailableComesWithTheFallbackTextAndNoRefresh() {
        couponAnswers.add(answer("{\"result\":\"UNAVAILABLE\"}"))

        val result = claim()

        assertEquals(ClaimCouponResult.UNAVAILABLE, result.result)
        assertEquals("Offer not available", result.fallbackText)
        assertEquals(ClaimCouponResult.OFFER_NOT_AVAILABLE_TEXT, result.fallbackText)
        assertNull(result.code)
        assertEquals(1, couponRequests.size)
    }

    @Test
    fun fallbackTextIsOnlyForUnavailable() {
        assertEquals("Offer not available", ClaimCouponResult(ClaimCouponResult.UNAVAILABLE).fallbackText)
        assertNull(ClaimCouponResult(ClaimCouponResult.WIN, code = "C").fallbackText)
        assertNull(ClaimCouponResult(ClaimCouponResult.LOSE).fallbackText)
    }

    // Failures are UNAVAILABLE.

    @Test
    fun aServerErrorIsUnavailableAndNotRetried() {
        couponAnswers.add(MockResponse().setResponseCode(500).setBody("{\"result\":\"WIN\",\"code\":\"X\"}"))

        val result = claim()

        assertEquals(ClaimCouponResult.UNAVAILABLE, result.result)
        assertEquals(1, couponRequests.size)
    }

    @Test
    fun anUnreadableAnswerIsUnavailable() {
        couponAnswers.add(answer("<html>not json</html>"))

        assertEquals(ClaimCouponResult.UNAVAILABLE, claim().result)
    }

    @Test
    fun anUnknownResultIsUnavailable() {
        couponAnswers.add(answer("{\"result\":\"MAYBE\"}"))

        assertEquals(ClaimCouponResult.UNAVAILABLE, claim().result)
    }

    @Test
    fun aClaimWithoutAnAnswerIsUnavailable() {
        dropCouponRequests = true

        val result = claim()

        assertEquals(ClaimCouponResult.UNAVAILABLE, result.result)
        assertTrue(couponRequests.isNotEmpty())
        assertEquals(listOf(true), resultsOnMainThread.toList())
    }

    @Test
    fun withoutTheIdsTheClaimIsUnavailableWithoutARequest() {
        val gate = CountDownLatch(1)
        keyGate = gate
        // Forgets the ids; the key request for new ones waits at the gate.
        SegmentifyManager.resetIdentity()

        val result = claim()
        gate.countDown()

        assertEquals(ClaimCouponResult.UNAVAILABLE, result.result)
        assertTrue("no coupon request: ${couponRequests.map { it.path }}", couponRequests.isEmpty())
        assertEquals(listOf(true), resultsOnMainThread.toList())
    }

    // An expired token is renewed once.

    @Test
    fun anExpiredTokenIsRefreshedOnceAndClaimedAgainWithTheNewToken() {
        couponAnswers.add(expired())
        couponAnswers.add(answer("{\"result\":\"TOKEN\",\"claimToken\":\"claim-token-2\"}"))
        couponAnswers.add(answer("{\"result\":\"WIN\",\"code\":\"WIN-CODE-2\"}"))

        val result = claim("claim-token-1")

        assertEquals(ClaimCouponResult.WIN, result.result)
        assertEquals("WIN-CODE-2", result.code)
        assertEquals(
            listOf("/coupon/claim/v1.json?apiKey=$API_KEY", "/coupon/claim-token/v1.json?apiKey=$API_KEY", "/coupon/claim/v1.json?apiKey=$API_KEY"),
            couponRequests.map { it.path }
        )
        assertEquals(listOf("claim-token-1", "claim-token-1", "claim-token-2"), couponRequests.map { it.body.get("token").asString })
        val refresh = couponRequests[1]
        assertEquals("user-1", refresh.body.get("userId").asString)
        assertEquals("session-1", refresh.body.get("sessionId").asString)
        assertEquals(ORIGIN, refresh.origin)
        assertTrue("user agent: ${refresh.userAgent}", refresh.userAgent?.startsWith("SegmentifySDK/") == true)
    }

    @Test
    fun aTokenThatExpiresAgainIsUnavailableAfterExactlyThreeRequests() {
        couponAnswers.add(expired())
        couponAnswers.add(answer("{\"result\":\"TOKEN\",\"claimToken\":\"claim-token-2\"}"))
        couponAnswers.add(expired())
        couponAnswers.add(answer("{\"result\":\"TOKEN\",\"claimToken\":\"claim-token-3\"}"))

        val result = claim()

        assertEquals(ClaimCouponResult.UNAVAILABLE, result.result)
        assertEquals(ClaimCouponResult.OFFER_NOT_AVAILABLE_TEXT, result.fallbackText)
        assertEquals("never a second refresh: ${couponRequests.map { it.path }}", 3, couponRequests.size)
    }

    @Test
    fun aRefusedRefreshIsUnavailable() {
        couponAnswers.add(expired())
        couponAnswers.add(answer("{\"result\":\"UNAVAILABLE\"}"))

        val result = claim()

        assertEquals(ClaimCouponResult.UNAVAILABLE, result.result)
        assertEquals(listOf("/coupon/claim/v1.json", "/coupon/claim-token/v1.json"), couponRequests.map { it.path.substringBefore('?') })
    }

    // Nothing of a claim is logged.

    @Test
    fun noClaimTokenCodeOrBodyIsLoggedOrObservedEvenWithBodyLogging() {
        val observed = CopyOnWriteArrayList<SegmentifyRequestRecord>()
        SegmentifyManager.setRequestObserver(SegmentifyRequestObserver { observed.add(it) })
        SegmentifyManager.logStatus(true, includeBodies = true)
        // OkHttp's log on the JVM, where its HttpLoggingInterceptor writes outside Android.
        val okHttpLog = CopyOnWriteArrayList<String>()
        val okHttpLogger = Logger.getLogger(OkHttpClient::class.java.name)
        val handler = object : Handler() {
            override fun publish(record: LogRecord) {
                okHttpLog.add(record.message.orEmpty())
            }

            override fun flush() {}
            override fun close() {}
        }
        okHttpLogger.addHandler(handler)
        try {
            couponAnswers.add(expired())
            couponAnswers.add(answer("{\"result\":\"TOKEN\",\"claimToken\":\"secret-renewed-token\"}"))
            couponAnswers.add(answer("{\"result\":\"WIN\",\"code\":\"SECRET-CODE-9\"}"))

            val result = claim("secret-claim-token")
            assertEquals("SECRET-CODE-9", result.code)
            assertFalse("the result does not print its code: $result", result.toString().contains("SECRET-CODE-9"))
        } finally {
            okHttpLogger.removeHandler(handler)
        }

        val logged = ShadowLog.getLogs().map { it.msg + " " + it.throwable } + okHttpLog
        for (secret in listOf("secret-claim-token", "secret-renewed-token", "SECRET-CODE-9", "session-1", "/coupon/")) {
            assertTrue("$secret was logged: ${logged.filter { it.contains(secret) }}", logged.none { it.contains(secret) })
        }
        assertTrue("the request observer saw a coupon request: ${observed.map { it.url }}", observed.none { it.url.contains("/coupon/") })
        val interceptors = ConnectionManager.getCouponClient().interceptors + ConnectionManager.getCouponClient().networkInterceptors
        assertTrue(
            "the coupon client logs or observes: $interceptors",
            interceptors.none { it is SdkLogInterceptor || it is RequestObserverInterceptor }
        )
    }

    // Coupon campaigns of event answers.

    private fun sendPageView() {
        val page = PageModel()
        page.category = "Home Page"
        SegmentifyManager.sendPageView(page, recommendations)
    }

    private val answerWithCampaigns = "{\"statusCode\":\"SUCCESS\",\"responses\":[[]],\"campaigns\":[[" +
        "{\"instanceId\":\"eng_wheel\",\"type\":\"POP_UP_BANNER_WHEEL\",\"claimToken\":\"token-wheel\"}," +
        "{\"instanceId\":\"eng_popup\",\"type\":\"POPUP_BANNER\"}," +
        "{\"instanceId\":\"eng_blank\",\"type\":\"POPUP_BANNER\",\"claimToken\":\"  \"}" +
        "],[" +
        "{\"instanceId\":\"eng_countdown\",\"type\":\"POP_UP_BANNER_COUNTDOWN\",\"claimToken\":\"token-countdown\"}" +
        "]]}"

    @Test
    fun theCouponCampaignsOfAnEventAnswerReachTheListenerAndTheEventsCallbackStaysAsItWas() {
        eventBody = answerWithCampaigns

        sendPageView()

        await("the coupon campaigns") { heardCampaigns.isNotEmpty() }
        await("the page view callback") { loaded == 1 }
        settle()
        assertEquals("once per answer", 1, heardCampaigns.size)
        assertEquals(
            listOf(
                CouponCampaign("eng_wheel", "POP_UP_BANNER_WHEEL", "token-wheel"),
                CouponCampaign("eng_countdown", "POP_UP_BANNER_COUNTDOWN", "token-countdown")
            ),
            heardCampaigns[0]
        )
        assertEquals(1, loaded)
    }

    @Test
    fun theCouponCampaignsOfAnEventWithoutACallbackReachTheListener() {
        eventBody = answerWithCampaigns

        SegmentifyManager.sendImpression("scn_1", "static")

        await("the coupon campaigns") { heardCampaigns.isNotEmpty() }
        assertEquals(listOf("eng_wheel", "eng_countdown"), heardCampaigns[0].map { it.instanceId })
    }

    @Test
    fun anAnswerWithoutCouponCampaignsDoesNotCallTheListener() {
        eventBody = "{\"statusCode\":\"SUCCESS\",\"responses\":[[]],\"campaigns\":[[{\"instanceId\":\"eng_popup\",\"type\":\"POPUP_BANNER\"}]]}"

        sendPageView()

        await("the page view callback") { loaded == 1 }
        settle()
        assertTrue("listener called with: $heardCampaigns", heardCampaigns.isEmpty())
    }

    @Test
    fun campaignsThatAreNotObjectsAreSkipped() {
        val campaigns = JsonParser.parseString("[[1, \"x\", null, {\"instanceId\":\"eng_1\",\"claimToken\":\"t\"}], {\"claimToken\":7}]")

        assertEquals(listOf(CouponCampaign("eng_1", null, "t")), CouponController.couponCampaigns(campaigns))
    }

    // The clipboard.

    @Test
    fun copyCouponCodePutsTheCodeOnTheClipboard() {
        SegmentifyManager.copyCouponCode("WIN-CODE-3")

        val clipboard = RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("WIN-CODE-3", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }
}
