package com.segmentify.segmentifyandroidsdk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult;
import com.segmentify.segmentifyandroidsdk.model.CouponCampaign;
import com.segmentify.segmentifyandroidsdk.utils.ClaimCouponCallback;
import com.segmentify.segmentifyandroidsdk.utils.CouponCampaignListener;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** SFY-28188: the coupon API is usable from Java apps, with lambdas. */
public class CouponJavaApiTest {

    /** Not run: it only has to compile. */
    @SuppressWarnings("unused")
    private static void usage() {
        SegmentifyManager.INSTANCE.setCouponCampaignListener(campaigns -> {
            for (CouponCampaign campaign : campaigns) {
                SegmentifyManager.INSTANCE.claimCoupon(campaign.getClaimToken(), campaign.getInstanceId(), result -> {
                    if (ClaimCouponResult.WIN.equals(result.getResult()) && result.getCode() != null) {
                        SegmentifyManager.INSTANCE.copyCouponCode(result.getCode());
                    }
                });
            }
        });
        SegmentifyManager.INSTANCE.setCouponCampaignListener(null);
    }

    @Test
    public void callbacksAreJavaLambdas() {
        final List<String> heard = new ArrayList<>();
        ClaimCouponCallback callback = result -> heard.add(result.getFallbackText());
        CouponCampaignListener listener = campaigns -> heard.add(campaigns.get(0).getInstanceId());

        callback.onResult(new ClaimCouponResult(ClaimCouponResult.UNAVAILABLE, null, null, null, null, null));
        listener.onCouponCampaigns(Collections.singletonList(new CouponCampaign("eng_1", null, "token")));

        assertEquals(ClaimCouponResult.OFFER_NOT_AVAILABLE_TEXT, heard.get(0));
        assertEquals("eng_1", heard.get(1));
        assertNull(new ClaimCouponResult(ClaimCouponResult.WIN, null, "CODE", null, null, 1L).getFallbackText());
    }
}
