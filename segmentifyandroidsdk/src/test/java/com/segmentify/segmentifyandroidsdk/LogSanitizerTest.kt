package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.utils.LogSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogSanitizerTest {

    @Test
    fun interactionJsonMasksUserAndKeepsReportIds() {
        val json = """{"correlationId":"6c9959db","instanceId":"DIRECT_SEND_OTP","notificationId":"b3bededa","os":"ANDROID","type":"VIEW","userId":"-2355745319740071936","subscriptionId":"a2240c515de5c101"}"""

        val sanitized = LogSanitizer.sanitize(json)

        assertTrue(sanitized.contains("\"userId\":\"****1936\""))
        assertTrue(sanitized.contains("\"subscriptionId\":\"****c101\""))
        assertTrue(sanitized.contains("\"correlationId\":\"6c9959db\""))
        assertTrue(sanitized.contains("\"notificationId\":\"b3bededa\""))
        assertTrue(sanitized.contains("\"instanceId\":\"DIRECT_SEND_OTP\""))
    }

    @Test
    fun registrationJsonRedactsDeviceToken() {
        val sanitized = LogSanitizer.sanitize("""{"deviceToken":"fcm:abc-123_xyz","type":"PERMISSION_INFO"}""")

        assertEquals("""{"deviceToken":"${LogSanitizer.REDACTED}","type":"PERMISSION_INFO"}""", sanitized)
    }

    @Test
    fun pushDataMapRedactsApiKeyAndMasksIds() {
        val data = "{ucAccountId=096dbece-f82e-11e8-809b-0252151e4411, apiKey=2031ce11-59e2-aec3-39f2-3adc60252339, actions=, " +
            "userId=-2355745319740071936, correlationId=6c9959db, title=Hello from QA}"

        val sanitized = LogSanitizer.sanitize(data)

        assertEquals(
            "{ucAccountId=****4411, apiKey=${LogSanitizer.REDACTED}, actions=, userId=****1936, correlationId=6c9959db, title=Hello from QA}",
            sanitized
        )
    }

    @Test
    fun queryStringApiKeyIsRedacted() {
        val sanitized = LogSanitizer.sanitize("--> POST https://dc.example.com/native/interaction/notification?apiKey=2031ce11-59e2&x=1")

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
    fun maskKeepsLastFourAndHidesShortValues() {
        assertEquals("****1936", LogSanitizer.mask("-2355745319740071936"))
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
