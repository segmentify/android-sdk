package com.segmentify.segmentifyandroidsdk.controller

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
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
        send("notification model") { push, apiKey -> push.postSubscription(notification, apiKey) }
    }

    fun sendNotificationInteraction(notificationModel: NotificationModel) {
        val notification = snapshot(notificationModel)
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
