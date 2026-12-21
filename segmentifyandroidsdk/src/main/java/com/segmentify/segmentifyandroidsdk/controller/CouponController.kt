package com.segmentify.segmentifyandroidsdk.controller

import android.os.Handler
import android.os.Looper
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult
import com.segmentify.segmentifyandroidsdk.model.CouponCampaign
import com.segmentify.segmentifyandroidsdk.model.CouponClaimAnswer
import com.segmentify.segmentifyandroidsdk.model.CouponClaimRequest
import com.segmentify.segmentifyandroidsdk.model.EventResponseModel
import com.segmentify.segmentifyandroidsdk.model.SearchEventResponseModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedEventResponseModel
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.network.Factories.CouponFactory
import com.segmentify.segmentifyandroidsdk.utils.ClaimCouponCallback
import com.segmentify.segmentifyandroidsdk.utils.CouponCampaignListener
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coupons of pool-linked engagement campaigns (SFY-28188): the campaigns an
 * event answer carries, and claiming a campaign's coupon.
 *
 * Nothing here logs a claim token, a coupon code or a request or response
 * body; the HTTP client of the coupon endpoints does not log either.
 */
internal object CouponController {

    private const val TOKEN_EXPIRED = "TOKEN_EXPIRED"
    private const val TOKEN = "TOKEN"

    @Volatile
    var campaignListener: CouponCampaignListener? = null

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    private val gson = Gson()

    // Coupon campaigns of event answers.

    /**
     * Hands the coupon campaigns of an event answer to the app's listener, on
     * the main thread. Does nothing without a listener or without a coupon
     * campaign; a part of the answer it cannot read is skipped.
     */
    fun deliverCampaigns(response: Any?) {
        val listener = campaignListener ?: return
        val campaigns = try {
            couponCampaigns(campaignsOf(response))
        } catch (e: RuntimeException) {
            SegmentifyLogger.printErrorLog("The campaigns of an event answer could not be read: ${e.javaClass.simpleName}")
            return
        }
        if (campaigns.isEmpty()) {
            return
        }
        mainHandler.post { listener.onCouponCampaigns(campaigns) }
    }

    /** The `campaigns` field of an event answer, whichever type it was read as. */
    private fun campaignsOf(response: Any?): JsonElement? {
        return when (response) {
            is EventResponseModel -> response.campaigns
            is SearchEventResponseModel -> response.campaigns
            is SearchFacetedEventResponseModel -> response.campaigns
            // Events nobody reads an answer of are read as maps.
            is Map<*, *> -> response["campaigns"]?.let { gson.toJsonTree(it) }
            else -> null
        }
    }

    /**
     * The campaigns, an array of arrays of campaign objects, that carry a
     * claim token. Campaigns without one are not coupon campaigns.
     */
    internal fun couponCampaigns(campaigns: JsonElement?): List<CouponCampaign> {
        val found = ArrayList<CouponCampaign>()
        collect(campaigns, found, depth = 0)
        return found
    }

    private fun collect(element: JsonElement?, into: MutableList<CouponCampaign>, depth: Int) {
        when (element) {
            is JsonArray -> if (depth < 2) element.forEach { collect(it, into, depth + 1) }
            is JsonObject -> {
                val token = text(element, "claimToken")?.takeIf { it.isNotBlank() } ?: return
                into.add(CouponCampaign(text(element, "instanceId").orEmpty(), text(element, "type"), token))
            }
            else -> {}
        }
    }

    private fun text(campaign: JsonObject, name: String): String? {
        val value = campaign.get(name)
        return if (value != null && value.isJsonPrimitive && value.asJsonPrimitive.isString) value.asString else null
    }

    // Claiming a coupon.

    /**
     * Claims the coupon of the campaign [instanceId] with its claim [token],
     * for the stored user and session. One request; when the token has
     * expired, one refresh and one claim with the new token. Every failure is
     * UNAVAILABLE. [callback] is called once, on the main thread.
     */
    fun claim(token: String, instanceId: String, callback: ClaimCouponCallback) {
        val answered = AtomicBoolean(false)
        val finish: (ClaimCouponResult) -> Unit = { result ->
            if (answered.compareAndSet(false, true)) {
                mainHandler.post { callback.onResult(result) }
            }
        }
        val preferences = SegmentifyManager.clientPreferences
        val apiKey = SegmentifyManager.configModel.apiKey
        // The ids the token was issued for, as stored: a claim does not start or end a session.
        val userId = preferences?.getUserId()
        val sessionId = preferences?.getSessionId()
        val factory = try {
            ConnectionManager.getCouponFactory()
        } catch (e: SegmentifyException) {
            null
        }
        if (token.isBlank() || apiKey.isNullOrBlank() || userId.isNullOrBlank() || sessionId.isNullOrBlank() || factory == null) {
            SegmentifyLogger.printErrorLog(
                "Coupon of $instanceId not claimed: the SDK is not configured, has no user id and session id yet, or the token is empty"
            )
            finish(ClaimCouponResult.unavailable())
            return
        }
        claimWith(factory, apiKey, CouponClaimRequest(token, userId, sessionId), instanceId, refreshed = false, finish = finish)
    }

    private fun claimWith(
        factory: CouponFactory,
        apiKey: String,
        request: CouponClaimRequest,
        instanceId: String,
        refreshed: Boolean,
        finish: (ClaimCouponResult) -> Unit
    ) {
        ask(instanceId, "claim", finish, { factory.claim(request, apiKey) }) { answer ->
            when (answer.result) {
                ClaimCouponResult.WIN -> finish(
                    ClaimCouponResult(
                        ClaimCouponResult.WIN,
                        sliceId = answer.sliceId,
                        code = answer.code,
                        couponUrl = answer.couponUrl,
                        description = answer.description,
                        expiresAt = answer.expiresAt
                    )
                )
                ClaimCouponResult.LOSE -> finish(ClaimCouponResult(ClaimCouponResult.LOSE))
                ClaimCouponResult.UNAVAILABLE ->
                    if (answer.reason == TOKEN_EXPIRED && !refreshed) {
                        refresh(factory, apiKey, request, instanceId, finish)
                    } else {
                        finish(ClaimCouponResult.unavailable())
                    }
                else -> {
                    SegmentifyLogger.printErrorLog("Coupon of $instanceId: unknown claim result")
                    finish(ClaimCouponResult.unavailable())
                }
            }
        }
    }

    /** Asks for a new token in place of the expired one in [expired], then claims once with it. */
    private fun refresh(
        factory: CouponFactory,
        apiKey: String,
        expired: CouponClaimRequest,
        instanceId: String,
        finish: (ClaimCouponResult) -> Unit
    ) {
        ask(instanceId, "token refresh", finish, { factory.refreshToken(expired, apiKey) }) { answer ->
            val newToken = answer.claimToken
            if (answer.result == TOKEN && !newToken.isNullOrBlank()) {
                val request = CouponClaimRequest(newToken, expired.userId, expired.sessionId)
                claimWith(factory, apiKey, request, instanceId, refreshed = true, finish = finish)
            } else {
                finish(ClaimCouponResult.unavailable())
            }
        }
    }

    /**
     * Makes one request, without retries, and hands a 2xx answer with a body
     * to [onAnswer]; anything else ends the claim as UNAVAILABLE. Logs only
     * what went wrong, never a body.
     */
    private fun ask(
        instanceId: String,
        what: String,
        finish: (ClaimCouponResult) -> Unit,
        call: () -> Call<CouponClaimAnswer>,
        onAnswer: (CouponClaimAnswer) -> Unit
    ) {
        try {
            call().enqueue(object : Callback<CouponClaimAnswer> {
                override fun onResponse(call: Call<CouponClaimAnswer>, response: Response<CouponClaimAnswer>) {
                    val answer = if (response.isSuccessful) response.body() else null
                    if (answer == null) {
                        SegmentifyLogger.printErrorLog("Coupon $what of $instanceId failed: HTTP ${response.code()}")
                        finish(ClaimCouponResult.unavailable())
                        return
                    }
                    try {
                        onAnswer(answer)
                    } catch (e: RuntimeException) {
                        SegmentifyLogger.printErrorLog("Coupon $what of $instanceId failed: ${e.javaClass.simpleName}")
                        finish(ClaimCouponResult.unavailable())
                    }
                }

                override fun onFailure(call: Call<CouponClaimAnswer>, t: Throwable) {
                    // The class only: a parser's message can quote the answer.
                    SegmentifyLogger.printErrorLog("Coupon $what of $instanceId failed: ${t.javaClass.simpleName}")
                    finish(ClaimCouponResult.unavailable())
                }
            })
        } catch (e: RuntimeException) {
            SegmentifyLogger.printErrorLog("Coupon $what of $instanceId could not be sent: ${e.javaClass.simpleName}")
            finish(ClaimCouponResult.unavailable())
        }
    }
}
