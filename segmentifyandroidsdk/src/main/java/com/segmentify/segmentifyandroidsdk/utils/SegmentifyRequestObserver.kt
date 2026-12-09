package com.segmentify.segmentifyandroidsdk.utils

/**
 * Hears every HTTP request the SDK makes, once it has ended. For debugging
 * tools such as a request log in a test build.
 *
 * Called on a background thread, once per attempt: an event that is sent
 * again after a failure is reported for every attempt.
 *
 * The record holds what was sent and received as it is, including the user's
 * e-mail, phone and ids and the api key in the URL. Do not ship an observer
 * that stores or uploads it.
 */
fun interface SegmentifyRequestObserver {
    fun onRequest(record: SegmentifyRequestRecord)
}

/** One HTTP request of the SDK and how it ended. */
class SegmentifyRequestRecord(
    /** GET or POST. */
    val method: String,
    val url: String,
    /** The JSON sent; null for a request without a body. */
    val requestBody: String?,
    /** Null when no answer arrived. */
    val httpStatus: Int?,
    /** The answer's body, cut off after [MAX_BODY_BYTES]; null when no answer arrived. */
    val responseBody: String?,
    /** Why no answer arrived (no connection, timeout); null when one did. */
    val error: String?,
    val durationMillis: Long
) {
    companion object {
        const val MAX_BODY_BYTES = 1024L * 1024L
    }
}
