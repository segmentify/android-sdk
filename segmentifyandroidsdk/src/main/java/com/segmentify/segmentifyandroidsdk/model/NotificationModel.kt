package com.segmentify.segmentifyandroidsdk.model

import android.os.Build
import com.segmentify.segmentifyandroidsdk.SegmentifyManager

class NotificationModel{

    var deviceToken:String? = null
    var type:NotificationType? = null
    var instanceId:String? = null
    var interactionId:String? = null
    var sdkVersion:String? = null
    private  var userId : String?=null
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

}