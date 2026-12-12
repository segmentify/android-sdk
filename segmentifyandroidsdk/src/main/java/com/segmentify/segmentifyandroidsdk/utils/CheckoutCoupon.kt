package com.segmentify.segmentifyandroidsdk.utils

object CheckoutCoupon {

    // A blank coupon is not a coupon: send no key instead of "coupon":"".
    fun normalize(coupon: String?): String? = coupon?.trim()?.takeIf { it.isNotEmpty() }
}
