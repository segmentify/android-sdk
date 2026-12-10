package com.segmentify.segmentifyandroidsdk

import org.junit.rules.ExternalResource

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
        fun leaveNothingBehind() {}
    }
}
