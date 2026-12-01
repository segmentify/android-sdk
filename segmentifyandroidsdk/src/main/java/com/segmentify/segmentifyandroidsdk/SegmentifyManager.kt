package com.segmentify.segmentifyandroidsdk

import android.content.Context
import com.segmentify.segmentifyandroidsdk.controller.EventController
import com.segmentify.segmentifyandroidsdk.controller.KeyController
import com.segmentify.segmentifyandroidsdk.controller.PushController
import com.segmentify.segmentifyandroidsdk.model.*
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedPageModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedResponseModel
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyUserAgent
import com.segmentify.segmentifyandroidsdk.utils.CdpConsent
import com.segmentify.segmentifyandroidsdk.utils.CdpUserProfileStore
import com.segmentify.segmentifyandroidsdk.utils.ClientPreferences
import com.segmentify.segmentifyandroidsdk.utils.Constant
import com.segmentify.segmentifyandroidsdk.utils.PushInteraction
import com.segmentify.segmentifyandroidsdk.utils.PushResultCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import com.segmentify.segmentifyandroidsdk.utils.WishlistValidation
import java.util.*


object SegmentifyManager {

    var clientPreferences: ClientPreferences? = null
    var configModel = ConfigModel()
    var segmentifyObject = SegmentifyObject()
    private val clickedBannersLock = Any()
    private var clicked = LinkedList<ClickedBannerObject>()

    /**
     * The banners the user clicked, oldest first, sent with product views,
     * baskets and checkouts. Clicks and events come from any thread, so the
     * list is guarded and reading it returns a copy: an event keeps the
     * banners clicked before it was sent (SFY-28794).
     */
    var clickedBanners: LinkedList<ClickedBannerObject>
        get() = synchronized(clickedBannersLock) { LinkedList(clicked) }
        set(value) = synchronized(clickedBannersLock) { clicked = LinkedList(value) }

    private fun addClickedBanner(banner: BannerOperationsModel) {
        synchronized(clickedBannersLock) {
            val known = clicked.any {
                it.group == banner.group && it.title == banner.title && it.order == banner.order
            }
            if (known) {
                return
            }
            if (clicked.size > 20) {
                clicked.removeFirst()
            }
            val cbo = ClickedBannerObject()
            cbo.group = banner.group
            cbo.order = banner.order
            cbo.title = banner.title
            clicked.add(cbo)
        }
    }

    fun setSessionKeepSecond(sessionKeepSecond: Int) {
        clientPreferences?.setSessionKeepSeconds(sessionKeepSecond)
    }

    fun setUserId(userId: String) {
        clientPreferences?.setUserId(userId)
    }

    @JvmOverloads
    fun setConfig(apiKey: String?, dataCenterUrl: String?, subDomain: String?, authHeader: String? = null) {
        if ((authHeader.isNullOrBlank() && apiKey.isNullOrBlank()) || dataCenterUrl.isNullOrBlank() || subDomain.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("Api is not initialized, you must provide authHeader or apiKey, dataCenterUrl and subDomain")
            return
        }
        this.configModel.apiKey = apiKey
        this.configModel.dataCenterUrl = dataCenterUrl
        this.configModel.subDomain = subDomain
        this.configModel.authHeader = authHeader
        this.configModel.os = "ANDROID"
        this.configModel.device = "ANDROID"
        setBaseApiUrl()
        ConnectionManager.rebuildServices()
    }

    fun setPushConfig(dataCenterUrlPush: String) {
        this.configModel.dataCenterUrlPush = dataCenterUrlPush
    }

    /**
     * Turns the SDK's request log on or off. Bodies carry the user's e-mail,
     * phone and ids, so they are only logged with [includeBodies].
     */
    @JvmOverloads
    fun logStatus(isVisible: Boolean, includeBodies: Boolean = false) {
        val preferences = clientPreferences
        if (preferences == null) {
            logVisibleBeforeConfig = isVisible
        } else {
            preferences.setLogVisible(isVisible)
        }
        logBodies = isVisible && includeBodies
    }

    /** A logStatus call made before config(); config() stores it. */
    @Volatile
    private var logVisibleBeforeConfig: Boolean? = null

    /** Whether the request log includes bodies; only while logging is on. */
    @Volatile
    internal var logBodies = false

    @JvmOverloads
    fun config(context: Context, appKey: String?, dataCenterUrl: String?, subDomain: String?, authHeader: String? = null) {

        if ((authHeader.isNullOrBlank() && appKey.isNullOrBlank()) || dataCenterUrl.isNullOrBlank() || subDomain.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("Api is not initialized, you must provide authHeader or apiKey, dataCenterUrl and subDomain")
            return
        }

        clientPreferences = ClientPreferences(context)
        logVisibleBeforeConfig?.let {
            clientPreferences?.setLogVisible(it)
            logVisibleBeforeConfig = null
        }
        clientPreferences?.getSessionKeepSeconds()!!
        SegmentifyUserAgent.init(context)
        this.configModel.apiKey = appKey
        this.configModel.dataCenterUrl = dataCenterUrl
        this.configModel.subDomain = subDomain
        this.configModel.authHeader = authHeader
        this.configModel.os = "ANDROID"
        this.configModel.device = "ANDROID"
        setBaseApiUrl()

        // Drop an expired session first, then request whatever id is missing.
        // One key request at a time: events sent before it returns wait for it.
        KeyController.controlSessionTimeout()
        KeyController.pendingEvents.ensureIds()
    }

    /** A call refused before any request is made still answers its callback. */
    private fun reject(callback: SegmentifyCallback<*>, message: String) {
        SegmentifyLogger.printErrorLog(message)
        callback.onError(SegmentifyException(message))
    }

    private fun setBaseApiUrl() {
        configModel.dataCenterUrl?.let { clientPreferences?.setApiUrl(it) }
    }

    fun sendPageView(pageModel: PageModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        if (pageModel.category.isNullOrBlank()) {
            reject(segmentifyCallback, "you must fill category before accessing sendPageView event method")
            return
        }

        if (pageModel.subCategory != null) {
            pageModel.subCategory = pageModel.subCategory
        }

        pageModel.eventName = Constant.pageViewEventName
        EventController.sendPageView(pageModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendSearchPageView(pageModel: SearchPageModel, segmentifyCallback: SegmentifyCallback<SearchResponseModel>) {
        pageModel.eventName = Constant.searchViewEventName
        EventController.sendSearchView(pageModel, object : SegmentifyCallback<SearchResponseModel> {
            override fun onDataLoaded(data: SearchResponseModel) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }
   
    fun sendFacetedSearchPageView(pageModel: SearchFacetedPageModel, segmentifyCallback: SegmentifyCallback<SearchFacetedResponseModel>){
        pageModel.eventName = Constant.searchViewEventName
        EventController.sendFacetedSearchView(pageModel, object : SegmentifyCallback<SearchFacetedResponseModel>{
            override fun onDataLoaded(data: SearchFacetedResponseModel) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    /* bannerify events */

    fun sendBannerImpressionEvent(bannerOperationsModel: BannerOperationsModel) {
        if (bannerOperationsModel == null) {
            SegmentifyLogger.printErrorLog("you must fill banneroperationsmodel before accessing sendBannerOperationEvent method")
            return
        }
        bannerOperationsModel.eventName = Constant.bannerOperationsEventName
        bannerOperationsModel.bannerType = Constant.bannerImpressionStep

        EventController.sendBannerOperations(bannerOperationsModel)
    }

    fun sendBannerClickEvent(bannerOperationsModel: BannerOperationsModel) {
        if (bannerOperationsModel == null) {
            SegmentifyLogger.printErrorLog("you must fill banneroperationsmodel before accessing bannerGroupViewEvent method")
            return
        }

        addClickedBanner(bannerOperationsModel)
        bannerOperationsModel.eventName = Constant.bannerOperationsEventName
        bannerOperationsModel.bannerType = Constant.bannerClickStep

        EventController.sendBannerOperations(bannerOperationsModel)
    }

    fun sendBannerUpdateEvent(bannerOperationsModel: BannerOperationsModel) {
        if (bannerOperationsModel == null) {
            SegmentifyLogger.printErrorLog("you must fill banneroperationsmodel before accessing bannerGroupViewEvent method")
            return
        }
        bannerOperationsModel.eventName = Constant.bannerOperationsEventName
        bannerOperationsModel.bannerType = Constant.bannerUpdateStep

        EventController.sendBannerOperations(bannerOperationsModel)
    }

    fun sendBannerGroupViewEvent(bannerGroupViewModel: BannerGroupViewModel) {
        if (bannerGroupViewModel == null) {
            SegmentifyLogger.printErrorLog("you must fill bannergroupviewmodel before accessing bannerGroupViewEvent method")
            return
        }
        bannerGroupViewModel.eventName = Constant.bannerGroupViewEventName

        EventController.sendBannerGroupView(bannerGroupViewModel)
    }

    fun sendInternalBannerGroupEvent(bannerGroupViewModel: BannerGroupViewModel) {
        if (bannerGroupViewModel == null) {
            SegmentifyLogger.printErrorLog("you must fill type before accessing InternalBannerGroupEvent method")
            return
        }
        bannerGroupViewModel.eventName = Constant.internalBannerGroupEventName

        EventController.sendInternalBannerGroup(bannerGroupViewModel)
    }

    fun sendCustomEvent(customEventModel: CustomEventModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        if (customEventModel == null || customEventModel?.type.isNullOrBlank()) {
            reject(segmentifyCallback, "you must fill type before accessing sendCustomEvent event method")
            return
        }
        customEventModel.eventName = Constant.customEventName

        EventController.sendCustomEvent(customEventModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendCustomEvent(type: String, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        var customEventModel = CustomEventModel()
        customEventModel.eventName = Constant.customEventName
        customEventModel.type = type

        EventController.sendCustomEvent(customEventModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendProductView(productModel: ProductModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        productModel.eventName = Constant.productViewEventName
        if (productModel?.productId == null) {
            reject(segmentifyCallback, "You must fill productId before accessing sendProductView event")
            return
        }
        if (productModel?.title == null) {
            reject(segmentifyCallback, "You must fill title before accessing sendProductView event method")
            return
        }
        if (productModel?.url == null) {
            reject(segmentifyCallback, "You must fill url before accessing sendProductView event method")
            return
        }
        if (productModel?.image == null) {
            reject(segmentifyCallback, "You must fill image before accessing sendProductView event method")
            return
        }
        if (productModel?.category != null && productModel?.categories != null) {
            reject(segmentifyCallback, "You can not both fill category and categpries parameters")
            return
        }
        if (productModel?.category == null && productModel?.categories == null) {
            reject(segmentifyCallback, "You should fill one of category and categories parameters")
            return
        }
        if (productModel.price == null) {
            reject(segmentifyCallback, "You must fill price before accessing sendProductView event method")
            return
        }

        productModel.activeBanners = clickedBanners


        EventController.sendProductView(productModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendProductView(productId: String, title: String, categories: ArrayList<String>, price: Double,
                        brand: String?, stock: Boolean?, url: String, image: String, imageXS: String?,
                        imageS: String?, imageM: String?, imageL: String?, imageXL: String?, gender: String?,
                        colors: ArrayList<String>?, sizes: ArrayList<String>?, labels: ArrayList<String>?, noUpdate: Boolean?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        var productModel = ProductModel()
        productModel.eventName = Constant.productViewEventName

        if (productId == null) {
            reject(segmentifyCallback, "You must fill productId before accessing sendProductView event")
            return
        }
        if (title == null) {
            reject(segmentifyCallback, "You must fill title before accessing sendProductView event method")
            return
        }
        if (url == null) {
            reject(segmentifyCallback, "You must fill url before accessing sendProductView event method")
            return
        }
        if (image == null) {
            reject(segmentifyCallback, "You must fill image before accessing sendProductView event method")
            return
        }
        if (categories == null) {
            reject(segmentifyCallback, "You must fill categories before accessing sendProductView event method")
            return
        }
        if (price == null) {
            reject(segmentifyCallback, "You must fill price before accessing sendProductView event method")
            return
        }

        productModel.productId = productId
        productModel.title = title
        productModel.url = url
        productModel.image = image
        productModel.categories = categories
        productModel.price = price
        productModel.brand = brand
        productModel.inStock = stock
        productModel.imageXS = imageXS
        productModel.imageS = imageS
        productModel.imageM = imageM
        productModel.imageL = imageL
        productModel.imageXL = imageXL
        productModel.gender = gender
        productModel.colors = colors
        productModel.sizes = sizes
        productModel.labels = labels
        productModel.noUpdate = noUpdate
        productModel.activeBanners = clickedBanners

        EventController.sendProductView(productModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendCustomerInformation(checkoutModel: CheckoutModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        checkoutModel.eventName = Constant.checkoutEventName
        checkoutModel.checkoutStep = Constant.customerInformationStep

        if (checkoutModel.totalPrice == null) {
            reject(segmentifyCallback, "You must fill totalPrice before accessing sendCustomerInformation event")
            return
        }

        if (checkoutModel.productList == null) {
            reject(segmentifyCallback, "you must fill productList before accessing sendCustomerInformation event method")
            return
        }

        EventController.sendCheckout(checkoutModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendCustomerInformation(totalPrice: Double, productList: ArrayList<ProductModel>, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        var checkoutModel = CheckoutModel()
        checkoutModel.eventName = Constant.checkoutEventName
        checkoutModel.checkoutStep = Constant.customerInformationStep

        if (totalPrice == null) {
            reject(segmentifyCallback, "You must fill totalPrice before accessing sendCustomerInformation event")
            return
        }

        if (productList == null) {
            reject(segmentifyCallback, "you must fill productList before accessing sendCustomerInformation event method")
            return
        }

        checkoutModel.totalPrice = totalPrice
        checkoutModel.productList = productList

        EventController.sendCheckout(checkoutModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendViewBasket(totalPrice: Double, productList: ArrayList<ProductModel>, currency: String?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        var checkoutModel = CheckoutModel()
        checkoutModel.eventName = Constant.checkoutEventName
        checkoutModel.checkoutStep = Constant.viewBasketStep

        if (totalPrice == null) {
            SegmentifyLogger.printErrorLog("You must fill totalPrice before accessing sendViewBasket event")
        }

        if (productList == null) {
            SegmentifyLogger.printErrorLog("you must fill productList before accessing sendViewBasket event method")
        }

        checkoutModel.totalPrice = totalPrice
        checkoutModel.productList = productList

        if (currency != null) {
            checkoutModel.currency = currency
        }

        EventController.sendCheckout(checkoutModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendViewBasket(checkoutModel: CheckoutModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        checkoutModel.eventName = Constant.checkoutEventName
        checkoutModel.checkoutStep = Constant.viewBasketStep
        if (checkoutModel.totalPrice == null) {
            SegmentifyLogger.printErrorLog("You must fill totalPrice before accessing sendViewBasket event")
        }

        if (checkoutModel.productList == null) {
            SegmentifyLogger.printErrorLog("you must fill productList before accessing sendViewBasket event method")
        }

        EventController.sendCheckout(checkoutModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendPaymentInformation(checkoutModel: CheckoutModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        checkoutModel.eventName = Constant.checkoutEventName
        checkoutModel.checkoutStep = Constant.paymentInformationStep
        if (checkoutModel.totalPrice == null) {
            reject(segmentifyCallback, "You must fill totalPrice before accessing sendPaymentInformation event")
            return
        }

        if (checkoutModel.productList == null) {
            reject(segmentifyCallback, "you must fill productList before accessing sendPaymentInformation event method")
            return
        }

        EventController.sendCheckout(checkoutModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendPaymentInformation(totalPrice: Double, productList: ArrayList<ProductModel>, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        var checkoutModel = CheckoutModel()
        checkoutModel.eventName = Constant.checkoutEventName
        checkoutModel.checkoutStep = Constant.paymentInformationStep
        if (checkoutModel.totalPrice == null) {
            reject(segmentifyCallback, "You must fill totalPrice before accessing sendPaymentInformation event")
            return
        }

        if (checkoutModel.productList == null) {
            reject(segmentifyCallback, "you must fill productList before accessing sendPaymentInformation event method")
            return
        }

        checkoutModel.totalPrice = totalPrice
        checkoutModel.productList = productList

        EventController.sendCheckout(checkoutModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendAddOrRemoveBasket(basketModel: BasketModel) {
        basketModel.eventName = Constant.basketOperationsEventName

        if (basketModel.step == null) {
            SegmentifyLogger.printErrorLog("You must fill step before accessing sendAddOrRemoveBasket event method")
            return
        }
        if (basketModel.productId == null) {
            SegmentifyLogger.printErrorLog("You must fill productId before accessing sendAddOrRemoveBasket event method")
            return
        }
        if (basketModel.quantity == null) {
            SegmentifyLogger.printErrorLog("You must fill quantity before accessing sendAddOrRemoveBasket event method")
            return
        }

        basketModel.activeBanners = clickedBanners

        EventController.sendAddOrRemoveBasket(basketModel)
    }

    fun sendAddOrRemoveBasket(basketStep: String, productId: String, quantity: Double?, price: Double?) {
        var basketModel = BasketModel()
        basketModel.eventName = Constant.basketOperationsEventName

        if (basketStep == null) {
            SegmentifyLogger.printErrorLog("You must fill step before accessing sendAddOrRemoveBasket event method")
            return
        }
        if (productId == null) {
            SegmentifyLogger.printErrorLog("You must fill productId before accessing sendAddOrRemoveBasket event method")
            return
        }
        if (quantity == null) {
            SegmentifyLogger.printErrorLog("You must fill quantity before accessing sendAddOrRemoveBasket event method")
            return
        }
        if (price == null) {
            SegmentifyLogger.printErrorLog("You must fill price before accessing sendAddOrRemoveBasket event method")
            return
        }

        basketModel.step = basketStep
        basketModel.productId = productId
        basketModel.quantity = quantity
        basketModel.price = price
        basketModel.activeBanners = clickedBanners


        EventController.sendAddOrRemoveBasket(basketModel)
    }

    fun sendWishlist(wishlistModel: WishlistModel) {
        wishlistModel.eventName = Constant.wishlistEventName

        val error = WishlistValidation.findError(wishlistModel.step, wishlistModel.productId, wishlistModel.favoritesList)
        if (error != null) {
            SegmentifyLogger.printErrorLog(error)
            return
        }

        wishlistModel.activeBanners = clickedBanners

        EventController.sendWishlist(wishlistModel)
    }

    fun sendWishlistAdd(productId: String) {
        sendWishlistProductStep(Constant.wishlistAddStep, productId)
    }

    fun sendWishlistRemove(productId: String) {
        sendWishlistProductStep(Constant.wishlistRemoveStep, productId)
    }

    fun sendWishlistDetail(productId: String) {
        sendWishlistProductStep(Constant.wishlistDetailStep, productId)
    }

    fun sendWishlistViewFavorites(favoritesList: List<String>) {
        val wishlistModel = WishlistModel()
        wishlistModel.step = Constant.wishlistViewFavoritesStep
        wishlistModel.favoritesList = favoritesList
        sendWishlist(wishlistModel)
    }

    private fun sendWishlistProductStep(step: String, productId: String) {
        val wishlistModel = WishlistModel()
        wishlistModel.step = step
        wishlistModel.productId = productId
        sendWishlist(wishlistModel)
    }

    fun sendPurchase(checkoutModel: CheckoutModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        checkoutModel.eventName = Constant.checkoutEventName
        checkoutModel.checkoutStep = Constant.paymentPurchaseStep

        if (checkoutModel.totalPrice == null) {
            reject(segmentifyCallback, "You must fill totalPrice before accessing sendPurchase event")
            return
        }
        if (checkoutModel.productList == null || checkoutModel.productList?.size == 0) {
            reject(segmentifyCallback, "You must fill productList before accessing sendPurchase event method")
            return
        }

        checkoutModel.activeBanners = clickedBanners

        EventController.sendCheckout(checkoutModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendPurchase(totalPrice: Double, productList: ArrayList<ProductModel>, orderNo: String?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        var checkoutModel = CheckoutModel()
        checkoutModel.eventName = Constant.checkoutEventName
        checkoutModel.checkoutStep = Constant.paymentPurchaseStep
        checkoutModel.totalPrice = totalPrice
        checkoutModel.productList = productList
        checkoutModel.activeBanners = clickedBanners
        checkoutModel.orderNo = orderNo

        EventController.sendCheckout(checkoutModel, object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    @JvmOverloads
    fun sendImpression(instanceId: String, interactionId: String, correlationId: String? = null) {
        var interactionModel = InteractionModel()
        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.impressionStep
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId
        interactionModel.correlationId = correlationId
        EventController.sendInteractionEvent(interactionModel)

    }

    fun sendImpression(interactionModel: InteractionModel) {
        if (interactionModel.instanceId.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill instanceId before sending interaction event")
            return
        }
        if (interactionModel.interactionId.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill interactionId before sending interaction event")
            return
        }

        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.impressionStep

        EventController.sendInteractionEvent(interactionModel)
    }

    @JvmOverloads
    fun sendWidgetView(instanceId: String, interactionId: String, correlationId: String? = null) {
        var interactionModel = InteractionModel()
        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.widgetViewStep
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId
        interactionModel.correlationId = correlationId

        EventController.sendInteractionEvent(interactionModel)
    }

    fun sendWidgetView(interactionModel: InteractionModel) {
        if (interactionModel.instanceId.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill instanceId before sending interaction event")
            return
        }
        if (interactionModel.interactionId.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill interactionId before sending interaction event")
            return
        }

        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.widgetViewStep

        EventController.sendInteractionEvent(interactionModel)
    }

    @JvmOverloads
    fun sendClickView(instanceId: String, interactionId: String, correlationId: String? = null) {
        var interactionModel = InteractionModel()
        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.clickStep
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId
        interactionModel.correlationId = correlationId

        EventController.sendInteractionEvent(interactionModel)
    }

    fun sendClickView(interactionModel: InteractionModel) {
        if (interactionModel.instanceId.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill instanceId before sending interaction event")
            return
        }
        if (interactionModel.interactionId.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill interactionId before sending interaction event")
            return
        }

        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.clickStep

        EventController.sendInteractionEvent(interactionModel)
    }

    private fun sendPushClick(instanceId: String, interactionId: String, correlationId: String? = null) {
        val interactionModel = InteractionModel()
        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.pushStep
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId
        interactionModel.correlationId = correlationId

        EventController.sendInteractionEvent(interactionModel)
    }

    @JvmOverloads
    fun sendSearchClickView(instanceId: String, interactionId: String, correlationId: String? = null) {
        var interactionModel = InteractionModel()
        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.searchStep
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId
        interactionModel.correlationId = correlationId

        EventController.sendInteractionEvent(interactionModel)
    }

    fun sendSearchClickView(interactionModel: InteractionModel) {
        if (interactionModel.instanceId.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill instanceId before sending interaction event")
            return
        }
        if (interactionModel.interactionId.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill interactionId before sending interaction event")
            return
        }

        interactionModel.eventName = Constant.interactionEventName
        interactionModel.type = Constant.searchStep

        EventController.sendInteractionEvent(interactionModel)
    }

    fun sendUserTraits(properties: Map<String, Any?>) {
        if (properties.isEmpty()) return

        val model = UserTraitsEventModel().apply {
            eventName = Constant.userTraitsEventName
            this.properties = properties.filterValues { it != null }
        }
        EventController.sendUserTraits(model)
    }

    /* CDP user events (parity with @segmentify/integration) */

    fun userTraits(payload: CdpEventsPayload) {
        val configured = CdpConsent.withConsentDefaults(payload) ?: return
        sendCdpUserEvent(Constant.userTraitsEventName, configured)
    }

    fun identityUser(payload: CdpEventsPayload) {
        val configured = CdpConsent.withConsentDefaults(payload) ?: return
        if (!CdpUserProfileStore.default.shouldSendIdentify(configured)) return
        sendCdpUserEvent(Constant.userIdentityEventName, configured, identityPayload = configured)
    }

    fun registerUser(payload: CdpEventsPayload) {
        val configured = CdpConsent.withConsentDefaults(payload) ?: return
        sendCdpUserEvent(Constant.userRegisterEventName, configured)
    }

    fun loginUser(payload: CdpEventsPayload) {
        val configured = CdpConsent.withConsentDefaults(payload) ?: return
        sendCdpUserEvent(Constant.userLoginEventName, configured)
    }

    fun logoutUser(payload: CdpEventsPayload) {
        val configured = CdpConsent.withConsentDefaults(payload) ?: return
        sendCdpUserEvent(Constant.userLogoutEventName, configured)
    }

    fun subscribeUser(properties: SubscribeProperties) {
        sendCdpUserEvent(Constant.userSubscribeEventName, properties)
    }

    fun unsubscribeUser(payload: UnsubscribePayload) {
        sendCdpUserEvent(Constant.userUnsubscribeEventName, payload)
    }

    private fun sendCdpUserEvent(name: String, properties: Any, identityPayload: CdpEventsPayload? = null) {
        val model = UserTraitsEventModel().apply {
            eventName = name
            this.properties = properties
        }
        EventController.sendCdpUserEvent(model, identityPayload)
    }

    fun sendUserRegister(userModel: UserModel) {
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.registerStep

        if (userModel.email == null) {
            SegmentifyLogger.printErrorLog("You must fill email or email before accessing sendUserLogout event")
            return
        }

        EventController.sendUserOperation(userModel)

    }

    fun sendUserRegister(username: String?, fullName: String?, email: String?, mobilePhone: String?, gender: String?, age: String?, birthdate: String?, whatsappNtf: Boolean?, smsNtf: Boolean?, emailNtf: Boolean?) {
        var userModel = UserModel()
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.registerStep
        userModel.externalId = username
        userModel.fullName = fullName
        userModel.email = email
        userModel.mobilePhone = mobilePhone
        userModel.gender = gender
        userModel.age = age
        userModel.birthDate = birthdate
        userModel.emailNtf= emailNtf
        userModel.smsNtf = smsNtf
        userModel.whatsappNtf = whatsappNtf


        EventController.sendUserOperation(userModel)
    }

    fun sendUserLogin(userModel: UserModel) {
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.signInStep

        if (userModel?.email.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill email before accessing change user event")
            return
        }

        EventController.sendUserOperation(userModel)
    }

    fun sendUserLogin(username: String?, email: String?) {
        var userModel = UserModel()
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.signInStep
        userModel.externalId = username
        userModel.email = email

        EventController.sendUserOperation(userModel)
    }

    fun sendUserLogout(username: String?, email: String?) {
        var userModel = UserModel()
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.logoutStep
        userModel.externalId = username
        userModel.email = email

        EventController.sendUserOperation(userModel)
    }

    fun sendUserUpdate(userModel: UserModel) {
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.updateUserStep

        if (userModel.email.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill username or email before accessing sendUserUpdate event")
            return
        }

        EventController.sendUserOperation(userModel)
    }

    fun sendUserUpdate(username: String?, fullName: String?, email: String?, mobilePhone: String?, gender: String?, age: String?, birthdate: String?, isRegistered: String?, isLogin: Boolean?, emailNtf: Boolean?, smsNtf: Boolean?, whatsappNtf: Boolean?) {
        var userModel = UserModel()
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.updateUserStep
        userModel.externalId = username
        userModel.fullName = fullName
        userModel.email = email
        userModel.mobilePhone = mobilePhone
        userModel.gender = gender
        userModel.age = age
        userModel.birthDate = birthdate
        userModel.isRegistered = isRegistered
        userModel.isLogin = isLogin
        userModel.emailNtf = emailNtf
        userModel.smsNtf = smsNtf
        userModel.whatsappNtf = whatsappNtf



        EventController.sendUserOperation(userModel)
    }

    @Deprecated("User change event is deprecated. You do not need to call this method anymore for user ID changes.")
    fun sendChangeUser(userChangeModel: UserChangeModel) {
    }

    fun setAdvertisingIdentifier(adIdentifier: String?) {
        segmentifyObject.advertisingIdentifier = adIdentifier
    }

    fun setAppVersion(appVersion: String?) {
        segmentifyObject.appVersion = appVersion
    }

    @JvmOverloads
    fun sendNotification(notificationModel: NotificationModel, callback: PushResultCallback? = null) {
        if (clientPreferences == null) {
            SegmentifyLogger.printErrorLog("SDK is not configured, call SegmentifyManager.config first")
            callback?.onError("Notification not sent: SDK is not configured, call SegmentifyManager.config first")
            return
        }
        if (notificationModel.type == NotificationType.PERMISSION_INFO) {

            if (notificationModel.deviceToken.isNullOrEmpty()) {
                SegmentifyLogger.printErrorLog("You must fill deviceToken before accessing notification event")
                callback?.onError("Notification not sent: deviceToken is empty")
                return
            }
        }
        notificationModel.sdkVersion = PushInteraction.registrationSdkVersion(notificationModel.type)
        PushController.sendNotification(notificationModel, callback)
    }

    fun handlePushReceived(payload: SegmentifyPushPayload) {
        PushInteraction.onPushReceived(payload) { type, instanceId ->
            sendPushInteraction(type, instanceId, payload.correlationId)
        }
    }

    fun handlePushClicked(payload: SegmentifyPushPayload) {
        PushInteraction.onPushClicked(payload) { type, instanceId ->
            sendPushInteraction(type, instanceId, payload.correlationId)
        }
    }

    private fun sendPushInteraction(type: NotificationType, instanceId: String, correlationId: String?) {
        val notificationModel = NotificationModel()
        notificationModel.type = type
        notificationModel.instanceId = instanceId
        notificationModel.correlationId = correlationId
        sendNotificationInteraction(notificationModel)
    }


    fun sendNotificationInteraction(notificationModel: NotificationModel) {
        if (clientPreferences == null) {
            SegmentifyLogger.printErrorLog("SDK is not configured, call SegmentifyManager.config first")
            return
        }
        notificationModel.correlationId = PushInteraction.normalizeCorrelationId(notificationModel.correlationId)

        if (notificationModel.type == NotificationType.VIEW) {
            if (notificationModel.instanceId.isNullOrEmpty()) {
                SegmentifyLogger.printErrorLog("You must fill instanceId before accessing notification view event")
                return
            }
        }

        if (notificationModel.type == NotificationType.CLICK) {
            if (notificationModel.instanceId.isNullOrEmpty()) {
                SegmentifyLogger.printErrorLog("You must fill instanceId before accessing notification click event")
                return
            } else {
                clientPreferences?.setPushCampaignId(notificationModel.instanceId!!)
                sendPushClick(notificationModel.instanceId!!, PushInteraction.resolveInteractionId(notificationModel.instanceId!!, notificationModel.interactionId), notificationModel.correlationId)
            }
        }
        PushController.sendNotificationInteraction(notificationModel)
    }

    fun getTrackingParameters(): UtmModel {
        return UtmModel()
    }

    fun clearLastSearchHistory(userModel: UserModel) {
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.deleteLastSearchStep

        EventController.sendUserOperation(userModel)
    }

    fun clearLastSearchHistory(lastSearchDeletedKeyword: String?) {
        var userModel = UserModel()
        userModel.eventName = Constant.userOperationEventName
        userModel.userOperationStep = Constant.deleteLastSearchStep
        userModel.lastSearchDeletedKeywords = lastSearchDeletedKeyword

        EventController.sendUserOperation(userModel)
    }

}
