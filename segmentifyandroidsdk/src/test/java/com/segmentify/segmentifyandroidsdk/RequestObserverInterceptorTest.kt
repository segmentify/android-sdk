package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.network.RequestObserverInterceptor
import com.segmentify.segmentifyandroidsdk.network.redactClaimTokens
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestObserver
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestRecord
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * A request that gets no answer, seen by the observer. Driven through a
 * client whose own interceptor fails the call: with a real server OkHttp
 * retries a dropped connection by itself and the failure never surfaces.
 */
class RequestObserverInterceptorTest {

    private val records = mutableListOf<SegmentifyRequestRecord>()

    private fun client(observer: SegmentifyRequestObserver?, network: Interceptor): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(RequestObserverInterceptor { observer })
            .addInterceptor(network)
            .build()
    }

    private val event: Request = Request.Builder()
        .url("https://events.test/add/events/v1.json?apiKey=k")
        .post("{\"name\":\"PAGE_VIEW\"}".toRequestBody("application/json".toMediaType()))
        .build()

    private val offline = Interceptor { throw IOException("no route to host") }

    /**
     * Found through a test that failed one run in three: the SDK's first key
     * request is often on its way when the app sets its observer.
     */
    @Test
    fun anObserverSetWhileARequestIsOnItsWayHearsIt() {
        var current: SegmentifyRequestObserver? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(RequestObserverInterceptor { current })
            .addInterceptor(Interceptor {
                // The app sets its observer while the request is out.
                current = SegmentifyRequestObserver { record -> records.add(record) }
                throw IOException("no route to host")
            })
            .build()

        assertThrows(IOException::class.java) { client.newCall(event).execute() }

        assertEquals(1, records.size)
    }

    @Test
    fun anObserverRemovedWhileARequestIsOnItsWayHearsNothing() {
        var current: SegmentifyRequestObserver? = SegmentifyRequestObserver { record -> records.add(record) }
        val client = OkHttpClient.Builder()
            .addInterceptor(RequestObserverInterceptor { current })
            .addInterceptor(Interceptor {
                current = null
                throw IOException("no route to host")
            })
            .build()

        assertThrows(IOException::class.java) { client.newCall(event).execute() }

        assertTrue(records.isEmpty())
    }

    @Test
    fun aRequestThatGotNoAnswerIsReportedWithItsError() {
        val client = client(SegmentifyRequestObserver { records.add(it) }, offline)

        assertThrows(IOException::class.java) { client.newCall(event).execute() }

        val record = records.single()
        assertEquals("POST", record.method)
        assertEquals("{\"name\":\"PAGE_VIEW\"}", record.requestBody)
        assertNull(record.httpStatus)
        assertNull(record.responseBody)
        assertNotNull(record.error)
        assertTrue(record.error, record.error!!.contains("no route to host"))
    }

    @Test
    fun theFailureReachesTheSdkEvenWhenTheObserverThrows() {
        val client = client(SegmentifyRequestObserver { throw IllegalStateException("observer bug") }, offline)

        val thrown = assertThrows(IOException::class.java) { client.newCall(event).execute() }

        assertEquals("no route to host", thrown.message)
    }

    @Test
    fun withoutAnObserverTheRequestPassesUntouched() {
        val client = client(null, offline)

        assertThrows(IOException::class.java) { client.newCall(event).execute() }

        assertTrue(records.isEmpty())
    }

    /** The key request is a GET: it is reported like any other, without a request body. */
    @Test
    fun aRequestWithoutABodyIsReportedWithoutOne() {
        val client = client(SegmentifyRequestObserver { records.add(it) }, offline)
        val key = Request.Builder().url("https://events.test/get/key?count=2").build()

        assertThrows(IOException::class.java) { client.newCall(key).execute() }

        assertEquals("GET", records.single().method)
        assertNull(records.single().requestBody)
        assertTrue(records.single().url.endsWith("/get/key?count=2"))
    }

    // Coupon claim tokens (SFY-28188).

    private fun answering(body: String) = Interceptor { chain ->
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    @Test
    fun theObserverGetsAnEventAnswerWithItsClaimTokensMaskedAndTheSdkReadsThemAsTheyCame() {
        val answer = "{\"campaigns\":[[{\"instanceId\":\"wof-1\",\"claimToken\":\"secret-token-1\"}]]}"
        val response = client(SegmentifyRequestObserver { records.add(it) }, answering(answer)).newCall(event).execute()

        assertEquals(answer, response.body?.string())
        val observed = records.single().responseBody.orEmpty()
        assertFalse("a claim token reached the observer: $observed", observed.contains("secret"))
        assertTrue(observed.contains("\"instanceId\":\"wof-1\""))
        assertTrue(observed.contains("\"claimToken\":\"<redacted>\""))
    }

    @Test
    fun aClaimTokenCutOffAtTheEndOfAnObservedBodyIsMaskedToo() {
        val cut = "{\"campaigns\":[[{\"instanceId\":\"wof-1\",\"claimToken\":\"secret-tok"

        assertEquals("{\"campaigns\":[[{\"instanceId\":\"wof-1\",\"claimToken\":\"<redacted>\"", redactClaimTokens(cut))
        assertFalse(redactClaimTokens("{\"claimToken\":\"secret\\").contains("secret"))
    }
}
