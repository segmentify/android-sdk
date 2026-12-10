package com.segmentify.demo.search

import com.segmentify.demo.shop.Product
import com.segmentify.demo.shop.toProduct
import com.segmentify.segmentifyandroidsdk.model.SearchResponseModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedResponseModel

/** What the search box shows for a query: products, and for the empty query also what the visitor searched before. */
data class InstantResults(
    val query: String,
    val products: List<Product>,
    val lastSearches: List<String>,
    /** The search campaign; without it a tapped result cannot be reported. */
    val instanceId: String?
)

data class FacetValue(val value: String, val count: Int, val selected: Boolean)

/** One property the results can be narrowed by, such as brand or size. */
data class SearchFacet(val property: String, val values: List<FacetValue>)

/** The results page of a submitted query. */
data class FacetedResults(
    val query: String,
    val products: List<Product>,
    val facets: List<SearchFacet>,
    val total: Int,
    val instanceId: String?
)

/** How the results are ordered. [SMART] is the SDK's default; the other two are not confirmed against the backend's list. */
enum class Sort(val title: String, val sdkName: String) {
    SMART("Recommended", "SMART_SORTING"),
    PRICE_UP("Price, low to high", "PRICE_ASC"),
    PRICE_DOWN("Price, high to low", "PRICE_DESC")
}

fun SearchResponseModel.toInstant(query: String): InstantResults = InstantResults(query, emptyList(), emptyList(), null)

fun SearchFacetedResponseModel.toFaceted(query: String): FacetedResults = FacetedResults(query, emptyList(), emptyList(), 0, null)

/**
 * What search tells Segmentify. The app's implementation calls the SDK; tests
 * use one that writes the calls down.
 *
 * No impression and no widget view: the SDK sends both itself for every
 * answer to a search.
 */
interface SearchEvents {
    fun search(query: String, onResults: (InstantResults) -> Unit)
    fun searchClick(instanceId: String, product: Product)
    fun clearLastSearch(keyword: String)
    fun facetedSearch(query: String, sort: Sort, filters: Map<String, List<String>>, onResults: (FacetedResults) -> Unit)
}

/** The search box: which events it sends, and which answers it still wants. */
class Search(private val events: SearchEvents) {
    /** The query the box is waiting on; an answer to an older one is dropped. */
    private var latest: String? = null

    /** The box was opened: the empty query, which brings last searches and popular products. */
    fun focused(onResults: (InstantResults) -> Unit) {}

    /** The visitor paused typing. An answer that arrives after a newer query was sent is not handed over. */
    fun typed(query: String, onResults: (InstantResults) -> Unit) {}

    /** A result was tapped. The product view itself is the shop's. */
    fun resultTapped(instanceId: String?, product: Product) {}

    /** The visitor removed one of their last searches. */
    fun forget(keyword: String) {}

    /** A query was submitted: its results page. */
    fun results(query: String): ResultsPage = ResultsPage(events, query)
}

/**
 * The results page of one submitted query. It keeps the sorting and the
 * chosen filters; changing either asks again.
 */
class ResultsPage(private val events: SearchEvents, val query: String) {
    var sort: Sort = Sort.SMART
        private set

    /** Chosen values by facet, in the order they were chosen. */
    private val chosen = LinkedHashMap<String, List<String>>()

    val filters: Map<String, List<String>> get() = chosen.toMap()

    fun load(onResults: (FacetedResults) -> Unit) {}

    fun sortBy(sort: Sort, onResults: (FacetedResults) -> Unit) {}

    /** Chooses [value] of [facet], or takes it back when it was chosen. */
    fun toggle(facet: String, value: String, onResults: (FacetedResults) -> Unit) {}
}
