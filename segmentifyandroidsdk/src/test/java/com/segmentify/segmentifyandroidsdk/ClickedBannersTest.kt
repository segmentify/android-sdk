package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.controller.EventSnapshot
import com.segmentify.segmentifyandroidsdk.controller.SdkFields
import com.segmentify.segmentifyandroidsdk.utils.Constant
import com.segmentify.segmentifyandroidsdk.model.BannerOperationsModel
import com.segmentify.segmentifyandroidsdk.model.ProductModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.LinkedList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** SFY-28794: the banners the user clicked, shared by every event. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClickedBannersTest {
    /** Nothing of the test before reaches this one, and nothing of this one the next. */
    @get:Rule
    val isolation = SdkIsolation()


    private val ignore = object : SegmentifyCallback<ArrayList<RecommendationModel>> {
        override fun onDataLoaded(data: ArrayList<RecommendationModel>) {}
        override fun onError(error: SegmentifyException) {}
    }

    @Before
    fun noClicks() {
        SegmentifyManager.clickedBanners = LinkedList()
        SegmentifyManager.clientPreferences = null
    }

    private fun banner(title: String, order: Int? = 1): BannerOperationsModel {
        val banner = BannerOperationsModel()
        banner.group = "home"
        banner.title = title
        banner.order = order
        return banner
    }

    private fun product(): ProductModel {
        val product = ProductModel()
        product.productId = "p1"
        product.title = "Shirt"
        product.url = "https://example.com/p1"
        product.image = "https://example.com/p1.jpg"
        product.category = "Shirts"
        product.price = 10.0
        return product
    }

    @Test
    fun aBannerWithoutOrderCanBeClickedTwice() {
        SegmentifyManager.sendBannerClickEvent(banner("summer", order = null))
        SegmentifyManager.sendBannerClickEvent(banner("summer", order = null))

        assertEquals(1, SegmentifyManager.clickedBanners.size)
    }

    @Test
    fun aClickAfterAnEventDoesNotChangeThatEvent() {
        SegmentifyManager.sendBannerClickEvent(banner("first"))
        // What sendProductView does with the clicked banners: they go into the
        // event's snapshot, no longer into the app's model (SFY-28805).
        val sdk = SdkFields(Constant.productViewEventName, activeBanners = SegmentifyManager.clickedBanners)
        val event = EventSnapshot.of(product(), ProductModel::class.java).with(sdk)

        SegmentifyManager.sendBannerClickEvent(banner("second"))

        val titles = event.body().getAsJsonArray("activeBanners").map { it.asJsonObject.get("title").asString }
        assertEquals("the event's banners changed after it was sent", listOf("first"), titles)
    }

    @Test
    fun clicksFromManyThreadsWhileEventsAreSentAreKept() {
        val threads = Executors.newFixedThreadPool(8)
        val errors = Collections.synchronizedList(mutableListOf<Throwable>())
        val done = CountDownLatch(8)
        repeat(4) { worker ->
            threads.execute {
                try {
                    repeat(200) { SegmentifyManager.sendBannerClickEvent(banner("b-$worker-$it")) }
                } catch (e: Throwable) {
                    errors.add(e)
                } finally {
                    done.countDown()
                }
            }
        }
        repeat(4) {
            threads.execute {
                try {
                    repeat(200) { SegmentifyManager.sendProductView(product(), ignore) }
                } catch (e: Throwable) {
                    errors.add(e)
                } finally {
                    done.countDown()
                }
            }
        }

        assertTrue("timed out", done.await(30, TimeUnit.SECONDS))
        threads.shutdown()
        assertEquals("errors: $errors", emptyList<Throwable>(), errors.toList())
        assertTrue(SegmentifyManager.clickedBanners.size <= 21)
    }
}
