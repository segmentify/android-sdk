package com.segmentify.segmentifyandroidsdk

import android.os.Build
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.model.PageModel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SFY-28794: push subscriptions report the OS version the way events do. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationModelTest {

    @Test
    fun theSubscriptionSendsTheAndroidVersionLikeEvents() {
        val subscription = Gson().toJsonTree(NotificationModel()) as JsonObject
        val event = Gson().toJsonTree(PageModel()) as JsonObject

        assertEquals(Build.VERSION.RELEASE, subscription.get("osVersion").asString)
        assertEquals(event.get("osversion").asString, subscription.get("osVersion").asString)
    }
}
