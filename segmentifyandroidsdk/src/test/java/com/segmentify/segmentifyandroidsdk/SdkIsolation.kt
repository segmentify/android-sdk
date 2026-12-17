package com.segmentify.segmentifyandroidsdk

import android.os.Looper
import com.segmentify.segmentifyandroidsdk.controller.KeyController
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/**
 * The SDK is one object for the whole test run, so what one test leaves
 * behind (a request that is still out, events waiting for ids) reaches the
 * next test: its answer arrives there, or its failure takes the next test's
 * waiting event with it. As a rule, this ends every test with nothing left.
 */
class SdkIsolation : ExternalResource() {
    override fun before() = leaveNothingBehind()

    override fun after() = leaveNothingBehind()

    companion object {
        /**
         * Cancels the SDK's requests, lets their endings be delivered, and
         * drops the events that were waiting for ids.
         */
        fun leaveNothingBehind() {
            val dispatcher = ConnectionManager.getSyncClient().dispatcher
            val queue = KeyController.pendingEvents
            val deadline = System.currentTimeMillis() + 10_000
            while (true) {
                // Again on every round: a retry that was waiting starts a new call.
                dispatcher.cancelAll()
                // Retrofit hands every ending to the main looper, which runs only when asked.
                shadowOf(Looper.getMainLooper()).idle()
                val quiet = dispatcher.runningCallsCount() + dispatcher.queuedCallsCount() == 0 && !queue.isRequesting
                if (quiet || System.currentTimeMillis() > deadline) {
                    break
                }
                Thread.sleep(10)
            }
            // The ending of a call can be posted just after its call stopped counting.
            shadowOf(Looper.getMainLooper()).idle()
            // Events without a callback are not given up with their key request; they would be sent by the next test.
            queue.forgetWaiting()
            check(!queue.isRequesting) { "a key request did not end within ten seconds of being cancelled" }
        }
    }
}
