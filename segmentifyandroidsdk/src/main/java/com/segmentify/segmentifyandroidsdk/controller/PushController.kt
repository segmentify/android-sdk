package com.segmentify.segmentifyandroidsdk.controller

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.model.NotificationType
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.network.Factories.PushFactory
import com.segmentify.segmentifyandroidsdk.network.NetworkCallback
import com.segmentify.segmentifyandroidsdk.utils.PushInteraction
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import okhttp3.ResponseBody
import retrofit2.Call


internal object PushController {

    private val gson = Gson()

    private const val SDK_VERSION = "sdkVersion"
    private const val SUPPORTS_ACTIONS = "supportsActions"
    private const val PARAMS = "params"

    /**
     * The notification as the app's model holds it now. A push request that
     * fails is sent again seconds later; sending this copy means the retry is
     * the same request whatever the app does with its model in between.
     */
    private fun snapshot(notificationModel: NotificationModel): JsonObject =
        gson.toJsonTree(notificationModel).asJsonObject

    fun sendNotification(notificationModel: NotificationModel) {
        val notification = snapshot(notificationModel)
        // The SDK version goes only on a registration (SFY-24751), and on what is
        // sent: the app's model is not written to (SFY-28805).
        val sdkVersion = PushInteraction.registrationSdkVersion(notificationModel.type)
        if (sdkVersion == null) {
            notification.remove(SDK_VERSION)
        } else {
            notification.addProperty(SDK_VERSION, sdkVersion)
        }
        // Whether the app shows push buttons (SFY-24754): only on a registration,
        // and only once the app has said so; the backend stores a missing value as false.
        val supportsActions = PushInteraction.registrationSupportsActions(notificationModel.type)
        if (supportsActions == null) {
            notification.remove(SUPPORTS_ACTIONS)
        } else {
            notification.addProperty(SUPPORTS_ACTIONS, supportsActions)
        }
        send("notification model") { push, apiKey -> push.postSubscription(notification, apiKey) }
    }

    /** [actionId]: the tapped button of a CLICK, sent as `params.actionId` (SFY-24754). */
    fun sendNotificationInteraction(notificationModel: NotificationModel, actionId: String? = null) {
        val notification = snapshot(notificationModel)
        if (actionId != null && notificationModel.type == NotificationType.CLICK) {
            val params = JsonObject()
            params.addProperty(PushInteraction.ACTION_ID_PARAM, actionId)
            notification.add(PARAMS, params)
        }
        send("notification interaction model") { push, apiKey -> push.postInteraction(notification, apiKey) }
    }

    /**
     * Push calls have no callback, so a call that cannot be made is logged and
     * dropped. They can come from a messaging service the system started
     * before the app configured the SDK.
     */
    private fun send(what: String, call: (PushFactory, String) -> Call<ResponseBody>) {
        val apiKey = SegmentifyManager.configModel.apiKey
        if (SegmentifyManager.clientPreferences == null || apiKey.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("Could not send $what: " + ConnectionManager.NOT_CONFIGURED)
            return
        }
        try {
            call(ConnectionManager.getPushFactory(), apiKey).enqueue(object : NetworkCallback<ResponseBody>() {
                override fun onSuccess(response: ResponseBody) {
                    response.close()
                }
            })
        } catch (e: Exception) {
            SegmentifyLogger.printErrorLog("Error occurred when sending $what, error: $e")
        }
    }
}
