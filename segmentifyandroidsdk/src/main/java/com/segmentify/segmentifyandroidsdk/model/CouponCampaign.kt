package com.segmentify.segmentifyandroidsdk.model

/**
 * An engagement campaign of an event answer whose coupon comes from a pool
 * (scratch, wheel of fortune, countdown) (SFY-28188). The app shows the
 * campaign and, when the user plays it, passes [claimToken] and [instanceId]
 * to SegmentifyManager.claimCoupon to learn whether a coupon was won.
 */
data class CouponCampaign(
    /** The campaign's id, for example "eng_123". */
    val instanceId: String,
    /** The campaign's type, for example "POP_UP_BANNER_COUNTDOWN". */
    val type: String?,
    /** The one-time token that claims the campaign's coupon. Do not log it. */
    val claimToken: String
) {
    override fun toString(): String {
        // The token claims the coupon: not printed, so a logged campaign does not leak it.
        return "CouponCampaign(instanceId=$instanceId, type=$type, claimToken=<redacted>)"
    }
}
