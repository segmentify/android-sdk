package com.segmentify.demo

import com.segmentify.demo.devtools.SdkCallState
import com.segmentify.demo.devtools.SdkLog
import com.segmentify.demo.ui.statusLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The developer drawer's record of the SDK calls the demo made. */
class SdkLogTest {
    private var clock = 1_000L
    private val log = SdkLog(capacity = 3, now = { clock })

    @Test
    fun theNewestCallComesFirst() {
        log.started("Page view", "Home Page")
        log.started("Product view", "linen-shirt")

        assertEquals(listOf("Product view", "Page view"), log.calls.value.map { it.name })
    }

    @Test
    fun anAnsweredCallSaysWhatCameBackAndHowLongItTook() {
        val id = log.started("Page view", "Home Page")
        clock += 250

        log.answered(id, "2 recommendation(s), 8 product(s)")

        val call = log.calls.value.single()
        assertEquals(SdkCallState.ANSWERED, call.state)
        assertEquals(250L, call.tookMillis)
        assertEquals("Answered in 250 ms: 2 recommendation(s), 8 product(s)", statusLine(call))
    }

    @Test
    fun aFailedCallKeepsItsError() {
        val id = log.started("Page view", "Home Page")

        log.failed(id, "Server answered with HTTP 503")

        assertEquals("Failed in 0 ms: Server answered with HTTP 503", statusLine(log.calls.value.single()))
    }

    @Test
    fun theFirstAnswerStands() {
        val id = log.started("Page view", "Home Page")
        log.failed(id, "timeout")

        log.answered(id, "late answer")

        assertEquals(SdkCallState.FAILED, log.calls.value.single().state)
        assertEquals("timeout", log.calls.value.single().result)
    }

    @Test
    fun aCallWithoutACallbackIsShownAsSentNotAsDelivered() {
        val id = log.sent("Basket add", "linen-shirt-white-m")

        log.answered(id, "should not apply")

        val call = log.calls.value.single()
        assertEquals(SdkCallState.SENT, call.state)
        assertTrue(statusLine(call), statusLine(call).contains("reports nothing back"))
    }

    @Test
    fun onlyTheNewestCallsAreKept() {
        for (i in 1..5) {
            log.started("Call $i")
        }

        assertEquals(listOf("Call 5", "Call 4", "Call 3"), log.calls.value.map { it.name })
    }

    @Test
    fun clearEmptiesTheLog() {
        log.started("Page view")

        log.clear()

        assertTrue(log.calls.value.isEmpty())
    }
}
