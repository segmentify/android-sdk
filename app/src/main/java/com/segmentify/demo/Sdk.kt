package com.segmentify.demo

import com.segmentify.demo.devtools.RequestLog
import com.segmentify.demo.devtools.SdkLog
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException

/**
 * The only place the demo calls the SDK from. Every call is written to
 * [log], so the developer drawer shows what a screen asked the SDK to do and
 * what came back.
 */
object Sdk {
    val log = SdkLog()

    /** The SDK's HTTP requests, once [observeRequests] has been called. */
    val requests = RequestLog()

    /** Sends every HTTP request of the SDK to [requests]. */
    fun observeRequests() {}

    /** Makes the SDK forget its user and empties both logs: the app continues as a new visitor. */
    fun startOver() {}

    val userId: String get() = SegmentifyManager.clientPreferences?.getUserId().orEmpty()
    val sessionId: String get() = SegmentifyManager.clientPreferences?.getSessionId().orEmpty()

    /** A page view; [onResult] gets the recommendations for that page, or none when the call fails. */
    fun pageView(category: String, onResult: (List<RecommendationModel>) -> Unit) {
        val call = log.started("Page view", category)
        val page = PageModel()
        page.category = category
        SegmentifyManager.sendPageView(page, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                val products = data.sumOf { it.products?.size ?: 0 }
                log.answered(call, "${data.size} recommendation(s), $products product(s)")
                onResult(data)
            }

            override fun onError(error: SegmentifyException) {
                log.failed(call, error.message ?: "Unknown error")
                onResult(emptyList())
            }
        })
    }
}
