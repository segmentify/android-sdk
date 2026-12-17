package com.segmentify.demo

import com.segmentify.demo.search.FacetValue
import com.segmentify.demo.search.FacetedResults
import com.segmentify.demo.search.InstantResults
import com.segmentify.demo.search.SearchEvents
import com.segmentify.demo.search.SearchFacet
import com.segmentify.demo.search.Sort
import com.segmentify.demo.shop.Product

/**
 * Writes down what search would send. Answers at once, unless [hold] is set:
 * then answers wait in [held] until the test releases them, in any order.
 */
class FakeSearchEvents : SearchEvents {
    val sent = mutableListOf<String>()
    var hold = false
    val held = LinkedHashMap<String, () -> Unit>()

    override fun search(query: String, onResults: (InstantResults) -> Unit) {
        sent += "SEARCH '$query'"
        val answer = {
            onResults(
                if (query.isEmpty()) {
                    InstantResults("", listOf(mug), listOf("linen", "mug"), "inst-search")
                } else {
                    InstantResults(query, listOf(shirt), emptyList(), "inst-search")
                }
            )
        }
        if (hold) held[query] = answer else answer()
    }

    override fun searchClick(instanceId: String, product: Product) {
        sent += "INTERACTION search $instanceId ${product.id}"
    }

    override fun clearLastSearch(keyword: String) {
        sent += "USER_OPERATIONS delete-last-search $keyword"
    }

    override fun facetedSearch(query: String, sort: Sort, filters: Map<String, List<String>>, trigger: String, onResults: (FacetedResults) -> Unit) {
        val chosen = filters.entries.joinToString(";") { "${it.key}=${it.value.joinToString(",")}" }
        sent += "SEARCH faceted '$query' ${sort.sdkName} [$chosen] $trigger"
        val colours = SearchFacet(
            "color",
            listOf("White", "Blue").map { FacetValue(it, 3, filters["color"].orEmpty().contains(it)) }
        )
        onResults(FacetedResults(query, listOf(shirt, mug), listOf(colours), 2, "inst-faceted"))
    }
}
