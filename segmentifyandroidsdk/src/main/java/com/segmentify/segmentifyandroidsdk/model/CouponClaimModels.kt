package com.segmentify.segmentifyandroidsdk.model

/**
 * The body of a coupon claim and of a token refresh. For a refresh, [token]
 * is the expired claim token.
 */
internal class CouponClaimRequest(
    val token: String,
    val userId: String,
    val sessionId: String
)

/**
 * What the coupon endpoints answer; fields the backend left out are null.
 * A claim answers [result] WIN, LOSE or UNAVAILABLE (with [reason]
 * TOKEN_EXPIRED when the token has expired); a refresh answers TOKEN with a
 * new [claimToken], or UNAVAILABLE.
 */
internal class CouponClaimAnswer {
    var result: String? = null
    var reason: String? = null
    var claimToken: String? = null
    var sliceId: String? = null
    var code: String? = null
    var couponUrl: String? = null
    var description: String? = null
    var expiresAt: Long? = null
}
