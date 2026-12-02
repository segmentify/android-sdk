package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.network.SdkLogInterceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** SFY-28790: logStatus is read for every request, not once when the client is built. */
class SdkLogInterceptorTest {

    private val server = MockWebServer()
    private val lines = CopyOnWriteArrayList<String>()

    @Volatile
    private var visible = false

    @Volatile
    private var bodies = false

    private val client = OkHttpClient.Builder()
        .addInterceptor(SdkLogInterceptor({ visible }, { bodies }, { lines.add(it) }))
        .build()

    @Before
    fun start() {
        server.start()
    }

    @After
    fun stop() {
        server.shutdown()
    }

    private fun get() {
        server.enqueue(MockResponse().setBody("ok"))
        client.newCall(Request.Builder().url(server.url("/event")).build()).execute().close()
    }

    /** An event with personal data in its body, as the SDK sends it. */
    private fun postEvent() {
        server.enqueue(MockResponse().setBody("{\"statusCode\":\"SUCCESS\",\"email\":\"answer@example.com\"}"))
        val body = "{\"email\":\"user@example.com\"}".toRequestBody("application/json".toMediaType())
        client.newCall(Request.Builder().url(server.url("/add/events/v1.json")).post(body).build()).execute().close()
    }

    @Test
    fun withoutBodiesOnlyTheRequestLineAndStatusAreLogged() {
        visible = true

        postEvent()

        assertTrue("the request was not logged: $lines", lines.any { it.startsWith("--> POST") })
        assertTrue("the response was not logged: $lines", lines.any { it.startsWith("<-- 200") })
        assertTrue("a body was logged: $lines", lines.none { it.contains("example.com") })
    }

    @Test
    fun bodiesAreLoggedOnlyWhenAskedFor() {
        visible = true
        bodies = true

        postEvent()

        assertTrue("the request body was not logged: $lines", lines.any { it.contains("user@example.com") })
        assertTrue("the response body was not logged: $lines", lines.any { it.contains("answer@example.com") })
    }

    @Test
    fun logsNothingWhileLoggingIsOff() {
        get()

        assertTrue("logged while off: $lines", lines.isEmpty())
    }

    @Test
    fun loggingTurnedOnAfterTheFirstRequestLogsTheNextOne() {
        get()
        visible = true
        get()

        assertTrue("the second request was not logged: $lines", lines.any { it.startsWith("--> GET") && it.contains("/event") })
    }

    @Test
    fun loggingTurnedOffStopsLogging() {
        visible = true
        get()
        visible = false
        lines.clear()
        get()

        assertTrue("logged after it was turned off: $lines", lines.isEmpty())
    }

    @Test
    fun theAuthorizationHeaderIsNeverLogged() {
        visible = true
        bodies = true
        server.enqueue(MockResponse().setBody("ok"))
        val request = Request.Builder().url(server.url("/event")).header("Authorization", "Basic made-up-token").build()

        client.newCall(request).execute().close()

        assertTrue("the request headers were not logged: $lines", lines.any { it.startsWith("Authorization:") })
        assertTrue("the Authorization header was logged: $lines", lines.none { it.contains("made-up-token") })
    }
}
