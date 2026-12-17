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
    /** What a tapped result names when it is reported: "product" or "bs_product". */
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

fun SearchResponseModel.toInstant(query: String): InstantResults = InstantResults(
    query = query,
    products = products.orEmpty().mapNotNull { it.toProduct() },
    lastSearches = lastSearches.orEmpty().filter { it.isNotBlank() },
    instanceId = clickInstance(campaign?.instanceId, query)
)

/**
 * What a tapped result of an instant search names. The backend counts a
 * search click for "product" (a result of a query) and "bs_product" (a
 * product shown before any query), not for the search campaign's own id.
 * The campaign in the answer says which of the two it was; without one the
 * query does.
 */
private fun clickInstance(campaignId: String?, query: String): String = when {
    campaignId == "BEFORE_SEARCH" -> "bs_product"
    campaignId == "SEARCH" -> "product"
    query.isBlank() -> "bs_product"
    else -> "product"
}

/** A facet without a name or without values cannot be shown, and neither can a value without a name. */
fun SearchFacetedResponseModel.toFaceted(query: String): FacetedResults {
    val found = products.orEmpty().mapNotNull { it.toProduct() }
    val shownFacets = facets.orEmpty().mapNotNull { facet ->
        val property = facet.property?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val chosen = facet.filtered.orEmpty()
        val values = facet.items.orEmpty().mapNotNull { item ->
            item.value?.takeIf { it.isNotBlank() }?.let { FacetValue(it, item.count ?: 0, chosen.contains(it)) }
        }
        if (values.isEmpty()) null else SearchFacet(property, values)
    }
    return FacetedResults(query, found, shownFacets, meta?.total ?: found.size, instanceId?.takeIf { it.isNotBlank() })
}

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
    /** [trigger] says what made the page ask: "keyword" for a new search, "filter" or "order" for a change to one. */
    fun facetedSearch(query: String, sort: Sort, filters: Map<String, List<String>>, trigger: String, onResults: (FacetedResults) -> Unit)
}

/** The search box: which events it sends, and which answers it still wants. */
class Search(private val events: SearchEvents) {
    /** The query the box is waiting on; an answer to an older one is dropped. */
    private var latest: String? = null

    /** The box was opened: the empty query, which brings last searches and popular products. */
    fun focused(onResults: (InstantResults) -> Unit) = typed("", onResults)

    /** The visitor paused typing. An answer that arrives after a newer query was sent is not handed over. */
    fun typed(query: String, onResults: (InstantResults) -> Unit) {
        latest = query
        events.search(query) { results ->
            if (latest == query) {
                onResults(results)
            }
        }
    }

    /** A result was tapped. The product view itself is the shop's. */
    fun resultTapped(instanceId: String?, product: Product) {
        if (instanceId != null) {
            events.searchClick(instanceId, product)
        }
    }

    /** The visitor removed one of their last searches. */
    fun forget(keyword: String) = events.clearLastSearch(keyword)

    /** A query was submitted: its results page. */
    fun results(query: String): ResultsPage = ResultsPage(events, query)
}

/**
 * The results page of one submitted query. It keeps the sorting and the
 * chosen filters; changing either asks again, and says that it is a change
 * and not a new search: the backend leaves filter changes out of its search reports.
 */
class ResultsPage(private val events: SearchEvents, val query: String) {
    var sort: Sort = Sort.SMART
        private set

    /** Chosen values by facet, in the order they were chosen. */
    private val chosen = LinkedHashMap<String, List<String>>()

    val filters: Map<String, List<String>> get() = chosen.toMap()

    fun load(onResults: (FacetedResults) -> Unit) = ask("keyword", onResults)

    private fun ask(trigger: String, onResults: (FacetedResults) -> Unit) =
        events.facetedSearch(query, sort, filters, trigger, onResults)

    fun sortBy(sort: Sort, onResults: (FacetedResults) -> Unit) {
        this.sort = sort
        ask("order", onResults)
    }

    /** Chooses [value] of [facet], or takes it back when it was chosen. */
    fun toggle(facet: String, value: String, onResults: (FacetedResults) -> Unit) {
        val values = chosen[facet].orEmpty()
        val changed = if (values.contains(value)) values - value else values + value
        if (changed.isEmpty()) chosen.remove(facet) else chosen[facet] = changed
        ask("filter", onResults)
    }
}
