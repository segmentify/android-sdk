package com.segmentify.segmentifyandroidsdk.utils

import com.segmentify.segmentifyandroidsdk.BuildConfig
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.model.NotificationType
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload

object PushInteraction {

    /** Key push-sender uses for the send request's correlationId in the push data. */
    const val CORRELATION_ID_KEY = "correlationId"

    /** Keys push-sender uses for the Unifonic reference ids in the push data. */
    const val USER_ID_KEY = "userId"
    const val MCC_CAMPAIGN_ID_KEY = "mccCampaignId"
    const val NOTIFICATION_ID_KEY = "notificationId"
    const val SUBSCRIPTION_ID_KEY = "subscriptionId"

    /** Reads the correlationId from a Segmentify push's data map (RemoteMessage.getData()). */
    @JvmStatic
    fun correlationIdFrom(data: Map<String, String?>?): String? = normalizeCorrelationId(data?.get(CORRELATION_ID_KEY))

    /** push-sender sends "" when a push has no correlationId; treat blank as absent so it is not reported. */
    @JvmStatic
    fun normalizeCorrelationId(value: String?): String? = normalizeId(value)

    /** push-sender leaves out or blanks the reference ids it has no value for; blank is treated as absent. */
    @JvmStatic
    fun normalizeId(value: String?): String? = if (value.isNullOrBlank()) null else value

    /**
     * Copies the reference ids of the push (correlationId, mccCampaignId, notificationId, subscriptionId and the
     * userId the push was sent to) onto a VIEW/CLICK model, so the shown/clicked report rows can be tied to the
     * send request and the device. The userId stays the stored SDK user when the push has none.
     */
    @JvmStatic
    fun applyReferenceIds(model: NotificationModel, payload: SegmentifyPushPayload) {
        model.correlationId = normalizeId(payload.correlationId)
        model.mccCampaignId = normalizeId(payload.mccCampaignId)
        model.notificationId = normalizeId(payload.notificationId)
        model.subscriptionId = normalizeId(payload.subscriptionId)
        normalizeId(payload.userId)?.let { model.userId = it }
    }

    /** Same as [applyReferenceIds] for a raw push data map (RemoteMessage.getData()). */
    @JvmStatic
    fun applyReferenceIds(model: NotificationModel, data: Map<String, String?>?) {
        model.correlationId = correlationIdFrom(data)
        model.mccCampaignId = normalizeId(data?.get(MCC_CAMPAIGN_ID_KEY))
        model.notificationId = normalizeId(data?.get(NOTIFICATION_ID_KEY))
        model.subscriptionId = normalizeId(data?.get(SUBSCRIPTION_ID_KEY))
        normalizeId(data?.get(USER_ID_KEY))?.let { model.userId = it }
    }

    /** Drops blank reference ids an app may have set by hand, so they are not reported. */
    @JvmStatic
    fun normalizeReferenceIds(model: NotificationModel) {
        model.correlationId = normalizeId(model.correlationId)
        model.mccCampaignId = normalizeId(model.mccCampaignId)
        model.notificationId = normalizeId(model.notificationId)
        model.subscriptionId = normalizeId(model.subscriptionId)
    }

    fun resolveInteractionId(instanceId: String, interactionId: String?): String {
        if (interactionId.isNullOrBlank()) return instanceId
        return interactionId
    }

    fun registrationSdkVersion(type: NotificationType?): String? {
        if (type != NotificationType.PERMISSION_INFO) return null
        return BuildConfig.SDK_VERSION
    }

    fun onPushReceived(payload: SegmentifyPushPayload, send: (NotificationType, String) -> Unit) {
        sendWithInstanceId(payload, NotificationType.VIEW, send)
    }

    fun onPushClicked(payload: SegmentifyPushPayload, send: (NotificationType, String) -> Unit) {
        sendWithInstanceId(payload, NotificationType.CLICK, send)
    }

    private fun sendWithInstanceId(payload: SegmentifyPushPayload, type: NotificationType, send: (NotificationType, String) -> Unit) {
        val instanceId = payload.instanceId ?: return
        send(type, instanceId)
    }
}
