package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.utils.SegmentifyUserAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SFY-28912: the format of the User-Agent header the backend parses. */
class SegmentifyUserAgentTest {

    @Test
    fun format() {
        assertEquals(
            "SegmentifySDK/2.2.9 (android; Android 14; Pixel 8) com.acme.shop/2.3.1",
            SegmentifyUserAgent.make("2.2.9", "14", "Pixel 8", "com.acme.shop", "2.3.1")
        )
    }

    @Test
    fun partsThatAreNotKnownAreLeftOut() {
        assertEquals("SegmentifySDK/2.2.9 (android; Android 14)", SegmentifyUserAgent.make("2.2.9", "14", null, null, null))
        assertEquals("SegmentifySDK/2.2.9 (android; Android 14) com.acme.shop", SegmentifyUserAgent.make("2.2.9", "14", " ", "com.acme.shop", null))
        assertEquals("SegmentifySDK/2.2.9 (android; Android 14; Pixel 8)", SegmentifyUserAgent.make("2.2.9", "14", "Pixel 8", null, "2.3.1"))
    }

    /** The backend needs a version after "Android"; a device that reports none still sends a header it can parse. */
    @Test
    fun missingVersionsAreSentAsUnknown() {
        assertEquals("SegmentifySDK/unknown (android; Android unknown)", SegmentifyUserAgent.make(null, "", null, null, null))
    }

    /** The backend splits on ; ( ) and spaces, and OkHttp refuses a header that is not ASCII. */
    @Test
    fun charactersThatWouldBreakTheFormatAreRemoved() {
        val header = SegmentifyUserAgent.make("2.2.9 beta", "14 (U)", "Galaxy;S24 Ayşe\n", "com.acme/shop app", "2.3.1 (45)")

        assertEquals("SegmentifySDK/2.2.9_beta (android; Android 14_U; GalaxyS24 Aye) com.acmeshopapp/2.3.1_45", header)
        assertTrue(header.all { it.code in 0x20..0x7E })
    }

    /** SFY-29264: "14 15" must not reach the backend as "1415". */
    @Test
    fun spacesInVersionsBecomeUnderscores() {
        assertEquals(
            "SegmentifySDK/2.2.9_rc_1 (android; Android 14_15; Pixel 8) com.acme.shop/2.3_beta",
            SegmentifyUserAgent.make("2.2.9 rc 1", "14 15", "Pixel 8", "com.acme.shop", "2.3 beta")
        )
    }

    /** SFY-29264: the backend refuses a header over 256 characters. */
    @Test
    fun partsAreCapped() {
        assertEquals(
            "SegmentifySDK/2.2.9 (android; Android 1234567890123456; ${"M".repeat(50)}) ${"a".repeat(100)}/${"1".repeat(24)}",
            SegmentifyUserAgent.make("2.2.9", "12345678901234567890", "M".repeat(60), "a".repeat(120), "1".repeat(30))
        )
    }
}
