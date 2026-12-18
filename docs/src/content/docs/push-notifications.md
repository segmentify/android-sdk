---
title: "Push Notifications"
description: "Register the device with Segmentify and report views and clicks of push campaigns."
---

Segmentify sends push campaigns through Firebase Cloud Messaging (FCM). Your app receives and displays the notifications; the SDK registers the device and reports what happens to each notification.

## Set up

Set the push data center **before** `config`:

```kotlin
SegmentifyManager.setPushConfig("https://gimli-eu.segmentify.com")   // your push data center URL
SegmentifyManager.config(this, "YOUR_API_KEY", "https://gandalf-eu.segmentify.com", "www.yourdomain.com")
```

Add Firebase Cloud Messaging to your app as described in the [Firebase documentation](https://firebase.google.com/docs/cloud-messaging/android/client). The SDK does not include Firebase; your app receives the messages and passes them on.

## Register the device token

Send the token to Segmentify whenever you receive or refresh it.

```kotlin
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.model.NotificationType

override fun onNewToken(token: String) {
    val model = NotificationModel()
    model.type = NotificationType.PERMISSION_INFO
    model.deviceToken = token
    SegmentifyManager.sendNotification(model)
}
```

Send the token again on app start as well, so a token issued before the SDK was configured is not lost.

Without a registered token the user cannot be targeted by push campaigns.

## Report views and clicks

Build a `SegmentifyPushPayload` from the incoming message and hand it to the SDK.

```kotlin
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload

class MyFirebaseMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        if (remoteMessage.data.isEmpty()) return

        val payload = SegmentifyPushPayload.from(remoteMessage.data)
        if (payload.title.isNotEmpty() || payload.message.isNotEmpty()) {
            showNotification(payload)   // your own code: build and show the notification
        }
        SegmentifyManager.handlePushReceived(payload)
    }
}
```

When the user taps the notification, report the click from the activity that opens:

```kotlin
SegmentifyManager.handlePushClicked(payload)
```

Keep the values you need (at least `instanceId`) in the notification's intent extras so you can rebuild the payload there, for example with `SegmentifyPushPayload.from(mapOf("instanceId" to instanceId))`. That is enough to report the click, also a button's. To open a button's own link, keep the whole message data (see [Action buttons](#action-buttons)).

`handlePushReceived` reports a view and `handlePushClicked` reports a click. Both need the payload's `instanceId`; a message without one is not a Segmentify campaign and is ignored.

## Action buttons

Push campaigns can carry up to two buttons. The SDK does not display notifications: your app shows the buttons and opens their links, the SDK tells Segmentify that the app can show them and reports which button was tapped.

### Turn it on

Call `enablePushActions()` before **every** registration, including the one in `onNewToken`:

```kotlin
override fun onNewToken(token: String) {
    SegmentifyManager.enablePushActions()
    val model = NotificationModel()
    model.type = NotificationType.PERMISSION_INFO
    model.deviceToken = token
    SegmentifyManager.sendNotification(model)
}
```

The registration then carries `supportsActions: true`, and Segmentify sends this device the button version of bulk push campaigns that have buttons.

:::caution
The button version is a **data-only** FCM message: it has no `notification` block, so Android does not display it for you, not even in the background or when the app is closed. `onMessageReceived` is called in every state, and your app must build and show the notification there. Turn buttons on only in an app version that does this.
:::

The flag is not stored. Segmentify updates `supportsActions` on every registration and stores a missing value as `false`, so one registration without `enablePushActions()` switches the device back to pushes without buttons. To switch it off on purpose, for example in an app update that no longer shows the buttons, call `SegmentifyManager.enablePushActions(false)` before the next registration.

### Show the buttons

`payload.buttons` lists the buttons to show, at most two, each with `actionId` (`action0` or `action1`), `title` (the text from the panel) and `targetUrl` (the button's deeplink, else its tracked link, else its redirect URL). Keep the push's data and the button's `actionId` in the intent of each action:

```kotlin
override fun onMessageReceived(remoteMessage: RemoteMessage) {
    val payload = SegmentifyPushPayload.from(remoteMessage.data)
    val notificationId = (payload.tag ?: payload.instanceId ?: "push").hashCode()
    val builder = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(payload.title)
        .setContentText(payload.message)
        .setAutoCancel(true)
        .setContentIntent(tapIntent(remoteMessage.data, notificationId, null, notificationId * 3))
    payload.buttons.forEachIndexed { index, button ->
        builder.addAction(0, button.title, tapIntent(remoteMessage.data, notificationId, button.actionId, notificationId * 3 + index + 1))
    }
    NotificationManagerCompat.from(this).notify(notificationId, builder.build())
    SegmentifyManager.handlePushReceived(payload)
}

private fun tapIntent(data: Map<String, String>, notificationId: Int, actionId: String?, requestCode: Int): PendingIntent {
    val intent = Intent(this, PushTapActivity::class.java)   // your activity that reports the tap and opens the link
        .putExtra("data", HashMap(data))
        .putExtra("notificationId", notificationId)
        .putExtra("actionId", actionId)
    return PendingIntent.getActivity(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
```

Give each action its own request code, as above: `PendingIntent`s that differ only in their extras are the same `PendingIntent`, so every button would open the last one's link.

### Report the tapped button and open its link

```kotlin
class PushTapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("UNCHECKED_CAST", "DEPRECATION")
        val data = intent.getSerializableExtra("data") as? HashMap<String, String> ?: hashMapOf()
        val actionId = intent.getStringExtra("actionId")
        val payload = SegmentifyPushPayload.from(data)

        // Android does not close the notification when a button is tapped.
        NotificationManagerCompat.from(this).cancel(intent.getIntExtra("notificationId", 0))
        SegmentifyManager.handlePushClicked(payload, actionId)

        val target = payload.buttons.firstOrNull { it.actionId == actionId }?.targetUrl ?: payload.targetUrl
        target?.let {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)))
            } catch (e: ActivityNotFoundException) {
                // No app opens this link (for example a deeplink scheme nobody handles).
            }
        }
        finish()
    }
}
```

A tap on one of the push's buttons is reported as a click with `params.actionId`; any other `actionId`, or `null` for a tap on the notification itself, is reported like `handlePushClicked(payload)`. Both count as one click of the campaign.

## The payload

| Property | Type | Description |
| --- | --- | --- |
| `title`, `message` | `String` | Text of the notification. Empty when not sent. |
| `image`, `icon` | `String?` | Image and icon URLs. |
| `deeplink`, `redirectUrl` | `String?` | Where a tap should lead. |
| `targetUrl` | `String?` | `deeplink` if present, otherwise `redirectUrl`. |
| `instanceId` | `String?` | ID of the push campaign. Needed to report views and clicks. |
| `tag` | `String?` | Notification tag. |
| `actions` | `List<SegmentifyPushAction>` | Action buttons, each with `action`, `title`, `icon`, `redirectUrl`, `deeplink`. An item sent without an `action` name is named by its position (`action0`, `action1`), so `actions[n]` stays the button of `actionUrls[n]`. |
| `actionUrls` | `List<String>` | Tracked link of each button, in the order of `actions`; `""` where a button has none. |
| `buttons` | `List<SegmentifyPushButton>` | The buttons to show (at most two), each with `actionId`, `title`, `targetUrl`. See [Action buttons](#action-buttons). |
| `isV2` | `Boolean` | Whether the message uses the current payload format. |

## Attribute what happens next

After a click, the SDK remembers the campaign so you can attribute the visit that follows:

```kotlin
val utm = SegmentifyManager.getTrackingParameters()
// utm.utm_source = "segmentify", utm.utm_medium = "push", utm.utm_campaign = the campaign's instanceId
```

Add these to the deep link or to your own analytics events if you track campaign sources.

## Checklist

- The push data center URL is set.
- The token is sent on first launch and on every refresh.
- Views are reported when a notification arrives, and clicks when it is tapped.
- The notification opens `targetUrl` when one is present.
- With buttons on: `enablePushActions()` comes before every registration, and the app displays every push itself, also in the background.
