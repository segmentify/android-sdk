package com.segmentify.demo

import com.segmentify.demo.coupon.CouponEvents
import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult

/**
 * Writes down what the coupons screen would ask the SDK. A claim waits in
 * [held], by instanceId, until the test answers it with [answer].
 */
class FakeCouponEvents : CouponEvents {
    val sent = mutableListOf<String>()
    val held = LinkedHashMap<String, (ClaimCouponResult) -> Unit>()

    override fun claimCoupon(token: String, instanceId: String, onResult: (ClaimCouponResult) -> Unit) {
        sent += "CLAIM $instanceId $token"
        held[instanceId] = onResult
    }

    override fun copyCouponCode(code: String) {
        sent += "COPY $code"
    }

    /** Answers the claim of [instanceId] that is waiting; fails the test when none is. */
    fun answer(instanceId: String, result: ClaimCouponResult) {
        val onResult = held.remove(instanceId) ?: throw AssertionError("no claim of $instanceId is waiting")
        onResult(result)
    }
}
