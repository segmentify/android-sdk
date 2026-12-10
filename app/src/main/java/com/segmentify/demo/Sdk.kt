package com.segmentify.demo

import com.segmentify.demo.devtools.RequestLog
import com.segmentify.demo.devtools.SdkLog
import com.segmentify.demo.search.FacetedResults
import com.segmentify.demo.search.InstantResults
import com.segmentify.demo.search.Search
import com.segmentify.demo.search.SearchEvents
import com.segmentify.demo.search.Sort
import com.segmentify.demo.search.toFaceted
import com.segmentify.demo.search.toInstant
import com.segmentify.demo.shop.BasketLine
import com.segmentify.demo.shop.Product
import com.segmentify.demo.shop.ProductRow
import com.segmentify.demo.shop.Shop
import com.segmentify.demo.shop.ShopEvents
import com.segmentify.demo.shop.formatPrice
import com.segmentify.demo.shop.rows
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.BasketModel
import com.segmentify.segmentifyandroidsdk.model.CheckoutModel
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.ProductModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.model.SearchPageModel
import com.segmentify.segmentifyandroidsdk.model.SearchResponseModel
import com.segmentify.segmentifyandroidsdk.model.faceted.Filter
import com.segmentify.segmentifyandroidsdk.model.faceted.Ordering
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedPageModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedResponseModel
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * The only place the demo calls the SDK from. Every call is written to
 * [log], so the developer drawer shows what a screen asked the SDK to do and
 * what came back.
 */
object Sdk : ShopEvents, SearchEvents {
    val log = SdkLog()

    /** The SDK's HTTP requests, once [observeRequests] has been called. */
    val requests = RequestLog()

    /** The shop the screens use: its events go to the SDK. */
    val shop = Shop(this)

    /** The search the screens use: its events go to the SDK. */
    val search = Search(this)

    val userId: String get() = SegmentifyManager.clientPreferences?.getUserId().orEmpty()
    val sessionId: String get() = SegmentifyManager.clientPreferences?.getSessionId().orEmpty()

    /** Sends every HTTP request of the SDK to [requests]. */
    fun observeRequests() {
        SegmentifyManager.setRequestObserver { requests.add(it) }
    }

    /** Makes the SDK forget its user and empties the basket and both logs: the app continues as a new visitor. */
    fun startOver() {
        SegmentifyManager.resetIdentity()
        shop.basket.clear()
        log.clear()
        requests.clear()
        resets.update { it + 1 }
    }

    private val resets = MutableStateFlow(0)

    /** Changes with every [startOver], so a screen that shows the ids reads them again. */
    val identityResets: StateFlow<Int> = resets

    // Events with an answer: the recommendations for the page the event belongs to.

    /** The callback of a call written to the log as [name]; [onRows] gets the rows, or none when the call fails. */
    private fun answering(name: String, detail: String, onRows: (List<ProductRow>) -> Unit): SegmentifyCallback<ArrayList<RecommendationModel>> {
        val call = log.started(name, detail)
        return object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                val products = data.sumOf { it.products?.size ?: 0 }
                log.answered(call, "${data.size} recommendation(s), $products product(s)")
                onRows(rows(data))
            }

            override fun onError(error: SegmentifyException) {
                log.failed(call, error.message ?: "Unknown error")
                onRows(emptyList())
            }
        }
    }

    override fun pageView(category: String, subCategory: String?, onRows: (List<ProductRow>) -> Unit) {
        val page = PageModel()
        page.category = category
        page.subCategory = subCategory
        SegmentifyManager.sendPageView(page, answering("Page view", listOfNotNull(category, subCategory).joinToString(" · "), onRows))
    }

    override fun productView(product: Product, onRows: (List<ProductRow>) -> Unit) {
        SegmentifyManager.sendProductView(sdkProduct(product, quantity = null), answering("Product view", product.name, onRows))
    }

    override fun viewBasket(lines: List<BasketLine>, total: Double) {
        SegmentifyManager.sendViewBasket(checkout(lines, total), answering("View basket", summary(lines, total)) {})
    }

    override fun customerInformation(lines: List<BasketLine>, total: Double) {
        SegmentifyManager.sendCustomerInformation(checkout(lines, total), answering("Customer information", summary(lines, total)) {})
    }

    override fun paymentInformation(lines: List<BasketLine>, total: Double) {
        SegmentifyManager.sendPaymentInformation(checkout(lines, total), answering("Payment information", summary(lines, total)) {})
    }

    override fun purchase(lines: List<BasketLine>, total: Double, orderNo: String, onRows: (List<ProductRow>) -> Unit) {
        val order = checkout(lines, total)
        order.orderNo = orderNo
        SegmentifyManager.sendPurchase(order, answering("Purchase", "$orderNo · ${summary(lines, total)}", onRows))
    }

    // Events without an answer: the SDK reports nothing back for them.

    override fun widgetView(row: ProductRow) = interaction("Widget view", row, row.actionId) { instance, id ->
        SegmentifyManager.sendWidgetView(instance, id)
    }

    override fun click(row: ProductRow, product: Product) = interaction("Click", row, product.id) { instance, id ->
        SegmentifyManager.sendClickView(instance, id)
    }

    /**
     * An interaction with the campaign of [row]. A widget view names the
     * campaign's action, as the impression the SDK sends by itself does; a
     * click names the product. A row without its campaign is not reported.
     */
    private fun interaction(name: String, row: ProductRow, interactionId: String?, send: (instanceId: String, interactionId: String) -> Unit) {
        val instanceId = row.instanceId ?: return
        val id = interactionId ?: instanceId
        log.sent(name, "${row.title} · $id")
        send(instanceId, id)
    }

    override fun basketAdd(product: Product, quantity: Int) = basketStep("add", "Basket add", product, quantity)

    override fun basketRemove(product: Product, quantity: Int) = basketStep("remove", "Basket remove", product, quantity)

    private fun basketStep(step: String, name: String, product: Product, quantity: Int) {
        val basket = BasketModel()
        basket.step = step
        basket.productId = product.id
        basket.quantity = quantity.toDouble()
        basket.price = product.price
        log.sent(name, "${product.name} × $quantity")
        SegmentifyManager.sendAddOrRemoveBasket(basket)
    }

    // Search. The SDK sends the impression and the widget view of a search answer itself.

    override fun search(query: String, onResults: (InstantResults) -> Unit) {
        val page = SearchPageModel()
        page.query = query
        val call = log.started("Search", if (query.isEmpty()) "(empty query)" else query)
        SegmentifyManager.sendSearchPageView(page, object : SegmentifyCallback<SearchResponseModel> {
            override fun onDataLoaded(data: SearchResponseModel) {
                val results = data.toInstant(query)
                log.answered(call, "${results.products.size} product(s), ${results.lastSearches.size} last search(es)")
                onResults(results)
            }

            override fun onError(error: SegmentifyException) {
                log.failed(call, error.message ?: "Unknown error")
                onResults(InstantResults(query, emptyList(), emptyList(), null))
            }
        })
    }

    override fun facetedSearch(query: String, sort: Sort, filters: Map<String, List<String>>, trigger: String, onResults: (FacetedResults) -> Unit) {
        val page = SearchFacetedPageModel()
        page.query = query
        // The backend's search Insights count new searches only; a filter or sorting change says so.
        page.trigger = trigger
        page.ordering = Ordering(sort.sdkName, 1)
        page.filters = filters.map { Filter(it.key, it.value) }
        val chosen = filters.values.sumOf { it.size }
        val call = log.started("Faceted search", "$query · ${sort.title} · $chosen filter(s) · $trigger")
        SegmentifyManager.sendFacetedSearchPageView(page, object : SegmentifyCallback<SearchFacetedResponseModel> {
            override fun onDataLoaded(data: SearchFacetedResponseModel) {
                val results = data.toFaceted(query)
                log.answered(call, "${results.total} result(s), ${results.facets.size} facet(s)")
                onResults(results)
            }

            override fun onError(error: SegmentifyException) {
                log.failed(call, error.message ?: "Unknown error")
                onResults(FacetedResults(query, emptyList(), emptyList(), 0, null))
            }
        })
    }

    /** A tapped search result names the kind of result (or the faceted campaign) and the product. */
    override fun searchClick(instanceId: String, product: Product) {
        log.sent("Search click", product.name)
        SegmentifyManager.sendSearchClickView(instanceId, product.id)
    }

    override fun clearLastSearch(keyword: String) {
        log.sent("Clear last search", keyword)
        SegmentifyManager.clearLastSearchHistory(keyword)
    }

    private fun checkout(lines: List<BasketLine>, total: Double): CheckoutModel {
        val checkout = CheckoutModel()
        checkout.totalPrice = total
        checkout.productList = ArrayList(lines.map { sdkProduct(it.product, it.quantity) })
        return checkout
    }

    private fun summary(lines: List<BasketLine>, total: Double) = "${lines.sumOf { it.quantity }} item(s), ${formatPrice(total)}"

    /** The product as the SDK's events want it. A product view must name exactly one of category and categories. */
    private fun sdkProduct(product: Product, quantity: Int?): ProductModel {
        val model = ProductModel()
        model.productId = product.id
        model.title = product.name
        model.price = product.price
        model.url = product.url.orEmpty()
        model.image = product.image.orEmpty()
        model.inStock = true
        if (product.categories.isEmpty()) {
            model.category = "Uncategorized"
        } else {
            model.categories = ArrayList(product.categories)
        }
        model.quantity = quantity?.toDouble()
        return model
    }
}
