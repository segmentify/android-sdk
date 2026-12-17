package com.segmentify.segmentifyandroidsdk

import android.os.Looper
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.model.BannerGroupViewModel
import com.segmentify.segmentifyandroidsdk.model.BannerOperationsModel
import com.segmentify.segmentifyandroidsdk.model.BasketModel
import com.segmentify.segmentifyandroidsdk.model.CheckoutModel
import com.segmentify.segmentifyandroidsdk.model.CustomEventModel
import com.segmentify.segmentifyandroidsdk.model.InteractionModel
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.ProductModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.model.SearchPageModel
import com.segmentify.segmentifyandroidsdk.model.SearchResponseModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedPageModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedResponseModel
import com.segmentify.segmentifyandroidsdk.model.SegmentifyObject
import com.segmentify.segmentifyandroidsdk.model.UserModel
import com.segmentify.segmentifyandroidsdk.model.WishlistModel
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.AfterClass
import org.junit.Assert.assertEquals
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

/**
 * SFY-28805: what the SDK decides about an event (its name, its step or type,
 * the banners the user clicked) is sent with the event and not written into
 * the model the app handed over.
 *
 * Every case sends a model through the public API and compares the model
 * before and after, and checks the body the server received.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppModelsStayUntouchedTest {
    /** Nothing of the test before reaches this one, and nothing of this one the next. */
    @get:Rule
    val isolation = SdkIsolation()


    companion object {
        private val server = MockWebServer()
        private val events = CopyOnWriteArrayList<JsonObject>()

        @BeforeClass
        @JvmStatic
        fun startServer() {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path ?: ""
                    if (path.startsWith("/get/key")) {
                        return MockResponse().setBody(if (path.contains("count=2")) "[\"user-1\",\"session-1\"]" else "[\"session-1\"]")
                    }
                    events.add(JsonParser.parseString(request.body.readUtf8()).asJsonObject)
                    return MockResponse().setBody("{\"statusCode\":\"SUCCESS\",\"responses\":[[]]}")
                }
            }
            server.start()
        }

        @AfterClass
        @JvmStatic
        fun stopServer() {
            server.shutdown()
        }
    }

    private val recommendations = object : SegmentifyCallback<ArrayList<RecommendationModel>> {
        override fun onDataLoaded(data: ArrayList<RecommendationModel>) {}
        override fun onError(error: SegmentifyException) {}
    }

    @Before
    fun configure() {
        events.clear()
        SegmentifyManager.clickedBanners = java.util.LinkedList()
        val dataCenterUrl = server.url("/").toString().removeSuffix("/")
        SegmentifyManager.config(RuntimeEnvironment.getApplication(), "test-api-key", dataCenterUrl, "segmentify-sdk.test")
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what; received: $events", condition())
    }

    /**
     * Sends [model] with [send], waits for an event marked [marker] and returns
     * its body. Fails when the model is not what it was before the call.
     */
    private fun <M : SegmentifyObject> sent(model: M, marker: String, send: (M) -> Unit): JsonObject {
        model.pageUrl = marker
        val before = Gson().toJson(model)

        send(model)

        await("the event $marker") { events.any { it.get("pageUrl")?.asString == marker } }
        assertEquals("the app's model was changed", before, Gson().toJson(model))
        return events.first { it.get("pageUrl")?.asString == marker }
    }

    private fun JsonObject.text(name: String): String? = get(name)?.asString

    private fun product(): ProductModel {
        val product = ProductModel()
        product.productId = "p1"
        product.title = "Product 1"
        product.url = "https://shop.test/p1"
        product.image = "https://shop.test/p1.png"
        product.category = "Shoes"
        product.price = 10.0
        return product
    }

    private fun checkout(): CheckoutModel {
        val checkout = CheckoutModel()
        checkout.totalPrice = 10.0
        checkout.productList = arrayListOf(product())
        return checkout
    }

    private fun interaction(): InteractionModel {
        val interaction = InteractionModel()
        interaction.instanceId = "scn_1"
        interaction.interactionId = "act_1"
        return interaction
    }

    private fun user(): UserModel {
        val user = UserModel()
        user.email = "user@example.com"
        return user
    }

    private fun banner(): BannerOperationsModel {
        val banner = BannerOperationsModel()
        banner.title = "Sale"
        banner.group = "hero"
        banner.order = 1
        return banner
    }

    @Test
    fun pageView() {
        val page = PageModel()
        page.category = "Home Page"

        val body = sent(page, "page-view") { SegmentifyManager.sendPageView(it, recommendations) }

        assertEquals("PAGE_VIEW", body.text("name"))
    }

    @Test
    fun searchPageView() {
        val search = SearchPageModel()
        search.query = "shoes"
        val callback = object : SegmentifyCallback<SearchResponseModel> {
            override fun onDataLoaded(data: SearchResponseModel) {}
            override fun onError(error: SegmentifyException) {}
        }

        val body = sent(search, "search") { SegmentifyManager.sendSearchPageView(it, callback) }

        assertEquals("SEARCH", body.text("name"))
    }

    @Test
    fun facetedSearchPageView() {
        val search = SearchFacetedPageModel()
        search.query = "shoes"
        val callback = object : SegmentifyCallback<SearchFacetedResponseModel> {
            override fun onDataLoaded(data: SearchFacetedResponseModel) {}
            override fun onError(error: SegmentifyException) {}
        }

        val body = sent(search, "faceted-search") { SegmentifyManager.sendFacetedSearchPageView(it, callback) }

        assertEquals("SEARCH", body.text("name"))
        assertEquals("faceted", body.text("type"))
        assertEquals("keyword", body.text("trigger"))
        assertEquals("shoes", body.text("query"))
    }

    @Test
    fun customEvent() {
        val custom = CustomEventModel()
        custom.type = "wishlist"

        val body = sent(custom, "custom") { SegmentifyManager.sendCustomEvent(it, recommendations) }

        assertEquals("CUSTOM_EVENT", body.text("name"))
        assertEquals("wishlist", body.text("type"))
    }

    @Test
    fun productViewCarriesTheClickedBanners() {
        SegmentifyManager.sendBannerClickEvent(banner())

        val body = sent(product(), "product-view") { SegmentifyManager.sendProductView(it, recommendations) }

        assertEquals("PRODUCT_VIEW", body.text("name"))
        assertEquals("hero", body.getAsJsonArray("activeBanners")[0].asJsonObject.text("group"))
    }

    @Test
    fun checkoutSteps() {
        val steps = listOf<Pair<String, (CheckoutModel) -> Unit>>(
            "customer-info" to { SegmentifyManager.sendCustomerInformation(it, recommendations) },
            "view-basket" to { SegmentifyManager.sendViewBasket(it, recommendations) },
            "payment-info" to { SegmentifyManager.sendPaymentInformation(it, recommendations) },
            "purchase" to { SegmentifyManager.sendPurchase(it, recommendations) }
        )

        for ((step, send) in steps) {
            val body = sent(checkout(), "checkout-$step", send)

            assertEquals("CHECKOUT", body.text("name"))
            assertEquals(step, body.text("step"))
        }
    }

    @Test
    fun purchaseCarriesTheClickedBanners() {
        SegmentifyManager.sendBannerClickEvent(banner())

        val body = sent(checkout(), "purchase-banners") { SegmentifyManager.sendPurchase(it, recommendations) }

        assertEquals("hero", body.getAsJsonArray("activeBanners")[0].asJsonObject.text("group"))
    }

    // The fork's wishlist event (SFY-25393), sent through the shared queue since the upstream merge (SFY-28188).
    @Test
    fun wishlistCarriesItsStepAndTheClickedBanners() {
        SegmentifyManager.sendBannerClickEvent(banner())
        val wishlist = WishlistModel()
        wishlist.step = "add"
        wishlist.productId = "p1"

        val body = sent(wishlist, "wishlist") { SegmentifyManager.sendWishlist(it) }

        assertEquals("WISHLIST", body.text("name"))
        assertEquals("add", body.text("step"))
        assertEquals("p1", body.text("productId"))
        assertEquals("hero", body.getAsJsonArray("activeBanners")[0].asJsonObject.text("group"))
    }

    @Test
    fun wishlistViewFavoritesSendsTheList() {
        val wishlist = WishlistModel()
        wishlist.step = "view-favorites"
        wishlist.favoritesList = listOf("p1", "p2")

        val body = sent(wishlist, "wishlist-favorites") { SegmentifyManager.sendWishlist(it) }

        assertEquals("WISHLIST", body.text("name"))
        assertEquals("view-favorites", body.text("step"))
        assertEquals(listOf("p1", "p2"), body.getAsJsonArray("favoritesList").map { it.asString })
    }

    @Test
    fun basketCarriesTheClickedBanners() {
        SegmentifyManager.sendBannerClickEvent(banner())
        val basket = BasketModel()
        basket.step = "add"
        basket.productId = "p1"
        basket.quantity = 1.0

        val body = sent(basket, "basket") { SegmentifyManager.sendAddOrRemoveBasket(it) }

        assertEquals("BASKET_OPERATIONS", body.text("name"))
        assertEquals("hero", body.getAsJsonArray("activeBanners")[0].asJsonObject.text("group"))
    }

    @Test
    fun interactions() {
        val types = listOf<Pair<String, (InteractionModel) -> Unit>>(
            "impression" to { SegmentifyManager.sendImpression(it) },
            "widget-view" to { SegmentifyManager.sendWidgetView(it) },
            "click" to { SegmentifyManager.sendClickView(it) },
            "search" to { SegmentifyManager.sendSearchClickView(it) }
        )

        for ((type, send) in types) {
            val body = sent(interaction(), "interaction-$type", send)

            assertEquals("INTERACTION", body.text("name"))
            assertEquals(type, body.text("type"))
        }
    }

    @Test
    fun userOperations() {
        val steps = listOf<Pair<String, (UserModel) -> Unit>>(
            "signup" to { SegmentifyManager.sendUserRegister(it) },
            "signin" to { SegmentifyManager.sendUserLogin(it) },
            "update" to { SegmentifyManager.sendUserUpdate(it) },
            "delete_last_search" to { SegmentifyManager.clearLastSearchHistory(it) }
        )

        for ((step, send) in steps) {
            val body = sent(user(), "user-$step", send)

            assertEquals("USER_OPERATIONS", body.text("name"))
            assertEquals(step, body.text("step"))
        }
    }

    @Test
    fun bannerOperations() {
        val types = listOf<Pair<String, (BannerOperationsModel) -> Unit>>(
            "impression" to { SegmentifyManager.sendBannerImpressionEvent(it) },
            "click" to { SegmentifyManager.sendBannerClickEvent(it) },
            "update" to { SegmentifyManager.sendBannerUpdateEvent(it) }
        )

        for ((type, send) in types) {
            val body = sent(banner(), "banner-$type", send)

            assertEquals("BANNER_OPERATIONS", body.text("name"))
            assertEquals(type, body.text("type"))
        }
    }

    @Test
    fun bannerGroups() {
        val group = BannerGroupViewModel()
        group.group = "hero"

        val view = sent(group, "banner-group") { SegmentifyManager.sendBannerGroupViewEvent(it) }
        val internal = sent(group, "banner-group-internal") { SegmentifyManager.sendInternalBannerGroupEvent(it) }

        assertEquals("BANNER_GROUP_VIEW", view.text("name"))
        assertEquals("INTERNAL_BANNER_GROUP", internal.text("name"))
    }

    /** What the app put into a field the SDK leaves alone for this event is still sent. */
    @Test
    fun theAppsOwnClickedBannersAreKeptWhereTheSdkSendsNone() {
        val checkout = checkout()
        val own = com.segmentify.segmentifyandroidsdk.model.ClickedBannerObject()
        own.group = "from-the-app"
        checkout.activeBanners.add(own)

        val body = sent(checkout, "own-banners") { SegmentifyManager.sendViewBasket(it, recommendations) }

        assertEquals("from-the-app", body.getAsJsonArray("activeBanners")[0].asJsonObject.text("group"))
    }
}
