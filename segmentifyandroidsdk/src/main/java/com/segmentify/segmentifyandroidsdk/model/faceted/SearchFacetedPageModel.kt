package com.segmentify.segmentifyandroidsdk.model.faceted

import com.segmentify.segmentifyandroidsdk.model.SegmentifyObject

class SearchFacetedPageModel : SegmentifyObject() {
    var query: String? = null
    var type: String = "faceted"
    /**
     * What made the app ask: "keyword" for a new search, "filter" for a
     * changed filter, "order" for a changed sorting, "page" for another page
     * of the same results. The backend's search Insights count only new
     * searches, so "filter" and "page" searches are left out of them.
     */
    var trigger: String = "keyword"
    var ordering: Ordering? = null
    var filters:  List<Filter>? = arrayListOf()
}