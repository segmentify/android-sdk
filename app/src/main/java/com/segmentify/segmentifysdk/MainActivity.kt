package com.segmentify.segmentifysdk

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.Image
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.model.NotificationType
import com.segmentify.segmentifyandroidsdk.utils.PushInteraction

class MainActivity : AppCompatActivity() {

    private val TAG = "DeepLinkManager"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        checkPermissions()
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) {
            return
        }

        if (intent.hasExtra("instanceId")) {
            val instanceId = intent.getStringExtra("instanceId")
            val referenceIdKeys = listOf(PushInteraction.CORRELATION_ID_KEY, PushInteraction.MCC_CAMPAIGN_ID_KEY,
                PushInteraction.NOTIFICATION_ID_KEY, PushInteraction.SUBSCRIPTION_ID_KEY, PushInteraction.USER_ID_KEY)
            val referenceIds = referenceIdKeys.associateWith { intent.getStringExtra(it) }
            intent.removeExtra("instanceId")
            referenceIdKeys.forEach { intent.removeExtra(it) }
            if (!instanceId.isNullOrEmpty()) {
                val model = NotificationModel()
                model.type = NotificationType.CLICK
                model.instanceId = instanceId
                PushInteraction.applyReferenceIds(model, referenceIds)
                SegmentifyManager.sendNotificationInteraction(model)
            }
        }

        if (intent.hasExtra("deeplink")) {
            val deepLinkUrl = intent.getStringExtra("deeplink")
            processDeepLink(deepLinkUrl, intent.getStringExtra("pushimage"))
        } else if (intent.data != null) {
            val deepLinkUrl = intent.data.toString()
            processDeepLink(deepLinkUrl,intent.getStringExtra("pushimage"))
        } else {
            Log.w(TAG, "no deeplink.")
        }
    }

    private fun processDeepLink(url: String?, image: String?) {
        if (url.isNullOrEmpty()) {
            return
        }

        try {
            val uri = Uri.parse(url)
            val host = uri.host // "product", "category" vb.

            if (host == "product") {
                val productId = uri.getQueryParameter("id")

                if (!productId.isNullOrEmpty()) {
                    val detailIntent = Intent(this, ProductDetailActivity::class.java)
                    detailIntent.putExtra("PRODUCT_ID", productId)
                    detailIntent.putExtra("PUSH_IMAGE", image)
                    startActivity(detailIntent)
                } else {
                    Toast.makeText(this, "product not found.", Toast.LENGTH_SHORT).show()
                }
            } else {
                Log.w(TAG, "Unknown Host: $host")
            }
        } catch (e: Exception) {
            Log.e(TAG, "DeepLink parse error: ${e.message}")
        }
    }

    private fun checkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001
                )
            }
        }
    }
}
