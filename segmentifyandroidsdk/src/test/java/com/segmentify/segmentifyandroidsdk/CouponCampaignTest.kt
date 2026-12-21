package com.segmentify.segmentifyandroidsdk

import com.segmentify.segmentifyandroidsdk.model.CouponCampaign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** SFY-28188: a coupon campaign never prints its claim token. */
class CouponCampaignTest {
    private val campaign = CouponCampaign("eng_wheel", "POP_UP_BANNER_WHEEL", "secret-claim-token")

    @Test
    fun toStringNamesTheCampaignWithoutItsClaimToken() {
        val printed = campaign.toString()

        assertFalse("printed: $printed", printed.contains("secret-claim-token"))
        assertEquals("CouponCampaign(instanceId=eng_wheel, type=POP_UP_BANNER_WHEEL, claimToken=<redacted>)", printed)
        // A list of campaigns is printed with each campaign's own toString.
        assertFalse(listOf(campaign).toString().contains("secret-claim-token"))
    }

    @Test
    fun equalityStillComparesTheClaimToken() {
        assertEquals(CouponCampaign("eng_wheel", "POP_UP_BANNER_WHEEL", "secret-claim-token"), campaign)
        assertEquals(CouponCampaign("eng_wheel", "POP_UP_BANNER_WHEEL", "secret-claim-token").hashCode(), campaign.hashCode())
        assertNotEquals(CouponCampaign("eng_wheel", "POP_UP_BANNER_WHEEL", "another-token"), campaign)
    }
}
