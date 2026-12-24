package com.segmentify.demo

import com.segmentify.demo.account.Account
import com.segmentify.demo.account.AccountEvents
import com.segmentify.demo.account.ConsentChannel
import com.segmentify.demo.account.Profile
import com.segmentify.demo.coupon.CouponEvents
import com.segmentify.demo.coupon.Coupons
import com.segmentify.demo.devtools.RequestLog
import com.segmentify.demo.push.Push
import com.segmentify.demo.playground.Banner
import com.segmentify.demo.playground.Playground
import com.segmentify.demo.playground.PlaygroundEvents
import com.segmentify.demo.push.PushEvents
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
import com.segmentify.segmentifyandroidsdk.model.BannerGroupViewModel
import com.segmentify.segmentifyandroidsdk.model.BannerOperationsModel
import com.segmentify.segmentifyandroidsdk.model.BasketModel
import com.segmentify.segmentifyandroidsdk.model.CdpEventsPayload
import com.segmentify.segmentifyandroidsdk.model.Channel
import com.segmentify.segmentifyandroidsdk.model.CheckoutModel
import com.segmentify.segmentifyandroidsdk.model.ClaimCouponResult
import com.segmentify.segmentifyandroidsdk.model.Consent
import com.segmentify.segmentifyandroidsdk.model.InternalBannerModel
import com.segmentify.segmentifyandroidsdk.model.PageModel
import com.segmentify.segmentifyandroidsdk.model.NotificationModel
import com.segmentify.segmentifyandroidsdk.model.NotificationType
import com.segmentify.segmentifyandroidsdk.model.ProductModel
import com.segmentify.segmentifyandroidsdk.model.Purpose
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import com.segmentify.segmentifyandroidsdk.model.SearchPageModel
import com.segmentify.segmentifyandroidsdk.model.SearchResponseModel
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload
import com.segmentify.segmentifyandroidsdk.model.SubscribeProperties
import com.segmentify.segmentifyandroidsdk.model.UnsubscribePayload
import com.segmentify.segmentifyandroidsdk.model.UserModel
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
object Sdk : ShopEvents, SearchEvents, AccountEvents, CouponEvents, PushEvents, PlaygroundEvents {
    val log = SdkLog()

    /** The SDK's HTTP requests, once [observeRequests] has been called. */
    val requests = RequestLog()

    /** The shop the screens use: its events go to the SDK. */
    val shop = Shop(this)

    /** The search the screens use: its events go to the SDK. */
    val search = Search(this)

    /** The account the screens use: its events go to the SDK. */
    val account = Account(this)

    /** The coupon campaigns of event answers, once [listenForCoupons] has been called; claims go to the SDK. */
    val coupons = Coupons(this)

    /** The push flow the screens and the messaging service use: its events go to the SDK. */
    val push = Push(this) { shop.loadedProduct(it) != null }

    /** The event playground the screens use: its events go to the SDK. */
    val playground = Playground(this) { shop.loadedProducts() }

    val userId: String get() = SegmentifyManager.clientPreferences?.getUserId().orEmpty()
    val sessionId: String get() = SegmentifyManager.clientPreferences?.getSessionId().orEmpty()

    /** Sends every HTTP request of the SDK to [requests]. */
    fun observeRequests() {
        SegmentifyManager.setRequestObserver { requests.add(it) }
    }

    /** Sends the coupon campaigns of every event answer to [coupons] (SFY-28188). Their tokens are not logged. */
    fun listenForCoupons() {
        SegmentifyManager.setCouponCampaignListener { coupons.receive(it) }
    }

    /** Makes the SDK forget its user, signs the demo's user out without an event and empties the basket and both logs: the app continues as a new visitor. */
    fun startOver() {
        SegmentifyManager.resetIdentity()
        shop.basket.clear()
        account.clear()
        coupons.clear()
        push.clear()
        playground.clear()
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
        // Says what made the page ask: the backend leaves filter changes out of its search reports.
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

    // The account flow. Customers use the user events or the CDP events; the demo sends both.
    // None of these calls has a callback: the request log shows whether they arrived.
    // The call log gets no e-mail or phone: it is shown without the switch that guards request bodies.

    private fun Profile.asUser() = UserModel().also {
        it.email = email
        it.fullName = fullName.ifEmpty { null }
        it.mobilePhone = phone.ifEmpty { null }
    }

    private fun Profile.asCdp() = CdpEventsPayload(email = email, fullName = fullName.ifEmpty { null }, phone = phone.ifEmpty { null })

    override fun register(profile: Profile) {
        log.sent("User register")
        SegmentifyManager.sendUserRegister(profile.asUser())
        log.sent("CDP register")
        SegmentifyManager.registerUser(profile.asCdp())
    }

    override fun signIn(profile: Profile) {
        log.sent("User login")
        SegmentifyManager.sendUserLogin(profile.asUser())
        log.sent("CDP login")
        SegmentifyManager.loginUser(profile.asCdp())
        // The SDK sends an identity only when it differs from the last one it sent.
        log.sent("CDP identity")
        SegmentifyManager.identityUser(profile.asCdp())
    }

    override fun update(profile: Profile) {
        log.sent("User update")
        SegmentifyManager.sendUserUpdate(profile.asUser())
    }

    override fun signOut(profile: Profile) {
        log.sent("User logout")
        SegmentifyManager.sendUserLogout(null, profile.email)
        log.sent("CDP logout")
        SegmentifyManager.logoutUser(profile.asCdp())
    }

    // Coupons of pool-linked engagement campaigns (SFY-28188).
    // The log gets the campaign and the result only: never the claim token or the coupon code.

    override fun claimCoupon(token: String, instanceId: String, onResult: (ClaimCouponResult) -> Unit) {
        val call = log.started("Claim coupon", instanceId)
        SegmentifyManager.claimCoupon(token, instanceId) { result ->
            log.answered(call, result.result)
            onResult(result)
        }
    }

    override fun copyCouponCode(code: String) {
        log.sent("Copy coupon code")
        SegmentifyManager.copyCouponCode(code)
    }

    /** The demo's switches are about marketing messages. */
    private val purpose = listOf(Purpose.MARKETING)

    override fun subscribe(channel: ConsentChannel, profile: Profile) {
        log.sent("CDP subscribe", channel.title)
        SegmentifyManager.subscribeUser(
            when (channel) {
                ConsentChannel.EMAIL -> SubscribeProperties.Email(profile.email, purpose)
                ConsentChannel.SMS -> SubscribeProperties.Sms(profile.phone, purpose)
                ConsentChannel.WHATSAPP -> SubscribeProperties.Whatsapp(profile.phone, purpose)
                ConsentChannel.CALL -> SubscribeProperties.Call(profile.phone, purpose)
            }
        )
    }

    override fun unsubscribe(channel: ConsentChannel, profile: Profile) {
        log.sent("CDP unsubscribe", channel.title)
        val payload = when (channel) {
            ConsentChannel.EMAIL -> UnsubscribePayload(Channel.EMAIL, email = profile.email, purpose = purpose)
            ConsentChannel.SMS -> UnsubscribePayload(Channel.SMS, phone = profile.phone, purpose = purpose)
            ConsentChannel.WHATSAPP -> UnsubscribePayload(Channel.WHATSAPP, phone = profile.phone, purpose = purpose)
            ConsentChannel.CALL -> UnsubscribePayload(Channel.CALL, phone = profile.phone, purpose = purpose)
        }
        SegmentifyManager.unsubscribeUser(payload)
    }

    override fun traits(profile: Profile, consents: Map<ConsentChannel, Boolean>) {
        fun consent(channel: ConsentChannel) = consents[channel]?.let { if (it) Consent.SUBSCRIBED else Consent.UNSUBSCRIBED }
        val set = consents.entries.joinToString { "${it.key.title} ${if (it.value) "on" else "off"}" }
        log.sent("CDP user traits", set)
        // A channel that was never set is left out here; the SDK sends it as NOT_SET.
        SegmentifyManager.userTraits(
            profile.asCdp().copy(
                emailConsent = consent(ConsentChannel.EMAIL),
                smsConsent = consent(ConsentChannel.SMS),
                whatsappConsent = consent(ConsentChannel.WHATSAPP),
                callConsent = consent(ConsentChannel.CALL)
            )
        )
    }

    // The push flow. None of these calls has a callback: the request log shows whether they arrived.
    // The call log gets no token: it identifies the device.

    override fun register(token: String) {
        log.sent("Push subscription")
        // The demo shows a notification's buttons itself, so it asks for them; the SDK does not remember this.
        SegmentifyManager.enablePushActions(true)
        val subscription = NotificationModel()
        subscription.type = NotificationType.PERMISSION_INFO
        subscription.deviceToken = token
        SegmentifyManager.sendNotification(subscription)
    }

    override fun received(payload: SegmentifyPushPayload) {
        log.sent("Notification view", payload.instanceId.orEmpty())
        SegmentifyManager.handlePushReceived(payload)
    }

    override fun clicked(payload: SegmentifyPushPayload, actionId: String?) {
        log.sent("Notification click", listOfNotNull(payload.instanceId, actionId).joinToString(" · "))
        SegmentifyManager.handlePushClicked(payload, actionId)
    }

    // The event playground: events no screen of the shop sends.

    override fun custom(type: String) {
        // The answer's recommendations are counted in the log; the playground shows no rows.
        SegmentifyManager.sendCustomEvent(type, answering("Custom event", type) {})
    }

    override fun bannerGroupViewed(group: String, banners: List<Banner>) {
        log.sent("Banner group view", "$group · ${banners.size} banners")
        val view = BannerGroupViewModel()
        view.group = group
        view.banners = ArrayList(banners.map { banner ->
            InternalBannerModel().apply {
                title = banner.title
                order = banner.order
                image = banner.image
                urls = arrayListOf(banner.url)
            }
        })
        SegmentifyManager.sendBannerGroupViewEvent(view)
    }

    override fun bannerImpression(banner: Banner) {
        log.sent("Banner impression", banner.title)
        SegmentifyManager.sendBannerImpressionEvent(operation(banner))
    }

    override fun bannerClicked(banner: Banner) {
        log.sent("Banner click", banner.title)
        SegmentifyManager.sendBannerClickEvent(operation(banner))
    }

    override fun bannerUpdated(banner: Banner) {
        log.sent("Banner update", banner.title)
        SegmentifyManager.sendBannerUpdateEvent(operation(banner))
    }

    private fun operation(banner: Banner) = BannerOperationsModel().apply {
        title = banner.title
        group = banner.group
        order = banner.order
    }

    override fun wishlistAdded(productId: String) {
        log.sent("Wishlist add", productId)
        SegmentifyManager.sendWishlistAdd(productId)
    }

    override fun wishlistRemoved(productId: String) {
        log.sent("Wishlist remove", productId)
        SegmentifyManager.sendWishlistRemove(productId)
    }

    override fun wishlistProductOpened(productId: String) {
        log.sent("Wishlist detail", productId)
        SegmentifyManager.sendWishlistDetail(productId)
    }

    override fun favouritesViewed(productIds: List<String>) {
        log.sent("Wishlist view favourites", "${productIds.size} product(s)")
        SegmentifyManager.sendWishlistViewFavorites(productIds)
    }
}
