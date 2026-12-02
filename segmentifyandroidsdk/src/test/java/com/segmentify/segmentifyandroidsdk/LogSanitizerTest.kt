package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.utils.LogSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// All ids and keys below are made up.
class LogSanitizerTest {

    @Test
    fun interactionJsonMasksUserAndKeepsReportIds() {
        val json = """{"correlationId":"corr-0001","instanceId":"DIRECT_SEND_OTP","notificationId":"notif-0001","os":"ANDROID","type":"VIEW","userId":"user-000000001234","subscriptionId":"sub-00000000abcd"}"""

        val sanitized = LogSanitizer.sanitize(json)

        assertTrue(sanitized.contains("\"userId\":\"****1234\""))
        assertTrue(sanitized.contains("\"subscriptionId\":\"****abcd\""))
        assertTrue(sanitized.contains("\"correlationId\":\"corr-0001\""))
        assertTrue(sanitized.contains("\"notificationId\":\"notif-0001\""))
        assertTrue(sanitized.contains("\"instanceId\":\"DIRECT_SEND_OTP\""))
    }

    @Test
    fun registrationJsonRedactsDeviceToken() {
        val sanitized = LogSanitizer.sanitize("""{"deviceToken":"fake:token-123_xyz","type":"PERMISSION_INFO"}""")

        assertEquals("""{"deviceToken":"${LogSanitizer.REDACTED}","type":"PERMISSION_INFO"}""", sanitized)
    }

    @Test
    fun jsonNumberIdentifiersAreMaskedAndQuoted() {
        val sanitized = LogSanitizer.sanitize("""{"phone":905551234567,"count":3}""")

        assertEquals("""{"phone":"****4567","count":3}""", sanitized)
    }

    @Test
    fun pushDataMapRedactsApiKeyAndMasksIds() {
        val data = "{ucAccountId=uc-account-00000000aaaa, apiKey=api-key-0000-0000, actions=, " +
            "userId=user-000000001234, correlationId=corr-0001, title=Hello from QA}"

        val sanitized = LogSanitizer.sanitize(data)

        assertEquals(
            "{ucAccountId=****aaaa, apiKey=${LogSanitizer.REDACTED}, actions=, userId=****1234, correlationId=corr-0001, title=Hello from QA}",
            sanitized
        )
    }

    @Test
    fun queryStringApiKeyIsRedacted() {
        val sanitized = LogSanitizer.sanitize("--> POST https://dc.example.com/native/interaction/notification?apiKey=api-key-0000&x=1")

        assertEquals("--> POST https://dc.example.com/native/interaction/notification?apiKey=${LogSanitizer.REDACTED}&x=1", sanitized)
    }

    @Test
    fun keysAreMatchedWholeAndCaseInsensitively() {
        val sanitized = LogSanitizer.sanitize("{TOKEN=secret-value, interactionToken=keep, APIKEY=k}")

        assertFalse(sanitized.contains("secret-value"))
        assertTrue(sanitized.contains("interactionToken=keep"))
        assertTrue(sanitized.contains("APIKEY=${LogSanitizer.REDACTED}"))
    }

    @Test
    fun keyValueWithSpacesIsMaskedUpToTheFirstSpace() {
        // documented limitation of the key=value form: there is no quoting to find the end of the value
        assertEquals("{userName=**** Doe}", LogSanitizer.sanitize("{userName=John Doe}"))
        // JSON string values are masked whole
        assertEquals("""{"userName":"****"}""", LogSanitizer.sanitize("""{"userName":"John Doe"}"""))
    }

    @Test
    fun maskKeepsLastFourAndHidesShortValues() {
        assertEquals("****1234", LogSanitizer.mask("user-000000001234"))
        assertEquals("****", LogSanitizer.mask("12345678"))
        assertEquals("", LogSanitizer.mask(null))
        assertEquals("", LogSanitizer.mask(""))
    }

    @Test
    fun messagesWithoutSensitiveDataAreUnchanged() {
        val message = "Notification interaction sent successfully"

        assertEquals(message, LogSanitizer.sanitize(message))
        assertEquals("", LogSanitizer.sanitize(null))
    }
}
