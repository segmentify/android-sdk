package com.segmentify.demo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.segmentify.demo.push.DemoNotifications
import com.segmentify.demo.ui.DemoScreen
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload

class DemoActivity : ComponentActivity() {

    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Sdk.push.permissionIs(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // What the system already knows: a permission given earlier, and the device's token.
        if (notificationsAllowed()) {
            Sdk.push.permissionIs(true)
        }
        FirebaseMessaging.getInstance().token.addOnSuccessListener { Sdk.push.tokenIs(it) }
        tapped(intent)
        setContent { DemoScreen(onAskPermission = ::askForNotifications) }
    }

    /** A notification tapped while the app is open: the activity is single-top, so the tap arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        tapped(intent)
    }

    private fun tapped(intent: Intent?) {
        val tap = DemoNotifications.tapIn(intent) ?: return
        tap.notificationId?.let { DemoNotifications.takeDown(this, it) }
        Sdk.push.tapped(SegmentifyPushPayload.from(tap.data), tap.actionId)
    }

    private fun notificationsAllowed(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(this).areNotificationsEnabled()
        }

    /** Before Android 13 there is nothing to ask: notifications are on unless the user turned them off. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            Sdk.push.permissionIs(notificationsAllowed())
        }
    }
}
