package com.segmentify.segmentifyandroidsdk.controller

import com.google.gson.Gson
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.network.AuthInterceptor
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.network.Factories.PushFactory
import com.segmentify.segmentifyandroidsdk.network.NetworkCallback
import com.segmentify.segmentifyandroidsdk.utils.PushResultCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import okhttp3.ResponseBody
import retrofit2.Call


internal object PushController {

    fun sendNotification(notificationModel: NotificationModel, callback: PushResultCallback? = null) {
        send("notification model", "Notification", "Notification Payload", notificationModel, callback) { push ->
            push.sendNotification(notificationModel)
        }
    }

    fun sendNotificationInteraction(notificationModel: NotificationModel) {
        send("notification interaction model", "Notification interaction", "Notification Interaction Payload", notificationModel, null) { push ->
            push.sendNotificationInteraction(notificationModel)
        }
    }

    /**
     * A call that cannot be made is logged, reported to [callback] if there is
     * one, and dropped. Push calls can come from a messaging service the system
     * started before the app configured the SDK.
     *
     * Authentication is added by AuthInterceptor: the authHeader (Unifonic) or
     * the apiKey query parameter, so either one is enough.
     */
    private fun send(
        what: String,
        label: String,
        payloadLabel: String,
        notificationModel: NotificationModel,
        callback: PushResultCallback?,
        call: (PushFactory) -> Call<ResponseBody>
    ) {
        val config = SegmentifyManager.configModel
        val hasAuth = !config.apiKey.isNullOrBlank() || AuthInterceptor.authorizationValue(config.authHeader) != null
        if (SegmentifyManager.clientPreferences == null || !hasAuth) {
            SegmentifyLogger.printErrorLog("Could not send $what: " + ConnectionManager.NOT_CONFIGURED)
            callback?.onError("$label not sent: " + ConnectionManager.NOT_CONFIGURED)
            return
        }
        try {
            if (SegmentifyManager.clientPreferences?.isLogVisible() == true) {
                SegmentifyLogger.printSuccessLog("$payloadLabel : " + Gson().toJson(notificationModel))
            }

            call(ConnectionManager.getPushFactory()).enqueue(object : NetworkCallback<ResponseBody>() {
                override fun onSuccess(response: ResponseBody) {
                    if (SegmentifyManager.clientPreferences?.isLogVisible() == true) {
                        SegmentifyLogger.printSuccessLog("$label sent successfully")
                    }
                    response.close()
                    callback?.onSuccess()
                }

                override fun onGiveUp(error: SegmentifyException) {
                    val message = error.message ?: "Request failed"
                    SegmentifyLogger.printErrorLog("$label failed: $message")
                    callback?.onError(message)
                }
            })
        } catch (e: Exception) {
            SegmentifyLogger.printErrorLog("Error occurred when sending $what, error: $e")
            callback?.onError("$label not sent: $e")
        }
    }
}
