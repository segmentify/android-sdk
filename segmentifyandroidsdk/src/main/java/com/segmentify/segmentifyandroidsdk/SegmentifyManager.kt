package com.segmentify.segmentifyandroidsdk

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.segmentify.segmentifyandroidsdk.controller.CouponController
import com.segmentify.segmentifyandroidsdk.controller.EventController
import com.segmentify.segmentifyandroidsdk.controller.SdkFields
import com.segmentify.segmentifyandroidsdk.controller.KeyController
import com.segmentify.segmentifyandroidsdk.controller.PushController
import com.segmentify.segmentifyandroidsdk.model.*
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedPageModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedResponseModel
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyUserAgent
import com.segmentify.segmentifyandroidsdk.utils.CdpConsent
import com.segmentify.segmentifyandroidsdk.utils.CdpUserProfileStore
import com.segmentify.segmentifyandroidsdk.utils.CheckoutCoupon
import com.segmentify.segmentifyandroidsdk.utils.ClaimCouponCallback
import com.segmentify.segmentifyandroidsdk.utils.CouponCampaignListener
import com.segmentify.segmentifyandroidsdk.utils.ClientPreferences
import com.segmentify.segmentifyandroidsdk.utils.Constant
import com.segmentify.segmentifyandroidsdk.utils.PushInteraction
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyRequestObserver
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

    fun setConfig(apiKey: String, dataCenterUrl: String, subDomain: String) {
        this.configModel.apiKey = apiKey
        this.configModel.dataCenterUrl = dataCenterUrl
        this.configModel.subDomain = subDomain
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

    /**
     * Sets, or with null removes, the observer that hears every HTTP request
     * the SDK makes. See [SegmentifyRequestObserver] for what it receives.
     */
    fun setRequestObserver(observer: SegmentifyRequestObserver?) {
        requestObserver = observer
    }

    @Volatile
    internal var requestObserver: SegmentifyRequestObserver? = null

    /**
     * Forgets the stored user id and session id, so that the SDK asks for new
     * ones: the next events belong to a new, unknown user. For "sign out and
     * start over" in an app, and for test builds.
     *
     * Also forgotten: the banners the user clicked, the push campaign that
     * brought them in, and the profile last sent with identityUser.
     *
     * A model takes the current ids when it is created, and ids on a model
     * are never replaced. A model created before the reset still belongs to
     * the old user: create models after it. A key request that is on its way
     * when this is called can still store the ids it brings.
     *
     * Does nothing before config().
     */
    fun resetIdentity() {
        synchronized(clickedBannersLock) { clicked = LinkedList() }
        val preferences = clientPreferences ?: return
        preferences.clearIdentity()
        CdpUserProfileStore.default.reset()
        KeyController.pendingEvents.ensureIds()
    }

    /** The application's context, from config(); for the clipboard. Not an activity's, so nothing leaks. */
    @SuppressLint("StaticFieldLeak")
    @Volatile
    internal var appContext: Context? = null

    // Coupons of pool-linked engagement campaigns: scratch, wheel of fortune, countdown (SFY-28188).

    /**
     * Sets, or with null removes, the listener that hears the coupon
     * campaigns of event answers: every campaign that carries a claim token.
     * Called on the main thread, once for every event answer that has at
     * least one coupon campaign. The events' own callbacks are not changed.
     */
    fun setCouponCampaignListener(listener: CouponCampaignListener?) {
        CouponController.campaignListener = listener
    }

    /**
     * Claims the coupon of the campaign [instanceId] with its claim [token]
     * (CouponCampaign.claimToken), for the current user and session.
     * [callback] is called once, on the main thread, with WIN and the coupon,
     * LOSE, or UNAVAILABLE for anything that went wrong; an expired token is
     * renewed once on the way. Before config() and before the SDK has its
     * user id and session id the answer is UNAVAILABLE, without a request.
     */
    fun claimCoupon(token: String, instanceId: String, callback: ClaimCouponCallback) {
        CouponController.claim(token, instanceId, callback)
    }

    /** Puts a won coupon's [code] on the clipboard. Does nothing before config(). */
    fun copyCouponCode(code: String) {
        val context = appContext
        if (context == null) {
            SegmentifyLogger.printErrorLog("Coupon code not copied: SegmentifyManager.config must be called first")
            return
        }
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            clipboard.setPrimaryClip(ClipData.newPlainText("Coupon code", code))
        } catch (e: RuntimeException) {
            SegmentifyLogger.printErrorLog("Coupon code not copied: ${e.javaClass.simpleName}")
        }
    }

    /** A logStatus call made before config(); config() stores it. */
    @Volatile
    private var logVisibleBeforeConfig: Boolean? = null

    /** Whether the request log includes bodies; only while logging is on. */
    @Volatile
    internal var logBodies = false

    fun config(context: Context, appKey: String, dataCenterUrl: String, subDomain: String) {

        if (appKey.isBlank() || dataCenterUrl.isBlank() || subDomain.isBlank()) {
            SegmentifyLogger.printErrorLog("Api is not initialized, you can not enter null or empty parameter to config, please recheck your config parameters")
            return
        }

        clientPreferences = ClientPreferences(context)
        appContext = context.applicationContext ?: context
        logVisibleBeforeConfig?.let {
            clientPreferences?.setLogVisible(it)
            logVisibleBeforeConfig = null
        }
        SegmentifyUserAgent.init(context)
        this.configModel.apiKey = appKey
        this.configModel.dataCenterUrl = dataCenterUrl
        this.configModel.subDomain = subDomain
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

        EventController.sendPageView(pageModel, SdkFields(Constant.pageViewEventName), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendSearchPageView(pageModel: SearchPageModel, segmentifyCallback: SegmentifyCallback<SearchResponseModel>) {
        EventController.sendSearchView(pageModel, SdkFields(Constant.searchViewEventName), object : SegmentifyCallback<SearchResponseModel> {
            override fun onDataLoaded(data: SearchResponseModel) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }
   
    fun sendFacetedSearchPageView(pageModel: SearchFacetedPageModel, segmentifyCallback: SegmentifyCallback<SearchFacetedResponseModel>){
        EventController.sendFacetedSearchView(pageModel, SdkFields(Constant.searchViewEventName), object : SegmentifyCallback<SearchFacetedResponseModel>{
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

        EventController.sendBannerOperations(bannerOperationsModel, SdkFields(Constant.bannerOperationsEventName, type = Constant.bannerImpressionStep))
    }

    fun sendBannerClickEvent(bannerOperationsModel: BannerOperationsModel) {
        if (bannerOperationsModel == null) {
            SegmentifyLogger.printErrorLog("you must fill banneroperationsmodel before accessing bannerGroupViewEvent method")
            return
        }

        addClickedBanner(bannerOperationsModel)

        EventController.sendBannerOperations(bannerOperationsModel, SdkFields(Constant.bannerOperationsEventName, type = Constant.bannerClickStep))
    }

    fun sendBannerUpdateEvent(bannerOperationsModel: BannerOperationsModel) {
        if (bannerOperationsModel == null) {
            SegmentifyLogger.printErrorLog("you must fill banneroperationsmodel before accessing bannerGroupViewEvent method")
            return
        }

        EventController.sendBannerOperations(bannerOperationsModel, SdkFields(Constant.bannerOperationsEventName, type = Constant.bannerUpdateStep))
    }

    fun sendBannerGroupViewEvent(bannerGroupViewModel: BannerGroupViewModel) {
        if (bannerGroupViewModel == null) {
            SegmentifyLogger.printErrorLog("you must fill bannergroupviewmodel before accessing bannerGroupViewEvent method")
            return
        }

        EventController.sendBannerGroupView(bannerGroupViewModel, SdkFields(Constant.bannerGroupViewEventName))
    }

    fun sendInternalBannerGroupEvent(bannerGroupViewModel: BannerGroupViewModel) {
        if (bannerGroupViewModel == null) {
            SegmentifyLogger.printErrorLog("you must fill type before accessing InternalBannerGroupEvent method")
            return
        }

        EventController.sendInternalBannerGroup(bannerGroupViewModel, SdkFields(Constant.internalBannerGroupEventName))
    }

    fun sendCustomEvent(customEventModel: CustomEventModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        if (customEventModel == null || customEventModel?.type.isNullOrBlank()) {
            reject(segmentifyCallback, "you must fill type before accessing sendCustomEvent event method")
            return
        }

        EventController.sendCustomEvent(customEventModel, SdkFields(Constant.customEventName), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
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
        customEventModel.type = type

        EventController.sendCustomEvent(customEventModel, SdkFields(Constant.customEventName), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendProductView(productModel: ProductModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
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



        EventController.sendProductView(productModel, SdkFields(Constant.productViewEventName, activeBanners = clickedBanners), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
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

        EventController.sendProductView(productModel, SdkFields(Constant.productViewEventName, activeBanners = clickedBanners), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendCustomerInformation(checkoutModel: CheckoutModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {

        if (checkoutModel.totalPrice == null) {
            reject(segmentifyCallback, "You must fill totalPrice before accessing sendCustomerInformation event")
            return
        }

        if (checkoutModel.productList == null) {
            reject(segmentifyCallback, "you must fill productList before accessing sendCustomerInformation event method")
            return
        }

        EventController.sendCheckout(checkoutModel, SdkFields(Constant.checkoutEventName, step = Constant.customerInformationStep), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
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

        EventController.sendCheckout(checkoutModel, SdkFields(Constant.checkoutEventName, step = Constant.customerInformationStep), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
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

        EventController.sendCheckout(checkoutModel, SdkFields(Constant.checkoutEventName, step = Constant.viewBasketStep), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendViewBasket(checkoutModel: CheckoutModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        if (checkoutModel.totalPrice == null) {
            SegmentifyLogger.printErrorLog("You must fill totalPrice before accessing sendViewBasket event")
        }

        if (checkoutModel.productList == null) {
            SegmentifyLogger.printErrorLog("you must fill productList before accessing sendViewBasket event method")
        }

        EventController.sendCheckout(checkoutModel, SdkFields(Constant.checkoutEventName, step = Constant.viewBasketStep), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendPaymentInformation(checkoutModel: CheckoutModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        if (checkoutModel.totalPrice == null) {
            reject(segmentifyCallback, "You must fill totalPrice before accessing sendPaymentInformation event")
            return
        }

        if (checkoutModel.productList == null) {
            reject(segmentifyCallback, "you must fill productList before accessing sendPaymentInformation event method")
            return
        }

        EventController.sendCheckout(checkoutModel, SdkFields(Constant.checkoutEventName, step = Constant.paymentInformationStep), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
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

        EventController.sendCheckout(checkoutModel, SdkFields(Constant.checkoutEventName, step = Constant.paymentInformationStep), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendAddOrRemoveBasket(basketModel: BasketModel) {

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


        EventController.sendAddOrRemoveBasket(basketModel, SdkFields(Constant.basketOperationsEventName, activeBanners = clickedBanners))
    }

    fun sendAddOrRemoveBasket(basketStep: String, productId: String, quantity: Double?, price: Double?) {
        var basketModel = BasketModel()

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


        EventController.sendAddOrRemoveBasket(basketModel, SdkFields(Constant.basketOperationsEventName, activeBanners = clickedBanners))
    }

    fun sendWishlist(wishlistModel: WishlistModel) {
        val error = WishlistValidation.findError(wishlistModel.step, wishlistModel.productId, wishlistModel.favoritesList)
        if (error != null) {
            SegmentifyLogger.printErrorLog(error)
            return
        }

        EventController.sendWishlist(wishlistModel, SdkFields(Constant.wishlistEventName, activeBanners = clickedBanners))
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

        if (checkoutModel.totalPrice == null) {
            reject(segmentifyCallback, "You must fill totalPrice before accessing sendPurchase event")
            return
        }
        if (checkoutModel.productList == null || checkoutModel.productList?.size == 0) {
            reject(segmentifyCallback, "You must fill productList before accessing sendPurchase event method")
            return
        }


        EventController.sendCheckout(checkoutModel, SdkFields(Constant.checkoutEventName, step = Constant.paymentPurchaseStep, activeBanners = clickedBanners), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendPurchase(totalPrice: Double, productList: ArrayList<ProductModel>, orderNo: String?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendPurchase(totalPrice, productList, orderNo, null, segmentifyCallback)
    }

    fun sendPurchase(totalPrice: Double, productList: ArrayList<ProductModel>, orderNo: String?, coupon: String?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        var checkoutModel = CheckoutModel()
        checkoutModel.totalPrice = totalPrice
        checkoutModel.productList = productList
        checkoutModel.orderNo = orderNo
        checkoutModel.coupon = CheckoutCoupon.normalize(coupon)

        EventController.sendCheckout(checkoutModel, SdkFields(Constant.checkoutEventName, step = Constant.paymentPurchaseStep, activeBanners = clickedBanners), object : SegmentifyCallback<ArrayList<RecommendationModel>> {
            override fun onDataLoaded(data: ArrayList<RecommendationModel>) {
                segmentifyCallback.onDataLoaded(data)
            }

            override fun onError(error: SegmentifyException) {
                segmentifyCallback.onError(error)
            }
        })
    }

    fun sendImpression(instanceId: String, interactionId: String) {
        var interactionModel = InteractionModel()
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId
        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.impressionStep))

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


        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.impressionStep))
    }

    fun sendWidgetView(instanceId: String, interactionId: String) {
        var interactionModel = InteractionModel()
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId

        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.widgetViewStep))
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


        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.widgetViewStep))
    }

    fun sendClickView(instanceId: String, interactionId: String) {
        var interactionModel = InteractionModel()
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId

        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.clickStep))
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


        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.clickStep))
    }

    private fun sendPushClick(instanceId: String, interactionId: String) {
        val interactionModel = InteractionModel()
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId

        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.pushStep))
    }

    fun sendSearchClickView(instanceId: String, interactionId: String) {
        var interactionModel = InteractionModel()
        interactionModel.instanceId = instanceId
        interactionModel.interactionId = interactionId

        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.searchStep))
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


        EventController.sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.searchStep))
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

        if (userModel.email == null) {
            SegmentifyLogger.printErrorLog("You must fill email or email before accessing sendUserLogout event")
            return
        }

        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.registerStep))

    }

    fun sendUserRegister(username: String?, fullName: String?, email: String?, mobilePhone: String?, gender: String?, age: String?, birthdate: String?, whatsappNtf: Boolean?, smsNtf: Boolean?, emailNtf: Boolean?) {
        var userModel = UserModel()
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


        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.registerStep))
    }

    fun sendUserLogin(userModel: UserModel) {

        if (userModel?.email.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill email before accessing change user event")
            return
        }

        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.signInStep))
    }

    fun sendUserLogin(username: String?, email: String?) {
        var userModel = UserModel()
        userModel.externalId = username
        userModel.email = email

        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.signInStep))
    }

    fun sendUserLogout(username: String?, email: String?) {
        var userModel = UserModel()
        userModel.externalId = username
        userModel.email = email

        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.logoutStep))
    }

    fun sendUserUpdate(userModel: UserModel) {

        if (userModel.email.isNullOrBlank()) {
            SegmentifyLogger.printErrorLog("You must fill username or email before accessing sendUserUpdate event")
            return
        }

        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.updateUserStep))
    }

    fun sendUserUpdate(username: String?, fullName: String?, email: String?, mobilePhone: String?, gender: String?, age: String?, birthdate: String?, isRegistered: String?, isLogin: Boolean?, emailNtf: Boolean?, smsNtf: Boolean?, whatsappNtf: Boolean?) {
        var userModel = UserModel()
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



        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.updateUserStep))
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

    fun sendNotification(notificationModel: NotificationModel) {
        if (notificationModel.type == NotificationType.PERMISSION_INFO) {

            if (notificationModel.deviceToken.isNullOrEmpty()) {
                SegmentifyLogger.printErrorLog("You must fill deviceToken before accessing notification event")
                return
            }
        }
        PushController.sendNotification(notificationModel)
    }

    fun handlePushReceived(payload: SegmentifyPushPayload) {
        PushInteraction.onPushReceived(payload, ::sendPushInteraction)
    }

    /**
     * Reports a tap on a push. A tap on a button passes its [actionId]
     * (`action0`/`action1`, see `payload.buttons`) and is sent as a CLICK with
     * `params.actionId`; any other id, or none, is a tap on the notification
     * itself, as before SFY-24754. One function with a default, not two
     * overloads, so `SegmentifyManager::handlePushClicked` stays unambiguous;
     * Java still sees `handlePushClicked(payload)`.
     */
    @JvmOverloads
    fun handlePushClicked(payload: SegmentifyPushPayload, actionId: String? = null) {
        PushInteraction.onPushClicked(payload, actionId) { type, instanceId, button ->
            sendPushTap(type, instanceId, button)
        }
    }

    /**
     * Tells Segmentify whether this app shows push buttons (SFY-24754). Every
     * later push registration (`PERMISSION_INFO`) sends `supportsActions`, and
     * a device registered with `true` gets the button version of bulk pushes:
     * a data-only message the app must display itself, also in the background.
     *
     * The value is not stored: call it before every registration, token
     * refreshes included. A registration without it is stored as `false`.
     */
    @JvmOverloads
    fun enablePushActions(enabled: Boolean = true) {
        PushInteraction.pushActionsEnabled = enabled
    }

    private fun sendPushInteraction(type: NotificationType, instanceId: String) {
        sendPushTap(type, instanceId, null)
    }

    private fun sendPushTap(type: NotificationType, instanceId: String, actionId: String?) {
        val notificationModel = NotificationModel()
        notificationModel.type = type
        notificationModel.instanceId = instanceId
        sendInteraction(notificationModel, actionId)
    }


    fun sendNotificationInteraction(notificationModel: NotificationModel) {
        sendInteraction(notificationModel, null)
    }

    private fun sendInteraction(notificationModel: NotificationModel, actionId: String?) {

        if (notificationModel.type == NotificationType.VIEW) {
            if (notificationModel.instanceId.isNullOrEmpty()) {
                SegmentifyLogger.printErrorLog("You must fill instanceId before accessing notification view event")
                return
            }
        }

        if (notificationModel.type == NotificationType.CLICK) {
            val instanceId = notificationModel.instanceId
            if (instanceId.isNullOrEmpty()) {
                SegmentifyLogger.printErrorLog("You must fill instanceId before accessing notification click event")
                return
            }
            clientPreferences?.setPushCampaignId(instanceId)
            sendPushClick(instanceId, PushInteraction.resolveInteractionId(instanceId, notificationModel.interactionId))
        }
        PushController.sendNotificationInteraction(notificationModel, actionId)
    }

    fun getTrackingParameters(): UtmModel {
        return UtmModel()
    }

    fun clearLastSearchHistory(userModel: UserModel) {

        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.deleteLastSearchStep))
    }

    fun clearLastSearchHistory(lastSearchDeletedKeyword: String?) {
        var userModel = UserModel()
        userModel.lastSearchDeletedKeywords = lastSearchDeletedKeyword

        EventController.sendUserOperation(userModel, SdkFields(Constant.userOperationEventName, step = Constant.deleteLastSearchStep))
    }

}
