package com.segmentify.demo.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.segmentify.demo.DemoActivity
import com.segmentify.segmentifysdk.R
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload
import java.net.HttpURLConnection
import java.net.URL

/**
 * Shows a push as a notification and reads it back from the intent a tap
 * starts the app with. Nothing here talks to the SDK.
 */
object DemoNotifications {
    private const val CHANNEL = "vela_market_push"
    private const val EXTRA_DATA = "com.segmentify.demo.push.data"
    private const val EXTRA_ACTION = "com.segmentify.demo.push.action"
    private const val EXTRA_NOTIFICATION = "com.segmentify.demo.push.notification"
    private const val EXTRA_HANDLED = "com.segmentify.demo.push.handled"

    /** A tap read from an intent: the push's data, the button if one was tapped, and the notification to take down. */
    class Tap(val data: Map<String, String?>, val actionId: String?, val notificationId: Int?)

    /** Called on the messaging service's worker thread: it loads the image over the network. */
    fun show(context: Context, data: Map<String, String>, payload: SegmentifyPushPayload) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Vela Market", NotificationManager.IMPORTANCE_HIGH))
        }
        val id = (System.currentTimeMillis() and 0x7fffffff).toInt()
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_ic_notification)
            .setContentTitle(payload.title.ifEmpty { "Vela Market" })
            .setContentText(payload.message)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(tapIntent(context, data, id, actionId = null, requestCode = id))
        payload.buttons.forEachIndexed { index, button ->
            // A button does not take the notification down by itself: the activity does, with the id.
            builder.addAction(0, button.title, tapIntent(context, data, id, button.actionId, requestCode = id + 1 + index))
        }
        payload.image?.let(::download)?.let { builder.setLargeIcon(it).setStyle(NotificationCompat.BigPictureStyle().bigPicture(it)) }
        manager.notify(id, builder.build())
    }

    private fun tapIntent(context: Context, data: Map<String, String>, notificationId: Int, actionId: String?, requestCode: Int): PendingIntent {
        val bundle = Bundle()
        data.forEach { (key, value) -> bundle.putString(key, value) }
        val intent = Intent(context, DemoActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_DATA, bundle)
            .putExtra(EXTRA_NOTIFICATION, notificationId)
        if (actionId != null) {
            intent.putExtra(EXTRA_ACTION, actionId)
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /**
     * The tap [intent] carries, once: a second look at the same intent (the
     * activity is created again on rotation) finds nothing.
     *
     * Two shapes arrive. A notification this app showed carries the push's
     * data as one bundle. One the system showed for the app (a message with a
     * `notification` part, while the app was in the background) carries the
     * data fields as the intent's own extras.
     */
    fun tapIn(intent: Intent?): Tap? {
        val extras = intent?.extras ?: return null
        if (extras.getBoolean(EXTRA_HANDLED)) {
            return null
        }
        val own = extras.getBundle(EXTRA_DATA)
        val source = own ?: extras.takeIf { it.containsKey("instanceId") } ?: return null
        val data = source.keySet().associateWith { key -> source.getString(key) }.filterValues { it != null }
        intent.putExtra(EXTRA_HANDLED, true)
        val notificationId = if (extras.containsKey(EXTRA_NOTIFICATION)) extras.getInt(EXTRA_NOTIFICATION) else null
        return Tap(data, extras.getString(EXTRA_ACTION), notificationId)
    }

    fun takeDown(context: Context, notificationId: Int) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(notificationId)
    }

    private fun download(address: String): Bitmap? = try {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        try {
            connection.inputStream.use(BitmapFactory::decodeStream)
        } finally {
            connection.disconnect()
        }
    } catch (e: Exception) {
        // A notification without its picture is still a notification.
        null
    }
}
