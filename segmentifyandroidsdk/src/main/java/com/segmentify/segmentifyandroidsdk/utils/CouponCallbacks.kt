package com.segmentify.segmentifyandroidsdk.utils

import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult
import com.segmentify.segmentifyandroidsdk.model.CouponCampaign

/**
 * Hears the coupon campaigns of event answers (SFY-28188). Called on the main
 * thread, once for every event answer that has at least one; never with an
 * empty list.
 */
fun interface CouponCampaignListener {
    fun onCouponCampaigns(campaigns: List<CouponCampaign>)
}

/** The answer to SegmentifyManager.claimCoupon; called once, on the main thread. */
fun interface ClaimCouponCallback {
    fun onResult(result: ClaimCouponResult)
}
