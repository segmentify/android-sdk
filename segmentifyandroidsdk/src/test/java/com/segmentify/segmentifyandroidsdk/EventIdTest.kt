package com.segmentify.segmentifyandroidsdk

import android.os.Looper
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.model.BannerGroupViewModel
import com.segmentify.segmentifyandroidsdk.model.BasketModel
import com.segmentify.segmentifyandroidsdk.model.CdpEventsPayload
import com.segmentify.segmentifyandroidsdk.model.CheckoutModel
import com.segmentify.segmentifyandroidsdk.model.ProductModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.network.NetworkCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * SFY-30719: every event carries an `eventId`, a new one for each event and
 * the same one on each retry of it.
 *
 * The backend drops a basket or checkout event whose id it has already seen,
 * whatever its step. Two events under one id would lose the second one, which
 * for a checkout is the purchase; a retry under a new id would count twice.
 *
 * Every case goes through the public API and reads what the server received.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventIdTest {
    /** Nothing of the test before reaches this one, and nothing of this one the next. */
    @get:Rule
    val isolation = SdkIsolation()

    companion object {
        private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

        private val server = MockWebServer()
        private val events = CopyOnWriteArrayList<JsonObject>()

        /** How many events the server still answers with HTTP 500. */
        private val eventsToFail = AtomicInteger(0)

        /** While set, key requests are not answered until it opens. */
        @Volatile
        private var keyGate: CountDownLatch? = null

        /** What the server answers a banner group view with. */
        @Volatile
        private var bannerGroupAnswer = "{}"

        private const val EMPTY_ANSWER = "{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}"

        private val productionRetryDelays = NetworkCallback.retryDelaysMillis

        @BeforeClass
        @JvmStatic
        fun startServer() {
            // Same number of retries as in production, without the seconds of waiting.
            NetworkCallback.retryDelaysMillis = productionRetryDelays.map { 1L }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path ?: ""
                    if (path.startsWith("/get/key")) {
                        keyGate?.await(10, TimeUnit.SECONDS)
                        return MockResponse().setBody(if (path.contains("count=2")) "[\"user-1\",\"session-1\"]" else "[\"session-1\"]")
                    }
                    val event = JsonParser.parseString(request.body.readUtf8()).asJsonObject
                    events.add(event)
                    if (eventsToFail.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) {
                        return MockResponse().setResponseCode(500)
                    }
                    return MockResponse().setBody(if (event.get("name")?.asString == "BANNER_GROUP_VIEW") bannerGroupAnswer else EMPTY_ANSWER)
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

    private val callback = object : SegmentifyCallback<ArrayList<RecommendationModel>> {
        override fun onDataLoaded(data: ArrayList<RecommendationModel>) {}
        override fun onError(error: SegmentifyException) {}
    }

    @Before
    fun reset() {
        events.clear()
        eventsToFail.set(0)
        keyGate = null
        bannerGroupAnswer = EMPTY_ANSWER
    }

    @After
    fun openTheGate() {
        keyGate?.countDown()
    }

    private fun configure() {
        val dataCenterUrl = server.url("/").toString().removeSuffix("/")
        SegmentifyManager.config(RuntimeEnvironment.getApplication(), "test-api-key", dataCenterUrl, "segmentify-sdk.test")
    }

    /** Waits until [count] events arrived, and a little longer for any that should not. */
    private fun received(count: Int): List<JsonObject> {
        val deadline = System.currentTimeMillis() + 15_000
        while (events.size < count && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        val until = System.currentTimeMillis() + 300
        while (System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertEquals("events received: $events", count, events.size)
        return events.toList()
    }

    /** The event's id, once it is known to be one the backend accepts. */
    private fun id(event: JsonObject): String {
        val id = event.get("eventId")?.asString
        assertTrue("not a lower-case UUID: $id in $event", id != null && uuid.matches(id))
        return id.orEmpty()
    }

    private fun product(): ProductModel {
        val product = ProductModel()
        product.productId = "p1"
        product.price = 10.0
        product.quantity = 1.0
        return product
    }

    private fun basket(): BasketModel {
        val basket = BasketModel()
        basket.step = "add"
        basket.productId = "p1"
        basket.quantity = 1.0
        basket.price = 10.0
        return basket
    }

    /** The checkout as the SDK's guide shows it: one model for all four steps. */
    @Test
    fun everyStepOfACheckoutSentFromOneModelHasItsOwnId() {
        configure()
        val checkout = CheckoutModel()
        checkout.totalPrice = 10.0
        checkout.productList = arrayListOf(product())

        SegmentifyManager.sendViewBasket(checkout, callback)
        SegmentifyManager.sendCustomerInformation(checkout, callback)
        SegmentifyManager.sendPaymentInformation(checkout, callback)
        checkout.orderNo = "order-1"
        SegmentifyManager.sendPurchase(checkout, callback)

        val received = received(4)
        assertEquals(setOf("view-basket", "customer-info", "payment-info", "purchase"), received.map { it.get("step").asString }.toSet())
        assertEquals("ids: ${received.map { id(it) }}", 4, received.map { id(it) }.toSet().size)
    }

    @Test
    fun theProductsInsideAnEventHaveNoIdOfTheirOwn() {
        configure()
        val checkout = CheckoutModel()
        checkout.totalPrice = 10.0
        checkout.productList = arrayListOf(product())

        SegmentifyManager.sendViewBasket(checkout, callback)

        val event = received(1).single()
        id(event)
        val products = event.getAsJsonArray("productList")
        assertEquals(1, products.size())
        assertFalse(products.toString(), products[0].asJsonObject.has("eventId"))
    }

    @Test
    fun aBasketModelSentTwiceIsTwoEvents() {
        configure()
        val basket = basket()

        SegmentifyManager.sendAddOrRemoveBasket(basket)
        SegmentifyManager.sendAddOrRemoveBasket(basket)

        assertEquals(2, received(2).map { id(it) }.toSet().size)
    }

    @Test
    fun everyRetryOfAnEventKeepsItsId() {
        configure()
        eventsToFail.set(3)
        val basket = basket()

        SegmentifyManager.sendAddOrRemoveBasket(basket)

        val received = received(4)
        assertEquals("ids: ${received.map { id(it) }}", 1, received.map { id(it) }.toSet().size)
    }

    @Test
    fun eventsThatWaitedForTheIdsHaveTheirOwnId() {
        val gate = CountDownLatch(1)
        keyGate = gate
        configure()
        val basket = basket()

        SegmentifyManager.sendAddOrRemoveBasket(basket)
        SegmentifyManager.sendAddOrRemoveBasket(basket)
        assertTrue("sent without waiting for the ids: $events", events.isEmpty())
        gate.countDown()

        assertEquals(2, received(2).map { id(it) }.toSet().size)
    }

    /** The backend asks for the banners, and the SDK answers with a second event. */
    @Test
    fun theInternalBannerGroupIsAnotherEventThanTheViewItFollows() {
        configure()
        bannerGroupAnswer = "{\"statusCode\":\"SUCCESS\",\"responses\":[[{\"type\":\"sendBannerDetails\"}]]}"
        val group = BannerGroupViewModel()
        group.group = "hero"

        SegmentifyManager.sendBannerGroupViewEvent(group)

        val received = received(2)
        assertEquals(listOf("BANNER_GROUP_VIEW", "INTERNAL_BANNER_GROUP"), received.map { it.get("name").asString })
        assertEquals(2, received.map { id(it) }.toSet().size)
    }

    @Test
    fun aCdpEventHasAnId() {
        configure()

        SegmentifyManager.identityUser(CdpEventsPayload(email = "event-id@segmentify-sdk.test"))

        id(received(1).single())
    }
}
