package com.segmentify.demo

import com.segmentify.demo.playground.Playground
import com.segmentify.demo.shop.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The event playground of the shared screen list: what each action sends, and what it refuses. */
class PlaygroundTest {
    private val events = FakePlaygroundEvents()
    private var loaded = listOf(product("sku-1", "Linen shirt"), product("sku-2", "Canvas tote"))
    private val playground = Playground(events) { loaded }

    private fun product(id: String, name: String) = Product(id, name, 49.0, null, emptyList(), null)

    @Test
    fun aCustomEventIsSentWithItsTypeTrimmed() {
        playground.sendCustom("  sale_opened ")

        assertEquals(listOf("CUSTOM_EVENT sale_opened"), events.sent)
        assertEquals("Sent the custom event sale_opened.", playground.note.value)
    }

    @Test
    fun aCustomEventWithoutATypeIsNotSentAndSaysWhy() {
        playground.sendCustom("   ")

        assertEquals(emptyList<String>(), events.sent)
        assertEquals("Give the custom event a type: the SDK sends none without it.", playground.note.value)
    }

    @Test
    fun showingTheBannersSendsTheGroupsViewAndThenAnImpressionPerBanner() {
        playground.showBanners()

        assertEquals(
            listOf("BANNER_GROUP_VIEW Home Page Slider [1, 2]", "BANNER impression 1", "BANNER impression 2"),
            events.sent
        )
    }

    @Test
    fun tappingAndUpdatingABannerSendItsClickAndItsUpdate() {
        val second = playground.banners[1]

        playground.tapBanner(second)
        playground.updateBanner(second)

        assertEquals(listOf("BANNER click 2", "BANNER update 2"), events.sent)
    }

    @Test
    fun theCandidatesAreTheFirstLoadedProductsAndFollowTheShop() {
        assertEquals(listOf("sku-1", "sku-2"), playground.candidates().map { it.id })

        loaded = (1..9).map { product("sku-$it", "Product $it") }

        assertEquals("no more than a screen can show", Playground.MAX_CANDIDATES, playground.candidates().size)
        assertEquals("sku-1", playground.candidates().first().id)
    }

    @Test
    fun aProductBecomesAFavouriteOnceAndIsSentOnce() {
        playground.addFavourite(loaded[0])
        playground.addFavourite(loaded[0])

        assertEquals(listOf("WISHLIST add sku-1"), events.sent)
        assertEquals(listOf("sku-1"), playground.favourites.value.map { it.id })
        assertEquals("Linen shirt is a favourite already.", playground.note.value)
    }

    @Test
    fun removingAFavouriteSendsItsRemovalAndRemovingAnotherProductSendsNothing() {
        playground.addFavourite(loaded[0])
        events.sent.clear()

        playground.removeFavourite(loaded[1])
        assertEquals(emptyList<String>(), events.sent)

        playground.removeFavourite(loaded[0])
        assertEquals(listOf("WISHLIST remove sku-1"), events.sent)
        assertEquals(emptyList<Product>(), playground.favourites.value)
    }

    @Test
    fun openingAFavouriteSendsItsDetailOnlyForAFavourite() {
        playground.openFavourite(loaded[0])
        assertEquals("not a favourite: nothing to open", emptyList<String>(), events.sent)

        playground.addFavourite(loaded[0])
        events.sent.clear()
        playground.openFavourite(loaded[0])

        assertEquals(listOf("WISHLIST detail sku-1"), events.sent)
    }

    @Test
    fun viewingTheFavouritesSendsTheirIdsInTheOrderTheyWereAddedAlsoWhenThereAreNone() {
        playground.viewFavourites()
        playground.addFavourite(loaded[1])
        playground.addFavourite(loaded[0])
        events.sent.clear()
        playground.viewFavourites()

        assertEquals(listOf("WISHLIST view-favorites [sku-2, sku-1]"), events.sent)
    }

    @Test
    fun anEmptyListOfFavouritesIsSentToo() {
        playground.viewFavourites()

        assertEquals(listOf("WISHLIST view-favorites []"), events.sent)
    }

    @Test
    fun aNewUserStartsWithNoFavouritesAndNoNote() {
        playground.addFavourite(loaded[0])
        assertNotNull(playground.note.value)

        playground.clear()

        assertEquals(emptyList<Product>(), playground.favourites.value)
        assertNull(playground.note.value)
    }
}
