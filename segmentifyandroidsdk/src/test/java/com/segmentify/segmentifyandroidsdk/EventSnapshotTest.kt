package com.segmentify.segmentifyandroidsdk

import com.google.gson.Gson
import com.segmentify.segmentifyandroidsdk.controller.EventSnapshot
import com.segmentify.segmentifyandroidsdk.model.ClickedBannerObject
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.ProductModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SFY-28805: the copy of the app's model that is sent as the event. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventSnapshotTest {

    private fun product(): ProductModel {
        val product = ProductModel()
        product.eventName = "PRODUCT_VIEW"
        product.userId = "user-1"
        product.sessionId = "session-1"
        product.productId = "p1"
        product.title = "Ürün \"1\" <b>"
        product.price = 19.9
        product.categories = arrayListOf("Shoes", "Sneakers")
        @Suppress("UNCHECKED_CAST")
        product.params = mapOf("count" to 3, "ratio" to 0.5, "flag" to true, "none" to null) as Map<String, Object>
        val banner = ClickedBannerObject()
        banner.group = "hero"
        banner.title = "Sale"
        banner.order = 2
        product.activeBanners.add(banner)
        return product
    }

    @Test
    fun theBodyIsTheJsonTheModelItselfWouldBeSentAs() {
        val product = product()

        val body = EventSnapshot.of(product, ProductModel::class.java).body()

        assertEquals(Gson().toJson(product), Gson().toJson(body))
    }

    @Test
    fun aLaterChangeToTheModelDoesNotReachTheSnapshot() {
        val product = product()
        val snapshot = EventSnapshot.of(product, ProductModel::class.java)
        val before = Gson().toJson(snapshot.body())

        product.title = "Another product"
        product.categories?.add("Changed")
        product.activeBanners.clear()

        assertEquals(before, Gson().toJson(snapshot.body()))
    }

    @Test
    fun withGivesANewSnapshotAndLeavesTheOldOneAsItWas() {
        val page = PageModel()
        page.category = "Home Page"
        page.sessionId = "session-1"
        val snapshot = EventSnapshot.of(page, PageModel::class.java)

        val changed = snapshot.with(EventSnapshot.SESSION_ID, "session-2")
        val removed = snapshot.with(EventSnapshot.SESSION_ID, null)

        assertEquals("session-1", snapshot.sessionId)
        assertEquals("session-2", changed.sessionId)
        assertNull(removed.sessionId)
        assertFalse(removed.body().has("sessionId"))
        assertEquals("Home Page", changed.text("category"))
    }

    @Test
    fun theBodyHandedOutCannotChangeTheSnapshot() {
        val page = PageModel()
        page.category = "Home Page"
        val snapshot = EventSnapshot.of(page, PageModel::class.java)

        snapshot.body().addProperty("category", "Changed")

        assertEquals("Home Page", snapshot.text("category"))
    }

    @Test
    fun aValueThatIsNotATextIsNotReadAsOne() {
        val product = product()
        val snapshot = EventSnapshot.of(product, ProductModel::class.java)

        assertNull(snapshot.text("price"))
        assertNull(snapshot.text("categories"))
        assertNull(snapshot.text("missing"))
    }

    @Test
    fun aModelThatCannotBeWrittenAsJsonIsRefused() {
        val product = product()
        product.price = Double.NaN

        assertThrows(IllegalArgumentException::class.java) {
            EventSnapshot.of(product, ProductModel::class.java)
        }
    }
}
