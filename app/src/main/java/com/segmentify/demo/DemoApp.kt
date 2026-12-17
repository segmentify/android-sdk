package com.segmentify.demo

import android.app.Application
import com.segmentify.segmentifyandroidsdk.SegmentifyManager

class DemoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Before config(), so the first key request is in the drawer too.
        Sdk.observeRequests()
        SegmentifyManager.setPushConfig(DemoConfig.PUSH_URL)
        SegmentifyManager.config(this, DemoConfig.API_KEY, DemoConfig.EVENT_URL, DemoConfig.DOMAIN)
        SegmentifyManager.logStatus(true)
    }
}
