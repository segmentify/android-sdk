package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.model.ConfigModel
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyUserAgent
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** SFY-29264: the SDK's headers when the app has not set a subdomain. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SdkHeadersTest {
    @get:Rule
    val isolation = SdkIsolation()

    private val server = MockWebServer()
    private val configModel = SegmentifyManager.configModel

    @Before
    fun startServer() {
        server.start()
    }

    @After
    fun stopServer() {
        SegmentifyManager.configModel = configModel
        server.shutdown()
    }

    @Test
    fun nullSubDomainStillSendsUserAgent() {
        SegmentifyManager.configModel = ConfigModel().apply { subDomain = null }
        server.enqueue(MockResponse().setBody("{}"))

        ConnectionManager.getSyncClient()
            .newCall(Request.Builder().url(server.url("/ping")).build())
            .execute()
            .close()

        val sent = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals(SegmentifyUserAgent.current, sent.getHeader(SegmentifyUserAgent.HEADER_NAME))
        assertNull(sent.getHeader("Origin"))
    }
}
