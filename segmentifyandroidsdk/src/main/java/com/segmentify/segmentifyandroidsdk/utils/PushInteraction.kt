package com.segmentify.segmentifyandroidsdk.utils

import com.segmentify.segmentifyandroidsdk.BuildConfig
import com.segmentify.segmentifyandroidsdk.model.NotificationType
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload

object PushInteraction {

    /** The key of the tapped button's id in a CLICK's `params` (SFY-24754). */
    const val ACTION_ID_PARAM = "actionId"

    /**
     * What `supportsActions` the next registrations send: set by
     * `SegmentifyManager.enablePushActions`, not stored on the device.
     * `null` (never set) leaves the field out of the request.
     */
    @Volatile
    internal var pushActionsEnabled: Boolean? = null

    fun resolveInteractionId(instanceId: String, interactionId: String?): String {
        if (interactionId.isNullOrBlank()) return instanceId
        return interactionId
    }

    fun registrationSdkVersion(type: NotificationType?): String? {
        if (type != NotificationType.PERMISSION_INFO) return null
        return BuildConfig.SDK_VERSION
    }

    fun registrationSupportsActions(type: NotificationType?): Boolean? {
        if (type != NotificationType.PERMISSION_INFO) return null
        return pushActionsEnabled
    }

    /**
     * A tap on the push: on one of its buttons when [actionId] is the
     * `actionId` (SegmentifyPushButton) of a button the push has, otherwise on
     * the notification itself. Sends nothing without an `instanceId`.
     */
    fun onPushClicked(payload: SegmentifyPushPayload, actionId: String?, send: (NotificationType, String, String?) -> Unit) {
        val instanceId = payload.instanceId ?: return
        val button = actionId?.takeIf { id -> payload.buttons.any { it.actionId == id } }
        send(NotificationType.CLICK, instanceId, button)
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
