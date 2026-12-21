package com.segmentify.demo.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.segmentify.demo.Sdk
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload

/** Firebase hands the app its token and every data message here. */
class DemoMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        Sdk.push.tokenIs(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data.isEmpty()) {
            return
        }
        val payload = SegmentifyPushPayload.from(data)
        Sdk.push.received(payload)
        if (payload.title.isNotEmpty() || payload.message.isNotEmpty()) {
            DemoNotifications.show(this, data, payload)
        }
    }
}
