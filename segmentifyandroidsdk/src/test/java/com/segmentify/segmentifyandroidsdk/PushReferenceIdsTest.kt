package com.segmentify.segmentifyandroidsdk

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.model.NotificationType
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload
import com.segmentify.segmentifyandroidsdk.utils.PushInteraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// All ids below are made up.
// NotificationModel reads Build.VERSION and SegmentifyManager when it is created, so this runs on
// Robolectric like NotificationModelTest; on the plain JVM stub android.jar those are not usable.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PushReferenceIdsTest {

    /** The FCM data push-sender sends for a Unifonic push (keys as in push-sender's NativePayloadData). */
    private val pushSenderData: Map<String, String?> = mapOf(
        "title" to "Title",
        "message" to "Message",
        "instanceId" to "DIRECT_SEND_OTP",
        "apiKey" to "api-key-0000",
        "dataCenterUrl" to "https://dc.example.com/",
        "actions" to "",
        "actionUrls" to "",
        "correlationId" to "corr-0001",
        "mccCampaignId" to "mcc-0001",
        "ucAccountId" to "uc-account-0001",
        "userId" to "push-user-0001",
        "notificationId" to "notif-0001",
        "subscriptionId" to "sub-0001"
    )

    private fun assertAllIds(model: NotificationModel) {
        assertEquals("corr-0001", model.correlationId)
        assertEquals("mcc-0001", model.mccCampaignId)
        assertEquals("notif-0001", model.notificationId)
        assertEquals("sub-0001", model.subscriptionId)
        assertEquals("push-user-0001", model.userId)
    }

    @Test
    fun pushSenderDataGivesAllIdsOnTheModel() {
        val model = NotificationModel()

        PushInteraction.applyReferenceIds(model, pushSenderData)

        assertAllIds(model)
    }

    @Test
    fun payloadOverloadGivesTheSameIds() {
        val model = NotificationModel()

        PushInteraction.applyReferenceIds(model, SegmentifyPushPayload.from(pushSenderData))

        assertAllIds(model)
    }

    @Test
    fun fromPushDataCopiesInstanceIdTypeAndAllIds() {
        val model = NotificationModel.fromPushData(pushSenderData, NotificationType.CLICK)

        assertEquals(NotificationType.CLICK, model.type)
        assertEquals("DIRECT_SEND_OTP", model.instanceId)
        assertAllIds(model)
    }

    @Test
    fun pushUserIdReplacesTheStoredUser() {
        val model = NotificationModel()
        model.userId = "stored-user"

        PushInteraction.applyReferenceIds(model, mapOf("instanceId" to "ins-1", "userId" to "push-user-0001"))

        assertEquals("push-user-0001", model.userId)
    }

    @Test
    fun missingOrBlankPushUserIdKeepsTheStoredUser() {
        val missing = NotificationModel().apply { userId = "stored-user" }
        val blank = NotificationModel().apply { userId = "stored-user" }

        PushInteraction.applyReferenceIds(missing, mapOf("instanceId" to "ins-1"))
        PushInteraction.applyReferenceIds(blank, mapOf("instanceId" to "ins-1", "userId" to " "))

        assertEquals("stored-user", missing.userId)
        assertEquals("stored-user", blank.userId)
    }

    @Test
    fun blankPushIdsBecomeNull() {
        val model = NotificationModel()

        PushInteraction.applyReferenceIds(model, mapOf(
            "instanceId" to "ins-1", "correlationId" to "", "mccCampaignId" to " ",
            "notificationId" to "", "subscriptionId" to null
        ))

        assertNull(model.correlationId)
        assertNull(model.mccCampaignId)
        assertNull(model.notificationId)
        assertNull(model.subscriptionId)
    }

    @Test
    fun nullDataLeavesAllIdsEmpty() {
        val model = NotificationModel()

        PushInteraction.applyReferenceIds(model, null as Map<String, String?>?)

        assertNull(model.correlationId)
        assertNull(model.notificationId)
    }

    @Test
    fun normalizeReferenceIdsDropsBlankIdsSetByHand() {
        val model = NotificationModel().apply {
            correlationId = " "
            mccCampaignId = ""
            notificationId = "notif-0001"
            subscriptionId = " "
        }

        PushInteraction.normalizeReferenceIds(model)

        assertNull(model.correlationId)
        assertNull(model.mccCampaignId)
        assertEquals("notif-0001", model.notificationId)
        assertNull(model.subscriptionId)
    }

    @Test
    fun interactionBodyCarriesTheIdsAndLeavesOutMissingOnes() {
        val withIds = NotificationModel.fromPushData(pushSenderData, NotificationType.VIEW)
        val withoutIds = NotificationModel.fromPushData(mapOf("instanceId" to "ins-1"), NotificationType.VIEW)

        val body = JsonParser.parseString(Gson().toJson(withIds)).asJsonObject
        val legacyBody = JsonParser.parseString(Gson().toJson(withoutIds)).asJsonObject

        assertEquals("corr-0001", body.get("correlationId").asString)
        assertEquals("mcc-0001", body.get("mccCampaignId").asString)
        assertEquals("notif-0001", body.get("notificationId").asString)
        assertEquals("sub-0001", body.get("subscriptionId").asString)
        assertEquals("push-user-0001", body.get("userId").asString)
        // ucAccountId is taken from the account by gimli, never sent by the SDK
        assertFalse(body.has("ucAccountId"))
        // a push without ids (non-Unifonic) sends the same body as before
        for (key in listOf("correlationId", "mccCampaignId", "notificationId", "subscriptionId", "ucAccountId")) {
            assertFalse("$key should be left out", legacyBody.has(key))
        }
    }
}
