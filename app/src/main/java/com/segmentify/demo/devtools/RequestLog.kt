package com.segmentify.demo.devtools

import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.net.URI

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
    private var nextId = 1L

    val requests: StateFlow<List<HttpRequest>> = state

    /** Called from the SDK's background threads. */
    @Synchronized
    fun add(record: SegmentifyRequestRecord) {
        val request = HttpRequest(
            nextId++, record.method, record.url, record.httpStatus, record.error,
            record.durationMillis, record.requestBody, record.responseBody
        )
        state.update { (listOf(request) + it).take(capacity) }
    }

    fun clear() = state.update { emptyList() }
}

/** What the request was for: the event's name when it has one, else the path. */
fun title(request: HttpRequest): String =
    request.requestBody?.let { eventName.find(it) }?.groupValues?.get(1) ?: path(request)

/** Method, path and how it ended, on one line. */
fun summary(request: HttpRequest): String {
    val ending = request.status?.let { "HTTP $it" } ?: "no answer: ${request.error ?: "unknown reason"}"
    return "${request.method} ${path(request)} · $ending · ${request.tookMillis} ms"
}

private val eventName = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"")

/** The URL without host and query: the query only repeats the api key. */
private fun path(request: HttpRequest): String =
    runCatching { URI(request.url).path }.getOrNull().orEmpty().ifEmpty { request.url }
