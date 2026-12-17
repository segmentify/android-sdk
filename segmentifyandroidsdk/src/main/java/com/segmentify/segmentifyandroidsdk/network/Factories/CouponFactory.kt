package com.segmentify.segmentifyandroidsdk.network.Factories

import com.segmentify.segmentifyandroidsdk.model.CouponClaimAnswer
import com.segmentify.segmentifyandroidsdk.model.CouponClaimRequest
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * The coupon claim endpoints (SFY-28188). Served on the events' base URL, by
 * a client that logs nothing: the bodies carry the claim token and the coupon
 * code (see ConnectionManager.getCouponFactory).
 */
internal interface CouponFactory {

    @POST("/coupon/claim/v1.json")
    fun claim(@Body request: CouponClaimRequest, @Query("apiKey") apiKey: String): Call<CouponClaimAnswer>

    /** [request] carries the expired token. */
    @POST("/coupon/claim-token/v1.json")
    fun refreshToken(@Body request: CouponClaimRequest, @Query("apiKey") apiKey: String): Call<CouponClaimAnswer>
}
