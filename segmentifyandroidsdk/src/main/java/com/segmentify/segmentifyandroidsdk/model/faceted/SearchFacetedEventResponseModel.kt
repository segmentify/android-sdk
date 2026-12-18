package com.segmentify.segmentifyandroidsdk.model.faceted

import com.google.gson.JsonElement
import com.segmentify.segmentifyandroidsdk.model.BackendResponse

class SearchFacetedEventResponseModel : BackendResponse {
    override var statusCode : String? = null
    var search: ArrayList<ArrayList<SearchFacetedResponseModel>>? = null

    /**
     * The engagement campaigns of the answer, an array of arrays, read only
     * for their coupon claim tokens (SFY-28188); see SegmentifyManager.setCouponCampaignListener.
     */
    internal var campaigns: JsonElement? = null
}