package com.segmentify.segmentifyandroidsdk.model

import android.os.Build
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.utils.PushInteraction

class NotificationModel{

    var deviceToken:String? = null
    var type:NotificationType? = null
    var instanceId:String? = null
    var interactionId:String? = null
    var sdkVersion:String? = null
    var correlationId:String? = null
    // Unifonic reference ids sent back on VIEW/CLICK so the report rows are tied to the send request and the device
    var mccCampaignId:String? = null
    var notificationId:String? = null
    var subscriptionId:String? = null
    // the stored SDK user by default; a push's own userId replaces it on VIEW/CLICK
    var userId : String?=null
    private  var osVersion:String?=null
    private  var os:String?=null
    private  var providerType:String?=null


    init {
        // The Android version (for example "14"), as events send it (SFY-28794).
        osVersion = Build.VERSION.RELEASE
        os = "ANDROID"
        providerType = "FIREBASE"

        var userId_ = SegmentifyManager.clientPreferences?.getUserId()

        if(!userId_.isNullOrEmpty()){
            userId = userId_
        }

    }

    companion object {
        /**
         * Builds a VIEW/CLICK model from a Segmentify push's data map (RemoteMessage.getData()),
         * copying instanceId and the reference ids (correlationId, mccCampaignId, notificationId, subscriptionId,
         * userId) so shown/clicked can be tied to the send request and the device.
         */
        @JvmStatic
        fun fromPushData(data: Map<String, String?>?, type: NotificationType): NotificationModel {
            val model = NotificationModel()
            model.type = type
            model.instanceId = data?.get("instanceId")
            PushInteraction.applyReferenceIds(model, data)
            return model
        }
    }

}
