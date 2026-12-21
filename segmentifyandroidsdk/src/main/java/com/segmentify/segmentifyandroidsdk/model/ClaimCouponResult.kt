package com.segmentify.segmentifyandroidsdk.model

/**
 * The answer to SegmentifyManager.claimCoupon (SFY-28188).
 *
 * [result] is [WIN], [LOSE] or [UNAVAILABLE]. Only a [WIN] carries the
 * coupon: [code], [couponUrl], [description], [sliceId] and [expiresAt]. Any
 * failure (no network, an error answer, a token that could not be renewed)
 * is [UNAVAILABLE]; show [fallbackText] then.
 */
class ClaimCouponResult(
    val result: String,
    /** The slice of the wheel or the card that was won. */
    val sliceId: String? = null,
    /** The coupon code; put it on the clipboard with SegmentifyManager.copyCouponCode. */
    val code: String? = null,
    val couponUrl: String? = null,
    val description: String? = null,
    /** When the coupon expires, in milliseconds since the epoch. */
    val expiresAt: Long? = null
) {
    /** [OFFER_NOT_AVAILABLE_TEXT] when the result is [UNAVAILABLE], else null. */
    val fallbackText: String?
        get() = if (result == UNAVAILABLE) OFFER_NOT_AVAILABLE_TEXT else null

    override fun toString(): String {
        // The code is the coupon itself: not printed.
        return "ClaimCouponResult(result=$result, sliceId=$sliceId, expiresAt=$expiresAt)"
    }

    companion object {
        const val WIN = "WIN"
        const val LOSE = "LOSE"
        const val UNAVAILABLE = "UNAVAILABLE"

        /** What to show the user when the result is [UNAVAILABLE]. */
        const val OFFER_NOT_AVAILABLE_TEXT = "Offer not available"

        internal fun unavailable() = ClaimCouponResult(UNAVAILABLE)
    }
}
