package com.segmentify.demo

import com.segmentify.demo.push.PushEvents
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload

/** Writes down what the push flow would send. */
class FakePushEvents : PushEvents {
    val sent = mutableListOf<String>()

    override fun register(token: String) {
        sent += "PERMISSION_INFO $token"
    }

    override fun received(payload: SegmentifyPushPayload) {
        sent += "VIEW ${payload.instanceId}"
    }

    override fun clicked(payload: SegmentifyPushPayload, actionId: String?) {
        sent += "CLICK ${payload.instanceId}" + (actionId?.let { " $it" } ?: "")
    }
}
