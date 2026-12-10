package com.segmentify.demo

import com.segmentify.demo.search.FacetedResults
import com.segmentify.demo.search.InstantResults
import com.segmentify.demo.search.Search
import com.segmentify.demo.search.Sort
import com.segmentify.demo.search.toFaceted
import com.segmentify.demo.search.toInstant
import com.segmentify.segmentifyandroidsdk.model.ProductRecommendationModel
import com.segmentify.segmentifyandroidsdk.model.SearchCampaignModel
import com.segmentify.segmentifyandroidsdk.model.SearchResponseModel
import com.segmentify.segmentifyandroidsdk.model.faceted.FacetElement
import com.segmentify.segmentifyandroidsdk.model.faceted.Item
import com.segmentify.segmentifyandroidsdk.model.faceted.Meta
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedResponseModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The search flow of the shared screen list: which events each step sends. */
class SearchTest {
    private val events = FakeSearchEvents()
    private val search = Search(events)

    // The search box

    @Test
    fun openingTheBoxAsksWithAnEmptyQueryAndGetsLastSearchesAndPopularProducts() {
        var results: InstantResults? = null

        search.focused { results = it }

        assertEquals(listOf("SEARCH ''"), events.sent)
        assertEquals(listOf("linen", "mug"), results?.lastSearches)
        assertEquals(listOf(mug), results?.products)
    }

    @Test
    fun aTypedQueryIsSearched() {
        var results: InstantResults? = null

        search.typed("shirt") { results = it }

        assertEquals(listOf("SEARCH 'shirt'"), events.sent)
        assertEquals(listOf(shirt), results?.products)
    }

    @Test
    fun anAnswerToAnOlderQueryIsDropped() {
        events.hold = true
        val shown = mutableListOf<String>()
        search.typed("sh") { shown += it.query }
        search.typed("shirt") { shown += it.query }

        // The later query is answered first, the earlier one after it.
        events.held.getValue("shirt")()
        events.held.getValue("sh")()

        assertEquals(listOf("shirt"), shown)
    }

    @Test
    fun aTappedResultIsReportedToItsCampaign() {
        search.resultTapped("inst-search", shirt)

        assertEquals(listOf("INTERACTION search inst-search shirt-1"), events.sent)
    }

    @Test
    fun aTappedResultWithoutACampaignIsNotReported() {
        search.resultTapped(null, shirt)

        assertTrue(events.sent.isEmpty())
    }

    @Test
    fun forgettingALastSearchTellsSegmentify() {
        search.forget("linen")

        assertEquals(listOf("USER_OPERATIONS delete-last-search linen"), events.sent)
    }

    // The results page

    @Test
    fun aSubmittedQueryAsksForItsResultsPage() {
        var results: FacetedResults? = null

        search.results("shirt").load { results = it }

        assertEquals(listOf("SEARCH faceted 'shirt' SMART_SORTING []"), events.sent)
        assertEquals(2, results?.total)
    }

    @Test
    fun choosingAFilterAsksAgainWithIt() {
        val page = search.results("shirt")
        page.load {}

        page.toggle("color", "White") {}
        page.toggle("color", "Blue") {}

        assertEquals("SEARCH faceted 'shirt' SMART_SORTING [color=White,Blue]", events.sent.last())
        assertEquals(3, events.sent.size)
    }

    @Test
    fun takingAFilterBackAsksAgainWithoutIt() {
        val page = search.results("shirt")
        page.toggle("color", "White") {}

        page.toggle("color", "White") {}

        assertEquals("SEARCH faceted 'shirt' SMART_SORTING []", events.sent.last())
        assertTrue(page.filters.isEmpty())
    }

    @Test
    fun changingTheSortingAsksAgainAndKeepsTheFilters() {
        val page = search.results("shirt")
        page.toggle("color", "White") {}

        page.sortBy(Sort.PRICE_UP) {}

        assertEquals("SEARCH faceted 'shirt' PRICE_ASC [color=White]", events.sent.last())
        assertEquals(Sort.PRICE_UP, page.sort)
    }

    // Results from the SDK's answers

    private fun recommended(id: String?): ProductRecommendationModel {
        val product = ProductRecommendationModel()
        product.productId = id
        product.name = "Product $id"
        product.price = 10.0
        return product
    }

    @Test
    fun anInstantAnswerBecomesWhatTheBoxShows() {
        val answer = SearchResponseModel()
        answer.products = arrayListOf(recommended("p1"), recommended(null))
        answer.lastSearches = listOf("linen")
        answer.campaign = SearchCampaignModel().also { it.instanceId = "SEARCH" }

        val results = answer.toInstant("p")

        assertEquals("p", results.query)
        assertEquals(listOf("p1"), results.products.map { it.id })
        assertEquals(listOf("linen"), results.lastSearches)
        assertEquals("product", results.instanceId)
    }

    /**
     * What a tapped result has to name, from the backend's own rule: frodo
     * counts a search click only for "product" (a result of a query) or
     * "bs_product" (a product shown before any query), not for the search
     * campaign's id (frodo SearchAnalyticsService.processInteraction).
     */
    @Test
    fun aTappedResultNamesTheKindOfResultNotTheCampaign() {
        fun answerOf(campaignId: String?) = SearchResponseModel().also { answer ->
            answer.campaign = campaignId?.let { id -> SearchCampaignModel().also { it.instanceId = id } }
        }

        assertEquals("product", answerOf("SEARCH").toInstant("shirt").instanceId)
        assertEquals("bs_product", answerOf("BEFORE_SEARCH").toInstant("").instanceId)
        // A query shorter than the account's minimum is answered as "before search".
        assertEquals("bs_product", answerOf("BEFORE_SEARCH").toInstant("sh").instanceId)
        // Without a campaign in the answer, the query decides.
        assertEquals("product", answerOf(null).toInstant("shirt").instanceId)
        assertEquals("bs_product", answerOf(null).toInstant("").instanceId)
    }

    @Test
    fun anEmptyInstantAnswerShowsNothing() {
        val results = SearchResponseModel().toInstant("p")

        assertTrue(results.products.isEmpty())
        assertTrue(results.lastSearches.isEmpty())
    }

    @Test
    fun aFacetedAnswerBecomesTheResultsPage() {
        val answer = SearchFacetedResponseModel()
        answer.products = listOf(recommended("p1"), recommended("p2"))
        answer.instanceId = "inst-faceted"
        answer.meta = Meta().also { it.total = 37 }
        val colours = FacetElement()
        colours.property = "color"
        colours.items = listOf(Item().also { it.value = "White"; it.count = 5 }, Item().also { it.value = "Blue"; it.count = 2 }, Item())
        colours.filtered = listOf("Blue")
        val empty = FacetElement()
        empty.property = "size"
        answer.facets = listOf(colours, empty, FacetElement())

        val results = answer.toFaceted("shirt")

        assertEquals(37, results.total)
        assertEquals(listOf("p1", "p2"), results.products.map { it.id })
        assertEquals("inst-faceted", results.instanceId)
        assertEquals(listOf("color"), results.facets.map { it.property })
        assertEquals(listOf("White" to false, "Blue" to true), results.facets[0].values.map { it.value to it.selected })
        assertEquals(listOf(5, 2), results.facets[0].values.map { it.count })
    }

    @Test
    fun aFacetedAnswerWithoutATotalCountsItsProducts() {
        val answer = SearchFacetedResponseModel()
        answer.products = listOf(recommended("p1"))

        assertEquals(1, answer.toFaceted("shirt").total)
    }
}
