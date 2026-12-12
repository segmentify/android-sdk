package com.segmentify.segmentifyandroidsdk.model

import com.google.gson.annotations.SerializedName
import com.segmentify.segmentifyandroidsdk.BuildConfig
import com.segmentify.segmentifyandroidsdk.SegmentifyManager

open class SegmentifyObject{
    var userId : String? = SegmentifyManager.clientPreferences?.getUserId()
    var sessionId : String? = SegmentifyManager.clientPreferences?.getSessionId()

    @SerializedName("name")
    var eventName : String? = null

    var pageUrl : String? = null
    var currency : String? = null
    var lang : String? = null
    var params : Map<String,Object>? = null
    var nextPage : Boolean? = null
    var os : String? = "android"
    var device : String? = "android"
    var osversion : String? = android.os.Build.VERSION.RELEASE
    var advertisingIdentifier : String? = null
    var appVersion : String? = null
    var sdkVersion : String? = BuildConfig.SDK_VERSION
    var testMode:Boolean? = false
    var region : String? = ""
}