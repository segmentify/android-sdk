package com.segmentify.demo

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.segmentify.demo.account.Account
import com.segmentify.demo.coupon.Coupons
import com.segmentify.demo.playground.Playground
import com.segmentify.demo.push.Push
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload
import com.segmentify.demo.search.Search
import com.segmentify.demo.shop.ProductRow
import com.segmentify.demo.shop.Shop
import com.segmentify.demo.ui.DemoScreen
import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult
import com.segmentify.segmentifyandroidsdk.model.CouponCampaign
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
import org.junit.Assert.assertEquals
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
    fun registeringOnTheAccountTabSignsInAndSigningOutBringsTheFormBack() {
        val events = FakeAccountEvents()
        compose.setContent { DemoScreen(account = Account(events)) }
        compose.onNodeWithTag("tab-Account").performClick()

        compose.onNodeWithTag("account-email").performTextInput("ada@example.com")
        compose.onNodeWithTag("account-name").performTextInput("Ada")
        compose.onNodeWithText("Register").performScrollTo().performClick()

        compose.onNodeWithTag("account-signed-in").assertIsDisplayed()
        compose.onNodeWithText("Sign out").performScrollTo().performClick()
        compose.onNodeWithText("Register").assertExists()
        assertEquals(
            listOf(
                "USER_OPERATIONS signup ada@example.com | Ada",
                "USER_REGISTER ada@example.com | Ada",
                "USER_OPERATIONS signout ada@example.com | Ada",
                "USER_LOGOUT ada@example.com | Ada"
            ),
            events.sent
        )
    }

    @Test
    fun anAddressThatIsNotOneIsRefusedOnTheScreen() {
        val events = FakeAccountEvents()
        compose.setContent { DemoScreen(account = Account(events)) }
        compose.onNodeWithTag("tab-Account").performClick()

        compose.onNodeWithTag("account-email").performTextInput("ada")
        compose.onNodeWithText("Sign in").performScrollTo().performClick()

        compose.onNodeWithText("Enter an e-mail address.").assertExists()
        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun theConsentScreenSubscribesByEmailAndKeepsPhoneChannelsOffWithoutAPhone() {
        val events = FakeAccountEvents()
        val account = Account(events)
        account.signIn("ada@example.com")
        events.sent.clear()
        compose.setContent { DemoScreen(account = account) }
        compose.onNodeWithTag("tab-Account").performClick()
        compose.onNodeWithText("Consent and subscriptions").performScrollTo().performClick()

        compose.onNodeWithTag("consent-EMAIL").performClick()
        compose.onNodeWithTag("consent-SMS").assertIsNotEnabled()
        compose.onNodeWithTag("consent-SMS").performClick()

        compose.onNodeWithTag("consent-EMAIL").assertIsOn()
        assertEquals(listOf("USER_SUBSCRIBE EMAIL ada@example.com", "USER_TRAITS EMAIL=on"), events.sent)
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

    // Step 2, the shop screens, with a shop that answers from a list instead of the SDK.

    private val clothing = ProductRow("Clothing picks", "inst-category", "act-category", listOf(shirt))

    private val events = FakeShopEvents { page ->
        when (page) {
            "Home Page" -> listOf(popular)
            "Product Page" -> listOf(similar)
            "Category Page Clothing" -> listOf(clothing)
            else -> emptyList()
        }
    }

    @Test
    fun homeShowsTheCategoriesAndARowPerRecommendation() {
        compose.setContent { DemoScreen(Shop(events)) }

        compose.onNodeWithTag("category-Clothing").assertIsDisplayed()
        compose.onNodeWithText("Popular right now").assertIsDisplayed()
        compose.onNodeWithTag("product-shirt-1").assertExists()
        compose.onNodeWithText("$49.00").assertExists()
        assertEquals(
            listOf("PAGE_VIEW Home Page", "INTERACTION widget-view inst-home"),
            events.sent
        )
    }

    @Test
    fun aCategoryShowsItsProductsAndGoesBack() {
        compose.setContent { DemoScreen(Shop(events)) }

        compose.onNodeWithTag("category-Clothing").performClick()

        compose.onNodeWithText("Clothing picks").assertIsDisplayed()
        compose.onNodeWithTag("product-shirt-1").assertExists()
        assertEquals("PAGE_VIEW Category Page Clothing", events.sent[2])

        compose.onNodeWithText("Back").performClick()

        compose.onNodeWithText("Popular right now").assertIsDisplayed()
    }

    @Test
    fun aCategoryWithoutRecommendationsSaysWhichCampaignItExpected() {
        compose.setContent { DemoScreen(Shop(events)) }

        compose.onNodeWithTag("category-Accessories").performClick()

        compose.onNodeWithText("category page", substring = true).assertIsDisplayed()
    }

    @Test
    fun aVisitorCanBuyAProductAndTheEventsFollowTheScreenList() {
        compose.setContent { DemoScreen(Shop(events, orderNumber = { "VM-1001" })) }

        compose.onNodeWithTag("product-shirt-1").performClick()
        // Below the product's image, which fills the first screen.
        compose.onNodeWithText("Add to basket").performScrollTo().performClick()
        compose.onNodeWithTag("tab-Basket").performClick()
        compose.onNodeWithText("Total: $49.00").assertIsDisplayed()
        compose.onNodeWithText("Checkout").performClick()
        compose.onNodeWithText("Continue to payment").performClick()
        compose.onNodeWithText("Place order").performClick()

        compose.onNodeWithText("VM-1001", substring = true).assertIsDisplayed()
        assertEquals(
            listOf(
                "PAGE_VIEW Home Page",
                "INTERACTION widget-view inst-home",
                "INTERACTION click inst-home shirt-1",
                "PRODUCT_VIEW shirt-1",
                "INTERACTION widget-view inst-product",
                "BASKET_OPERATIONS add shirt-1x1",
                "PAGE_VIEW Basket Page",
                "CHECKOUT view-basket shirt-1x1 $49.00",
                "CHECKOUT customer-info shirt-1x1 $49.00",
                "CHECKOUT payment-info shirt-1x1 $49.00",
                "CHECKOUT purchase shirt-1x1 $49.00 VM-1001"
            ),
            events.sent
        )
    }

    @Test
    fun aLineCanBeRemovedFromTheBasket() {
        val shop = Shop(events)
        shop.basket.add(shirt)
        compose.setContent { DemoScreen(shop) }
        compose.onNodeWithTag("tab-Basket").performClick()

        compose.onNodeWithText("Remove").performClick()

        compose.onNodeWithText("Your basket is empty.").assertIsDisplayed()
        assertEquals("BASKET_OPERATIONS remove shirt-1x1", events.sent.last())
    }

    // Step 3, search, with a search that answers from a list instead of the SDK.

    private val searchEvents = FakeSearchEvents()

    private fun openSearch() {
        compose.setContent { DemoScreen(Shop(events), Search(searchEvents)) }
        compose.onNodeWithTag("tab-Search").performClick()
    }

    @Test
    fun theSearchTabShowsLastSearchesAndPopularProducts() {
        openSearch()

        compose.onNodeWithText("linen").assertIsDisplayed()
        compose.onNodeWithTag("product-mug-1").assertExists()
        assertEquals(listOf("SEARCH ''"), searchEvents.sent)
    }

    @Test
    fun typingShowsResultsAndATappedResultOpensItsProduct() {
        openSearch()

        compose.onNodeWithTag("search-box").performTextInput("shirt")
        compose.waitUntil(5_000) { searchEvents.sent.contains("SEARCH 'shirt'") }
        compose.onNodeWithTag("product-shirt-1").performClick()

        compose.onNodeWithText("Add to basket").assertExists()
        assertEquals(
            listOf("SEARCH ''", "SEARCH 'shirt'", "INTERACTION search inst-search shirt-1"),
            searchEvents.sent
        )
        assertEquals("PRODUCT_VIEW shirt-1", events.sent.first { it.startsWith("PRODUCT_VIEW") })
    }

    @Test
    fun aLastSearchCanBeForgotten() {
        openSearch()

        compose.onNodeWithTag("forget-linen").performClick()

        compose.onNodeWithText("linen").assertDoesNotExist()
        assertEquals("USER_OPERATIONS delete-last-search linen", searchEvents.sent.last())
    }

    @Test
    fun aSubmittedQueryShowsItsResultsPageAndAFilterAsksAgain() {
        openSearch()
        compose.onNodeWithTag("search-box").performTextInput("shirt")

        compose.onNodeWithTag("search-box").performImeAction()

        compose.onNodeWithText("2 results for \"shirt\"").assertIsDisplayed()
        compose.onNodeWithTag("facet-color-White").performClick()
        assertEquals("SEARCH faceted 'shirt' SMART_SORTING [color=White] filter", searchEvents.sent.last())

        compose.onNodeWithTag("sort-PRICE_ASC").performClick()
        assertEquals("SEARCH faceted 'shirt' PRICE_ASC [color=White] order", searchEvents.sent.last())
    }

    // Coupons (SFY-28188), with claims answered by the test instead of the SDK.

    private val couponEvents = FakeCouponEvents()

    private fun openCoupons(coupons: Coupons) {
        compose.setContent { DemoScreen(Shop(events), coupons = coupons) }
        compose.onNodeWithTag("tab-Account").performClick()
        compose.onNodeWithText("Coupons").performScrollTo().performClick()
    }

    @Test
    fun theCouponsScreenSaysWhatIsNeededWhenNoCampaignCameBack() {
        openCoupons(Coupons(couponEvents))

        compose.onNodeWithText("pool-linked engagement campaign", substring = true).assertIsDisplayed()
    }

    @Test
    fun aPlayedCampaignShowsTheWonCouponAndCopiesItsCode() {
        val coupons = Coupons(couponEvents)
        coupons.receive(listOf(CouponCampaign("eng_wheel", "POP_UP_BANNER_WHEEL", "token-wheel")))
        openCoupons(coupons)

        compose.onNodeWithText("POP_UP_BANNER_WHEEL").assertIsDisplayed()
        compose.onNodeWithText("token-wheel", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("play-eng_wheel").performClick()
        compose.onNodeWithTag("play-eng_wheel").assertDoesNotExist()
        compose.runOnIdle {
            couponEvents.answer("eng_wheel", ClaimCouponResult(ClaimCouponResult.WIN, code = "WIN-10", description = "10% off"))
        }
        compose.onNodeWithText("You won: WIN-10").assertIsDisplayed()
        compose.onNodeWithText("Copy code").performScrollTo().performClick()

        assertEquals(listOf("CLAIM eng_wheel token-wheel", "COPY WIN-10"), couponEvents.sent)
    }

    @Test
    fun aLostOrUnavailableClaimSaysSo() {
        val coupons = Coupons(couponEvents)
        coupons.receive(
            listOf(
                CouponCampaign("eng_scratch", "POP_UP_BANNER_SCRATCH", "token-scratch"),
                CouponCampaign("eng_countdown", "POP_UP_BANNER_COUNTDOWN", "token-countdown")
            )
        )
        openCoupons(coupons)

        // The second row can sit below the test screen: scroll to each button before tapping it.
        compose.onNodeWithTag("play-eng_scratch").performScrollTo().performClick()
        compose.onNodeWithTag("play-eng_countdown").performScrollTo().performClick()
        compose.runOnIdle {
            couponEvents.answer("eng_scratch", ClaimCouponResult(ClaimCouponResult.LOSE))
            couponEvents.answer("eng_countdown", ClaimCouponResult(ClaimCouponResult.UNAVAILABLE))
        }

        compose.onNodeWithTag("coupons").performScrollToNode(hasText("No luck this time"))
        compose.onNodeWithText("No luck this time").assertIsDisplayed()
        compose.onNodeWithTag("coupons").performScrollToNode(hasText("Offer not available"))
        compose.onNodeWithText("Offer not available").assertIsDisplayed()
    }

    // Push (screen 11), with the system's answers given by the test.

    private val pushEvents = FakePushEvents()

    private fun openPush(push: Push, shopEvents: FakeShopEvents = FakeShopEvents()) {
        compose.setContent { DemoScreen(Shop(shopEvents), push = push) }
        compose.onNodeWithTag("tab-Account").performClick()
        compose.onNodeWithText("Push notifications").performScrollTo().performClick()
    }

    @Test
    fun thePushScreenSaysWhatIsMissingBeforeAnythingIsAllowed() {
        openPush(Push(pushEvents))

        compose.onNodeWithText("The app has not asked yet.").assertIsDisplayed()
        compose.onNodeWithText("The device has no token yet.").assertIsDisplayed()
        compose.onNodeWithText("Allow notifications").assertIsDisplayed()
        assertEquals(emptyList<String>(), pushEvents.sent)
    }

    @Test
    fun thePushScreenShowsTheTokenAndThatTheSubscriptionWasSent() {
        val push = Push(pushEvents)
        push.permissionIs(granted = true)
        push.tokenIs("token-1")

        openPush(push)

        compose.onNodeWithText("Notifications are allowed.").assertIsDisplayed()
        compose.onNodeWithText("token-1").assertIsDisplayed()
        compose.onNodeWithText("Sent with this token.").assertIsDisplayed()
        assertEquals(listOf("PERMISSION_INFO token-1"), pushEvents.sent)
    }

    @Test
    fun theTestLinkOnThePushScreenOpensTheCategoryItNames() {
        val shopEvents = FakeShopEvents()
        openPush(Push(pushEvents), shopEvents)

        compose.onNodeWithText("Open link").performScrollTo().performClick()

        // The category screen is open: it asked for the category page of the link's category.
        compose.waitForIdle()
        assertEquals(listOf("PAGE_VIEW Category Page Home"), shopEvents.sent.filter { it.startsWith("PAGE_VIEW Category") })
        assertEquals("the test link sends no push event", emptyList<String>(), pushEvents.sent)
    }

    @Test
    fun aLinkTheAppCannotOpenIsExplainedOnThePushScreen() {
        val push = Push(pushEvents)
        openPush(push)

        push.tapped(SegmentifyPushPayload.from(mapOf("title" to "Sale", "instanceId" to "push_1", "redirectUrl" to "https://example.com/sale")))

        compose.onNodeWithTag("push-note").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sale").assertExists()
        assertEquals(listOf("CLICK push_1"), pushEvents.sent)
    }

    // Engagement placeholder (screen 12) and the event playground (screen 13).

    private val playgroundEvents = FakePlaygroundEvents()

    private fun openPlayground(shop: Shop = Shop(FakeShopEvents())): Playground {
        val playground = Playground(playgroundEvents) { shop.loadedProducts() }
        compose.setContent { DemoScreen(shop, playground = playground) }
        compose.onNodeWithTag("tab-Account").performClick()
        compose.onNodeWithText("Event playground").performScrollTo().performClick()
        return playground
    }

    @Test
    fun theEngagementScreenSaysThatNothingIsShownYet() {
        compose.setContent { DemoScreen(Shop(FakeShopEvents())) }
        compose.onNodeWithTag("tab-Account").performClick()
        compose.onNodeWithText("Engagement").performScrollTo().performClick()

        compose.onNodeWithText("not shown by the app SDKs yet", substring = true).assertIsDisplayed()
    }

    @Test
    fun thePlaygroundSendsACustomEventAndRefusesOneWithoutAType() {
        openPlayground()

        compose.onNodeWithText("Send custom event").performScrollTo().performClick()
        compose.onNodeWithText("Give the custom event a type: the SDK sends none without it.").assertIsDisplayed()
        assertEquals(emptyList<String>(), playgroundEvents.sent)

        compose.onNodeWithTag("playground-custom-type").performTextInput("sale_opened")
        compose.onNodeWithText("Send custom event").performClick()

        assertEquals(listOf("CUSTOM_EVENT sale_opened"), playgroundEvents.sent)
    }

    @Test
    fun thePlaygroundSendsTheBannerEvents() {
        openPlayground()

        compose.onNodeWithText("Show the banners").performScrollTo().performClick()
        compose.onNodeWithTag("banner-click-2").performScrollTo().performClick()
        compose.onNodeWithTag("banner-update-1").performScrollTo().performClick()

        assertEquals(
            listOf(
                "BANNER_GROUP_VIEW Home Page Slider [1, 2]",
                "BANNER impression 1",
                "BANNER impression 2",
                "BANNER click 2",
                "BANNER update 1"
            ),
            playgroundEvents.sent
        )
    }

    @Test
    fun thePlaygroundSaysThatFavouritesNeedALoadedProduct() {
        openPlayground()

        compose.onNodeWithText("The app has loaded no product yet.", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aProductTheShopLoadedCanBeAddedOpenedAndRemovedAsAFavourite() {
        // Home is the first screen: its row loads the products before the playground is opened.
        val first = popular.products.first()

        openPlayground(Shop(events))

        compose.onNodeWithTag("wishlist-add-${first.id}").performScrollTo().performClick()
        compose.onNodeWithTag("wishlist-open-${first.id}").performScrollTo().performClick()
        compose.onNodeWithText("View favourites (1)").performScrollTo().performClick()
        compose.onNodeWithTag("wishlist-remove-${first.id}").performScrollTo().performClick()

        assertEquals(
            listOf(
                "WISHLIST add ${first.id}",
                "WISHLIST detail ${first.id}",
                "WISHLIST view-favorites [${first.id}]",
                "WISHLIST remove ${first.id}"
            ),
            playgroundEvents.sent
        )
        compose.onNodeWithText("View favourites (0)").performScrollTo().assertIsDisplayed()
    }
}
