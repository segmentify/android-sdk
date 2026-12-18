package com.segmentify.segmentifyandroidsdk.model

import com.google.gson.JsonElement

class SearchEventResponseModel : BackendResponse {
    override var statusCode : String? = null
    var search : ArrayList<ArrayList<SearchResponseModel>>? = null

    /**
     * The engagement campaigns of the answer, an array of arrays, read only
     * for their coupon claim tokens (SFY-28188); see SegmentifyManager.setCouponCampaignListener.
     */
    internal var campaigns: JsonElement? = null

}