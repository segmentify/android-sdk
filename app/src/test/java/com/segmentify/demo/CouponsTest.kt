package com.segmentify.demo

import com.segmentify.demo.coupon.ClaimState
import com.segmentify.demo.coupon.Coupons
import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult
import com.segmentify.segmentifyandroidsdk.model.CouponCampaign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SFY-28188: the coupon campaigns the SDK hands over, and their claims. */
class CouponsTest {
    private val events = FakeCouponEvents()
    private val coupons = Coupons(events)

    private val wheel = CouponCampaign("eng_wheel", "POP_UP_BANNER_WHEEL", "token-wheel")
    private val scratch = CouponCampaign("eng_scratch", "POP_UP_BANNER_SCRATCH", "token-scratch")
    private val countdown = CouponCampaign("eng_countdown", "POP_UP_BANNER_COUNTDOWN", "token-countdown")

    private fun win(code: String = "WIN-10") =
        ClaimCouponResult(ClaimCouponResult.WIN, sliceId = "3", code = code, couponUrl = "https://example.com/c", description = "10% off", expiresAt = 1_800_000_000_000)

    @Test
    fun theListenersCampaignsAreKeptNewestFirstOncePerCampaign() {
        coupons.receive(listOf(wheel, scratch))
        coupons.receive(listOf(countdown, wheel.copy(claimToken = "token-wheel-2")))

        assertEquals(
            listOf(countdown, wheel.copy(claimToken = "token-wheel-2"), scratch),
            coupons.campaigns.value
        )
        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun aCampaignTwiceInOneAnswerIsKeptOnce() {
        coupons.receive(listOf(wheel, wheel.copy(claimToken = "token-wheel-2")))

        assertEquals(listOf(wheel), coupons.campaigns.value)
    }

    @Test
    fun playingClaimsWithTheCampaignsTokenAndAWinShowsTheCoupon() {
        coupons.receive(listOf(wheel))

        assertTrue(coupons.play("eng_wheel"))
        assertEquals(ClaimState.Claiming, coupons.state("eng_wheel"))
        events.answer("eng_wheel", win())

        assertEquals(listOf("CLAIM eng_wheel token-wheel"), events.sent)
        assertEquals(ClaimState.Won("WIN-10", "10% off", "https://example.com/c", 1_800_000_000_000), coupons.state("eng_wheel"))
    }

    @Test
    fun aLossIsLost() {
        coupons.receive(listOf(wheel))
        coupons.play("eng_wheel")

        events.answer("eng_wheel", ClaimCouponResult(ClaimCouponResult.LOSE))

        assertEquals(ClaimState.Lost, coupons.state("eng_wheel"))
    }

    @Test
    fun anUnavailableClaimShowsTheFallbackText() {
        coupons.receive(listOf(wheel))
        coupons.play("eng_wheel")

        events.answer("eng_wheel", ClaimCouponResult(ClaimCouponResult.UNAVAILABLE))

        assertEquals(ClaimState.Unavailable("Offer not available"), coupons.state("eng_wheel"))
    }

    @Test
    fun aWinWithoutACodeIsShownAsUnavailable() {
        coupons.receive(listOf(wheel))
        coupons.play("eng_wheel")

        events.answer("eng_wheel", ClaimCouponResult(ClaimCouponResult.WIN))

        assertEquals(ClaimState.Unavailable(ClaimCouponResult.OFFER_NOT_AVAILABLE_TEXT), coupons.state("eng_wheel"))
    }

    @Test
    fun aSecondTapWhileClaimingClaimsNothing() {
        coupons.receive(listOf(wheel))
        coupons.play("eng_wheel")

        assertFalse(coupons.canPlay("eng_wheel"))
        assertFalse(coupons.play("eng_wheel"))

        assertEquals(listOf("CLAIM eng_wheel token-wheel"), events.sent)
        assertEquals(ClaimState.Claiming, coupons.state("eng_wheel"))
    }

    @Test
    fun aSpentTokenIsNotClaimedAgainAfterAnyResult() {
        coupons.receive(listOf(wheel, scratch, countdown))
        coupons.play("eng_wheel")
        coupons.play("eng_scratch")
        coupons.play("eng_countdown")
        events.answer("eng_wheel", win())
        events.answer("eng_scratch", ClaimCouponResult(ClaimCouponResult.LOSE))
        events.answer("eng_countdown", ClaimCouponResult(ClaimCouponResult.UNAVAILABLE))
        events.sent.clear()

        for (id in listOf("eng_wheel", "eng_scratch", "eng_countdown")) {
            assertFalse(id, coupons.canPlay(id))
            assertFalse(id, coupons.play(id))
        }
        // The same token again in a later answer is still spent.
        coupons.receive(listOf(wheel))
        assertFalse(coupons.play("eng_wheel"))

        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun aCampaignIsPlayedOnceEvenWithANewerToken() {
        coupons.receive(listOf(wheel))
        coupons.play("eng_wheel")
        events.answer("eng_wheel", ClaimCouponResult(ClaimCouponResult.LOSE))

        coupons.receive(listOf(wheel.copy(claimToken = "token-wheel-2")))

        assertFalse(coupons.canPlay("eng_wheel"))
        assertFalse(coupons.play("eng_wheel"))
        assertEquals(ClaimState.Lost, coupons.state("eng_wheel"))
        assertEquals(listOf("CLAIM eng_wheel token-wheel"), events.sent)
    }

    @Test
    fun aNewerTokenOfACampaignNotPlayedYetIsTheOneClaimed() {
        coupons.receive(listOf(wheel))
        coupons.receive(listOf(wheel.copy(claimToken = "token-wheel-2")))

        assertTrue(coupons.play("eng_wheel"))
        assertEquals(listOf("CLAIM eng_wheel token-wheel-2"), events.sent)
    }

    @Test
    fun anUnknownCampaignIsNotClaimed() {
        assertFalse(coupons.play("eng_missing"))

        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun copyingAWonCodeHandsTheCodeToTheSdk() {
        coupons.receive(listOf(wheel))
        coupons.play("eng_wheel")
        events.answer("eng_wheel", win("WIN-42"))

        coupons.copyCode("eng_wheel")

        assertEquals("COPY WIN-42", events.sent.last())
    }

    @Test
    fun nothingIsCopiedWithoutAWin() {
        coupons.receive(listOf(wheel))
        coupons.copyCode("eng_wheel")
        coupons.play("eng_wheel")
        events.answer("eng_wheel", ClaimCouponResult(ClaimCouponResult.LOSE))
        coupons.copyCode("eng_wheel")

        assertEquals(listOf("CLAIM eng_wheel token-wheel"), events.sent)
    }

    @Test
    fun aWonCouponDoesNotPrintItsCode() {
        assertFalse(ClaimState.Won("WIN-10", "10% off", null, null).toString().contains("WIN-10"))
    }

    @Test
    fun startingOverForgetsCampaignsAndClaims() {
        coupons.receive(listOf(wheel))
        coupons.play("eng_wheel")
        events.answer("eng_wheel", ClaimCouponResult(ClaimCouponResult.LOSE))

        coupons.clear()

        assertEquals(emptyList<CouponCampaign>(), coupons.campaigns.value)
        assertEquals(ClaimState.Idle, coupons.state("eng_wheel"))
    }

    @Test
    fun anAnswerThatArrivesAfterStartingOverIsDropped() {
        coupons.receive(listOf(wheel))
        coupons.play("eng_wheel")

        coupons.clear()
        events.answer("eng_wheel", win())

        assertEquals(ClaimState.Idle, coupons.state("eng_wheel"))
        // The new visitor's answer brings the same campaign: it can be played, and shows nothing of the old claim.
        coupons.receive(listOf(wheel.copy(claimToken = "token-wheel-2")))
        assertTrue(coupons.canPlay("eng_wheel"))
        assertTrue(coupons.play("eng_wheel"))
        assertEquals(listOf("CLAIM eng_wheel token-wheel", "CLAIM eng_wheel token-wheel-2"), events.sent)
    }
}
