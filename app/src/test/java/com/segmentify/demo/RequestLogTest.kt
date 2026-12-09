package com.segmentify.demo

import com.segmentify.demo.devtools.RequestLog
import com.segmentify.demo.devtools.summary
import com.segmentify.demo.devtools.title
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The developer drawer's list of the SDK's HTTP requests. */
class RequestLogTest {
    private val log = RequestLog(capacity = 3)

    private fun event(name: String, status: Int? = 200, error: String? = null, took: Long = 120) = SegmentifyRequestRecord(
        "POST",
        "https://per2.segmentify.com/add/events/v1.json?apiKey=key",
        "{\"name\":\"$name\",\"userId\":\"u\"}",
        status,
        if (status == null) null else "{\"statusCode\":\"SUCCESS\"}",
        error,
        took
    )

    @Test
    fun theNewestRequestComesFirst() {
        log.add(event("PAGE_VIEW"))
        log.add(event("PRODUCT_VIEW"))

        assertEquals(listOf("PRODUCT_VIEW", "PAGE_VIEW"), log.requests.value.map { title(it) })
    }

    @Test
    fun everyAttemptOfAnEventIsItsOwnEntry() {
        log.add(event("PAGE_VIEW", status = 503))
        log.add(event("PAGE_VIEW"))

        assertEquals(listOf(200, 503), log.requests.value.map { it.status })
        assertEquals(2, log.requests.value.map { it.id }.distinct().size)
    }

    @Test
    fun anAnsweredRequestShowsItsPathStatusAndDuration() {
        log.add(event("PAGE_VIEW", took = 120))

        assertEquals("POST /add/events/v1.json · HTTP 200 · 120 ms", summary(log.requests.value.single()))
    }

    @Test
    fun aRequestWithoutAnAnswerShowsWhy() {
        log.add(event("PAGE_VIEW", status = null, error = "timeout", took = 30_000))

        assertEquals("POST /add/events/v1.json · no answer: timeout · 30000 ms", summary(log.requests.value.single()))
    }

    @Test
    fun aRequestWithoutAnEventNameIsCalledByItsPath() {
        log.add(SegmentifyRequestRecord("GET", "https://per2.segmentify.com/get/key?count=2", null, 200, "[\"u\",\"s\"]", null, 40))

        assertEquals("/get/key", title(log.requests.value.single()))
    }

    @Test
    fun theBodiesAreKeptForTheDetailView() {
        log.add(event("PAGE_VIEW"))

        val request = log.requests.value.single()
        assertTrue(request.requestBody.orEmpty().contains("\"userId\":\"u\""))
        assertTrue(request.responseBody.orEmpty().contains("SUCCESS"))
    }

    @Test
    fun onlyTheNewestRequestsAreKept() {
        for (name in listOf("A", "B", "C", "D")) log.add(event(name))

        assertEquals(listOf("D", "C", "B"), log.requests.value.map { title(it) })
    }

    @Test
    fun clearEmptiesTheList() {
        log.add(event("PAGE_VIEW"))

        log.clear()

        assertTrue(log.requests.value.isEmpty())
    }
}
