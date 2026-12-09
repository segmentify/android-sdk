package com.segmentify.demo.devtools

import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One HTTP request of the SDK, as the drawer lists it. */
data class HttpRequest(
    val id: Long,
    val method: String,
    val url: String,
    val status: Int?,
    val error: String?,
    val tookMillis: Long,
    val requestBody: String?,
    val responseBody: String?
)

/**
 * The SDK's HTTP requests, newest first, as its request observer reported
 * them: one entry per attempt, so an event that is sent again shows up again.
 */
class RequestLog(private val capacity: Int = 200) {
    private val state = MutableStateFlow<List<HttpRequest>>(emptyList())

    val requests: StateFlow<List<HttpRequest>> = state

    fun add(record: SegmentifyRequestRecord) {}

    fun clear() {}
}

/** What the request was for: the event's name when it has one, else the path. */
fun title(request: HttpRequest): String = ""

/** Method, path and how it ended, on one line. */
fun summary(request: HttpRequest): String = ""
