package com.segmentify.demo

import com.segmentify.demo.shop.ProductRow
import com.segmentify.demo.shop.Shop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shop flow of the shared screen list: which events each step sends, in which order. */
class ShopTest {
    private val events = FakeShopEvents { page ->
        when (page) {
            "Home Page" -> listOf(popular)
            "Product Page" -> listOf(similar)
            else -> emptyList()
        }
    }
    private val shop = Shop(events, orderNumber = { "VM-1001" })

    @Test
    fun theWholeFlowSendsTheEventsOfTheScreenListInOrder() {
        var home = emptyList<ProductRow>()
        shop.openPage("Home Page") { home = it }                    // 1 open the app
        shop.rowShown(home[0])                                      // 2 a row scrolls into view
        shop.openProduct(shirt, from = home[0]) {}                  // 3 tap a product in a row
        shop.addToBasket(shirt)                                     // 4 add to basket
        shop.addToBasket(mug)
        shop.openBasket {}                                          // 5 open the basket
        shop.removeFromBasket(mug.id)                               // 6 remove a line
        shop.submitCustomerDetails()                                // 7 checkout, customer details
        shop.submitPayment()                                        // 8 checkout, payment
        val orderNo = shop.placeOrder {}                            // 9 place the order

        assertEquals("VM-1001", orderNo)
        assertEquals(
            listOf(
                "PAGE_VIEW Home Page",
                "INTERACTION widget-view inst-home",
                "INTERACTION click inst-home shirt-1",
                "PRODUCT_VIEW shirt-1",
                "BASKET_OPERATIONS add shirt-1x1",
                "BASKET_OPERATIONS add mug-1x1",
                "PAGE_VIEW Basket Page",
                "CHECKOUT view-basket shirt-1x1,mug-1x1 $73.00",
                "BASKET_OPERATIONS remove mug-1x1",
                "CHECKOUT customer-info shirt-1x1 $49.00",
                "CHECKOUT payment-info shirt-1x1 $49.00",
                "CHECKOUT purchase shirt-1x1 $49.00 VM-1001"
            ),
            events.sent
        )
    }

    /**
     * The SDK reports an impression itself for every recommendation it hands
     * over. The shop must not report a second one.
     */
    @Test
    fun theShopSendsNoImpressionOfItsOwn() {
        shop.openPage("Home Page") {}
        shop.openProduct(shirt, from = null) {}
        shop.addToBasket(shirt)
        shop.placeOrder {}

        assertTrue(events.sent.toString(), events.sent.none { it.contains("impression") })
    }

    @Test
    fun aCategoryPageSendsItsCategory() {
        shop.openPage("Category Page", "Clothing") {}

        assertEquals(listOf("PAGE_VIEW Category Page Clothing"), events.sent)
    }

    @Test
    fun aProductOpenedFromOutsideARowSendsNoClick() {
        shop.openProduct(shirt, from = null) {}

        assertEquals(listOf("PRODUCT_VIEW shirt-1"), events.sent)
    }

    @Test
    fun aRowWithoutItsCampaignIsShownButNotReported() {
        val anonymous = ProductRow("Recommended", null, null, listOf(shirt))
        val quiet = FakeShopEvents { listOf(anonymous) }
        val shop = Shop(quiet)
        var rows = emptyList<ProductRow>()

        shop.openPage("Home Page") { rows = it }
        shop.rowShown(anonymous)
        shop.openProduct(shirt, from = anonymous) {}

        assertEquals(listOf(anonymous), rows)
        assertTrue(quiet.sent.toString(), quiet.sent.none { it.startsWith("INTERACTION") })
    }

    // Found in review: a row in a scrolling list enters the screen every time it is scrolled back to.

    @Test
    fun aRowThatScrollsAwayAndBackIsReportedAsSeenOnce() {
        var home = emptyList<ProductRow>()
        shop.openPage("Home Page") { home = it }

        shop.rowShown(home[0])
        shop.rowShown(home[0])

        assertEquals(1, events.sent.count { it == "INTERACTION widget-view inst-home" })
    }

    @Test
    fun aRowIsReportedAsSeenAgainWhenItsPageIsOpenedAgain() {
        var home = emptyList<ProductRow>()
        shop.openPage("Home Page") { home = it }
        shop.rowShown(home[0])

        shop.openPage("Home Page") { home = it }
        shop.rowShown(home[0])

        assertEquals(2, events.sent.count { it == "INTERACTION widget-view inst-home" })
    }

    @Test
    fun removingALineReportsItsWholeQuantity() {
        shop.addToBasket(shirt)
        shop.addToBasket(shirt)

        shop.removeFromBasket(shirt.id)

        assertEquals("BASKET_OPERATIONS remove shirt-1x2", events.sent.last())
        assertTrue(shop.basket.lines.value.isEmpty())
    }

    @Test
    fun removingWhatIsNotInTheBasketSendsNothing() {
        shop.removeFromBasket("unknown")

        assertTrue(events.sent.isEmpty())
    }

    @Test
    fun anEmptyBasketIsOpenedWithoutACheckoutEvent() {
        shop.openBasket {}

        assertEquals(listOf("PAGE_VIEW Basket Page"), events.sent)
    }

    @Test
    fun anEmptyBasketCannotBeCheckedOutOrOrdered() {
        shop.submitCustomerDetails()
        shop.submitPayment()

        assertNull(shop.placeOrder {})
        assertTrue(events.sent.isEmpty())
    }

    @Test
    fun anOrderEmptiesTheBasket() {
        shop.addToBasket(shirt)

        shop.placeOrder {}

        assertTrue(shop.basket.lines.value.isEmpty())
        assertEquals(0, shop.basket.count)
    }
}
