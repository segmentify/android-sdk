package com.segmentify.demo.coupon

import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult
import com.segmentify.segmentifyandroidsdk.model.CouponCampaign
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * What the coupons screen asks the SDK (SFY-28188). The app's implementation
 * calls SegmentifyManager; tests bring a fake.
 */
interface CouponEvents {
    /** Claims the coupon of [instanceId] with its one-time [token]; [onResult] is called once. */
    fun claimCoupon(token: String, instanceId: String, onResult: (ClaimCouponResult) -> Unit)

    /** Puts a won [code] on the clipboard. */
    fun copyCouponCode(code: String)
}

/** Where the claim of one coupon campaign stands. */
sealed interface ClaimState {
    /** Not played yet. */
    data object Idle : ClaimState

    /** Played; the answer is on its way. */
    data object Claiming : ClaimState

    /** A coupon was won. [expiresAt] is in milliseconds since the epoch. */
    data class Won(val code: String, val description: String?, val couponUrl: String?, val expiresAt: Long?) : ClaimState {
        // The code is the coupon itself: not printed.
        override fun toString() = "Won(description=$description, couponUrl=$couponUrl, expiresAt=$expiresAt)"
    }

    /** Played and lost. */
    data object Lost : ClaimState

    /** The claim did not go through; [text] is what to show the user. */
    data class Unavailable(val text: String) : ClaimState
}

/**
 * The coupon campaigns of event answers and their claims, kept in memory like
 * the basket (SFY-28188).
 *
 * The SDK hands the campaigns of every event answer to [receive]. A claim
 * token is single use: it is spent when the campaign is played, so a second
 * tap while the claim is on its way, or a tap after the answer, claims
 * nothing. Only a newer token for the same campaign can be played again.
 * Called on the main thread only, as the SDK's listener and callbacks are.
 */
class Coupons(private val events: CouponEvents) {
    private val received = MutableStateFlow<List<CouponCampaign>>(emptyList())
    private val claims = MutableStateFlow<Map<String, ClaimState>>(emptyMap())
    private val spentTokens = mutableSetOf<String>()

    /** The latest campaigns, newest first, one per instanceId. */
    val campaigns: StateFlow<List<CouponCampaign>> = received

    /** The claim of each campaign that was played, by instanceId. */
    val states: StateFlow<Map<String, ClaimState>> = claims

    /** The campaigns of one event answer. A campaign seen before moves to the top with its newer token. */
    fun receive(campaigns: List<CouponCampaign>) {
        val fresh = campaigns.distinctBy { it.instanceId }
        val ids = fresh.map { it.instanceId }.toSet()
        received.update { before -> fresh + before.filter { it.instanceId !in ids } }
    }

    fun state(instanceId: String): ClaimState = claims.value[instanceId] ?: ClaimState.Idle

    /** Whether [instanceId] can be played now: its token was never used and no claim of it is on its way. */
    fun canPlay(instanceId: String): Boolean {
        val campaign = find(instanceId) ?: return false
        return state(instanceId) != ClaimState.Claiming && campaign.claimToken !in spentTokens
    }

    /** Claims the coupon of [instanceId]. Returns false, and sends nothing, when it cannot be played. */
    fun play(instanceId: String): Boolean {
        val campaign = find(instanceId)
        if (campaign == null || !canPlay(instanceId)) {
            return false
        }
        spentTokens += campaign.claimToken
        claims.update { it + (instanceId to ClaimState.Claiming) }
        events.claimCoupon(campaign.claimToken, instanceId) { result ->
            claims.update { it + (instanceId to stateOf(result)) }
        }
        return true
    }

    /** Copies the code won on [instanceId]; does nothing when nothing was won there. */
    fun copyCode(instanceId: String) {
        val won = state(instanceId) as? ClaimState.Won ?: return
        events.copyCouponCode(won.code)
    }

    /** Forgets every campaign and claim without telling the SDK: for "start over", whose new user gets new tokens. */
    fun clear() {
        received.value = emptyList()
        claims.value = emptyMap()
        spentTokens.clear()
    }

    private fun find(instanceId: String) = received.value.firstOrNull { it.instanceId == instanceId }

    private fun stateOf(result: ClaimCouponResult): ClaimState {
        val code = result.code
        return when {
            result.result == ClaimCouponResult.WIN && !code.isNullOrEmpty() ->
                ClaimState.Won(code, result.description, result.couponUrl, result.expiresAt)
            result.result == ClaimCouponResult.LOSE -> ClaimState.Lost
            // UNAVAILABLE, and a WIN without a code, which cannot be shown.
            else -> ClaimState.Unavailable(result.fallbackText ?: ClaimCouponResult.OFFER_NOT_AVAILABLE_TEXT)
        }
    }
}
