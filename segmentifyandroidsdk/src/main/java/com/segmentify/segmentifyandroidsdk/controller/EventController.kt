package com.segmentify.segmentifyandroidsdk.controller

import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.SegmentifyManager
import com.segmentify.segmentifyandroidsdk.model.*
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedEventResponseModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedPageModel
import com.segmentify.segmentifyandroidsdk.model.faceted.SearchFacetedResponseModel
import com.segmentify.segmentifyandroidsdk.network.ConnectionManager
import com.segmentify.segmentifyandroidsdk.network.Factories.EventFactory
import com.segmentify.segmentifyandroidsdk.network.NetworkCallback
import com.segmentify.segmentifyandroidsdk.utils.EventFieldRules
import com.segmentify.segmentifyandroidsdk.utils.CdpUserProfileStore
import com.segmentify.segmentifyandroidsdk.utils.Constant
import com.segmentify.segmentifyandroidsdk.utils.CheckoutCoupon
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import retrofit2.Call

internal object EventController {

    /**
     * Runs [send] with the event once it carries a user id and a session id.
     * Events sent before the ids arrived (first launch) wait for them instead
     * of being dropped; ids the app set on its model are never replaced.
     */
    private fun whenSessionReady(event: EventSnapshot, onError: ((SegmentifyException) -> Unit)? = null, send: (EventSnapshot) -> Unit) {
        val preferences = SegmentifyManager.clientPreferences
        if (preferences == null) {
            report(SegmentifyException(ConnectionManager.NOT_CONFIGURED), onError)
            return
        }
        // The model took the stored session id when it was created; drop it if
        // the session has ended since (SFY-28789).
        var current = event
        if (!current.sessionId.isNullOrEmpty() && current.sessionId == preferences.getSessionId()) {
            current = current.with(EventSnapshot.SESSION_ID, SessionWindow.activeSessionId(preferences))
        }
        val sendOrReport = { ready: EventSnapshot ->
            try {
                SessionWindow.extend(preferences)
                send(ready)
            } catch (e: SegmentifyException) {
                report(e, onError)
            }
        }
        if (!current.userId.isNullOrEmpty() && !current.sessionId.isNullOrEmpty()) {
            sendOrReport(current)
            return
        }
        val waiting = current
        KeyController.pendingEvents.submit({ ids ->
            var ready = waiting
            if (ready.userId.isNullOrEmpty()) {
                ready = ready.with(EventSnapshot.USER_ID, ids.userId)
            }
            if (ready.sessionId.isNullOrEmpty()) {
                ready = ready.with(EventSnapshot.SESSION_ID, ids.sessionId)
            }
            sendOrReport(ready)
        }, { cause ->
            if (onError != null) {
                onError(givenUp(cause))
            }
        })
    }

    /**
     * The event as [this] model holds it now, with what the SDK decided about
     * it ([sdk]; null when the model already says it), or null when the model cannot be
     * written as JSON; that is reported like any other event that was not sent.
     * Taken once for each event the app sends, so this is where it gets its id.
     */
    private inline fun <reified E : SegmentifyObject> E.snapshot(sdk: SdkFields?, noinline onError: ((SegmentifyException) -> Unit)? = null): EventSnapshot? {
        return try {
            EventSnapshot.of(this, E::class.java).with(sdk).withNewEventId()
        } catch (e: RuntimeException) {
            report(SegmentifyException("The event could not be read: " + e.message, null, e), onError)
            null
        }
    }

    /** An event that could not be sent: logged, and handed to the host when it gave a callback. */
    private fun report(error: SegmentifyException, onError: ((SegmentifyException) -> Unit)?) {
        SegmentifyLogger.printErrorLog(error.message.toString())
        onError?.invoke(error)
    }

    /** The error for an event that never left the queue, carrying the reason when one is known. */
    private fun givenUp(cause: Throwable?): SegmentifyException {
        if (cause == null) {
            return SegmentifyException("The event was given up: too many events were waiting for a user id and session id")
        }
        val status = (cause as? SegmentifyException)?.httpStatus
        return SegmentifyException("The event was given up, no user id and session id: " + cause.message, status, cause)
    }

    /**
     * The one way an event leaves the SDK. Waits for the ids, makes the request
     * with the configured api key and answers at most one of the callbacks.
     *
     * [onError] hears every reason the event was not delivered, whether it
     * never left the queue or the request failed. [onEmptyAnswer] is for
     * events that count as delivered on a 2xx answer without a body; without
     * it such an answer is an error.
     *
     * The coupon campaigns of every answer go to the app's
     * CouponCampaignListener, whatever the event.
     */
    private fun <T> send(
        event: EventSnapshot,
        onError: ((SegmentifyException) -> Unit)? = null,
        onEmptyAnswer: (() -> Unit)? = null,
        onAnswer: (T) -> Unit = {},
        request: EventFactory.(body: JsonObject, apiKey: String) -> Call<T>
    ) {
        whenSessionReady(event, onError) { ready ->
            val apiKey = SegmentifyManager.configModel.apiKey
            if (apiKey.isNullOrBlank()) {
                throw SegmentifyException(ConnectionManager.NOT_CONFIGURED)
            }
            ConnectionManager.getEventFactory().request(ready.body(), apiKey).enqueue(object : NetworkCallback<T>() {
                override fun onSuccess(response: T) {
                    onAnswer(response)
                    // After the event's own answer, which it leaves as it was (SFY-28188).
                    CouponController.deliverCampaigns(response)
                }

                override fun onEmptySuccess(error: SegmentifyException) {
                    if (onEmptyAnswer != null) {
                        onEmptyAnswer()
                    } else {
                        super.onEmptySuccess(error)
                    }
                }

                override fun onGiveUp(error: SegmentifyException) {
                    onError?.invoke(error)
                }
            })
        }
    }

    /** Sends an event that nobody waits for an answer to. */
    private fun sendOnly(event: EventSnapshot?) {
        send<Any>(event ?: return) { body, apiKey -> post(body, apiKey) }
    }

    /** Sends an event whose answer carries recommendations for [callback]. */
    private fun sendForRecommendations(event: EventSnapshot?, callback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        send<EventResponseModel>(
            event ?: return,
            { callback.onError(it) },
            onAnswer = { callback.onDataLoaded(reformatResponse(it)) }
        ) { body, apiKey -> postForRecommendations(body, apiKey) }
    }

    fun sendPageView(pageModel: PageModel, sdk: SdkFields?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendForRecommendations(pageModel.snapshot(sdk) { segmentifyCallback.onError(it) }, segmentifyCallback)
    }

    fun sendCustomEvent(customEventModel: CustomEventModel, sdk: SdkFields?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendForRecommendations(customEventModel.snapshot(sdk) { segmentifyCallback.onError(it) }, segmentifyCallback)
    }

    fun sendProductView(productModel: ProductModel, sdk: SdkFields?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendForRecommendations(productModel.snapshot(sdk) { segmentifyCallback.onError(it) }, segmentifyCallback)
    }

    fun sendCheckout(checkoutModel: CheckoutModel, sdk: SdkFields?, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendForRecommendations(checkoutEvent(checkoutModel, sdk) { segmentifyCallback.onError(it) }, segmentifyCallback)
    }

    fun sendSearchView(pageModel: SearchPageModel, sdk: SdkFields?, segmentifyCallback: SegmentifyCallback<SearchResponseModel>) {
        send<SearchEventResponseModel>(
            pageModel.snapshot(sdk) { segmentifyCallback.onError(it) } ?: return,
            { segmentifyCallback.onError(it) },
            onAnswer = { segmentifyCallback.onDataLoaded(reformatSearchResponse(it)) }
        ) { body, apiKey -> postForSearch(body, apiKey) }
    }

    fun reformatSearchResponse(response: SearchEventResponseModel): SearchResponseModel {
        val result = response.search?.firstOrNull()?.firstOrNull() ?: return SearchResponseModel()
        // The views belong to the campaign that answered: BEFORE_SEARCH for the
        // box before a query, SEARCH for the results of one. The backend keeps
        // a report for each. Without a campaign nothing of one was shown.
        val campaign = result.campaign?.instanceId?.takeIf { it.isNotBlank() }
        if (campaign != null) {
            SegmentifyManager.sendWidgetView(campaign, "static")
            SegmentifyManager.sendImpression(campaign, "static")
        }
        return result
    }

    fun sendFacetedSearchView(pageModel: SearchFacetedPageModel, sdk: SdkFields?, segmentifyCallback: SegmentifyCallback<SearchFacetedResponseModel>) {
        send<SearchFacetedEventResponseModel>(
            pageModel.snapshot(sdk) { segmentifyCallback.onError(it) } ?: return,
            { segmentifyCallback.onError(it) },
            onAnswer = { segmentifyCallback.onDataLoaded(reformatSearchFacetedResponse(it)) }
        ) { body, apiKey -> postForFacetedSearch(body, apiKey) }
    }

    fun reformatSearchFacetedResponse(response: SearchFacetedEventResponseModel): SearchFacetedResponseModel {
        return response.search?.firstOrNull()?.firstOrNull() ?: SearchFacetedResponseModel()
    }

    /**
     * The checkout event with the coupon trimmed; a blank coupon is no coupon, so no "coupon" key is sent
     * (SFY-28179). The coupon belongs to the purchase only: an app that reuses one model for the earlier
     * checkout steps does not send it on them, as on iOS. The app's model is not changed.
     */
    internal fun checkoutEvent(checkoutModel: CheckoutModel, sdk: SdkFields? = null, onError: ((SegmentifyException) -> Unit)? = null): EventSnapshot? {
        val coupon = if (sdk?.step == Constant.paymentPurchaseStep) CheckoutCoupon.normalize(checkoutModel.coupon) else null
        return checkoutModel.snapshot(sdk, onError)?.with(COUPON, coupon)
    }

    /**
     * The basket event with its step in the form the backend accepts. Null
     * when it is not a basket step: the event must not be sent, because the
     * backend would reject the whole call (SFY-29151). The app's model is not
     * changed.
     */
    internal fun basketEvent(basketModel: BasketModel, sdk: SdkFields? = null): EventSnapshot? {
        val event = basketModel.snapshot(sdk) ?: return null
        val step = EventFieldRules.basketStep(event.text(STEP))
        if (step == null) {
            SegmentifyLogger.printErrorLog("Basket event not sent: step must be add, remove or clear, but was \"${event.text(STEP)}\"")
            return null
        }
        return event.with(STEP, step)
    }

    /**
     * The user event with its birth date and isRegistered in the form the
     * backend accepts, and without one it could not read: the rest of the
     * event is still sent (SFY-29151, SFY-29442). The app's model is not
     * changed.
     */
    internal fun userEvent(userModel: UserModel, sdk: SdkFields? = null): EventSnapshot? {
        var event = userModel.snapshot(sdk) ?: return null
        event.text(BIRTH_DATE)?.let { given ->
            val birthDate = EventFieldRules.birthDate(given)
            if (birthDate == null) {
                // The value itself is not logged: it is the user's birth date, and this log is always on.
                SegmentifyLogger.printErrorLog("birthDate left out of the user event: expected dd.MM.yyyy or yyyy-MM-dd")
            }
            event = event.with(BIRTH_DATE, birthDate)
        }
        event.text(IS_REGISTERED)?.let { given ->
            val isRegistered = EventFieldRules.booleanText(given)
            if (isRegistered == null) {
                SegmentifyLogger.printErrorLog("isRegistered left out of the user event: expected true or false, but was \"$given\"")
            }
            event = event.with(IS_REGISTERED, isRegistered)
        }
        return event
    }

    // Names of the JSON fields the rules above read and write.
    private const val STEP = EventSnapshot.STEP
    private const val COUPON = "coupon"
    private const val BIRTH_DATE = "birthDate"
    private const val IS_REGISTERED = "isRegistered"

    fun sendAddOrRemoveBasket(basketModel: BasketModel, sdk: SdkFields?) {
        sendOnly(basketEvent(basketModel, sdk))
    }

    fun sendWishlist(wishlistModel: WishlistModel, sdk: SdkFields?) {
        sendOnly(wishlistModel.snapshot(sdk))
    }

    fun sendUserOperation(userModel: UserModel, sdk: SdkFields?) {
        sendOnly(userEvent(userModel, sdk))
    }

    fun sendUserTraits(userTraitsEventModel: UserTraitsEventModel) {
        sendOnly(userTraitsEventModel.snapshot(null))
    }

    /**
     * [identityPayload] is set for an identity event: it is remembered as sent
     * once the server took it, and released when it could not be delivered, so
     * that the same identity can be sent again.
     */
    fun sendCdpUserEvent(model: UserTraitsEventModel, identityPayload: CdpEventsPayload? = null) {
        val delivered = {
            if (identityPayload != null) {
                CdpUserProfileStore.default.markIdentifySent(identityPayload)
            }
        }
        val notDelivered = { _: SegmentifyException ->
            if (identityPayload != null) {
                CdpUserProfileStore.default.clearInFlightIdentify(identityPayload)
            }
        }
        send<Any>(
            model.snapshot(null, notDelivered) ?: return,
            onError = notDelivered,
            onEmptyAnswer = delivered,
            onAnswer = { delivered() }
        ) { body, apiKey -> post(body, apiKey) }
    }

    fun sendChangeUser(userChangeModel: UserChangeModel, sdk: SdkFields?, segmentifyCallback: SegmentifyCallback<Boolean>) {
        send<Any>(
            userChangeModel.snapshot(sdk) { segmentifyCallback.onError(it) } ?: return,
            { segmentifyCallback.onError(it) },
            onEmptyAnswer = { segmentifyCallback.onDataLoaded(true) },
            onAnswer = { segmentifyCallback.onDataLoaded(true) }
        ) { body, apiKey -> post(body, apiKey) }
    }

    fun sendInteractionEvent(interactionModel: InteractionModel, sdk: SdkFields?) {
        sendOnly(interactionModel.snapshot(sdk))
    }

    fun sendBannerOperations(bannerOperationOperationsModel: BannerOperationsModel, sdk: SdkFields?) {
        sendOnly(bannerOperationOperationsModel.snapshot(sdk))
    }

    /**
     * When the backend answers that it does not know this group's banners yet,
     * the same group is sent again as the internal event that carries them.
     * That is another event, so it gets an id of its own.
     */
    fun sendBannerGroupView(bannerGroupViewModel: BannerGroupViewModel, sdk: SdkFields?) {
        val event = bannerGroupViewModel.snapshot(sdk) ?: return
        send<Any>(
            event,
            onAnswer = { response ->
                if (asksForBannerDetails(response)) {
                    sendOnly(event.with(EventSnapshot.NAME, Constant.internalBannerGroupEventName).withNewEventId())
                }
            }
        ) { body, apiKey -> post(body, apiKey) }
    }

    /**
     * True when the first answer to a banner group view is `sendBannerDetails`:
     * the backend does not know this group's banners yet and asks for them.
     */
    internal fun asksForBannerDetails(response: Any?): Boolean {
        val body = response as? Map<*, *> ?: return false
        if (body["statusCode"] != "SUCCESS") {
            return false
        }
        val firstAnswers = (body["responses"] as? List<*>)?.firstOrNull() as? List<*>
        val firstAnswer = firstAnswers?.firstOrNull() as? Map<*, *>
        return firstAnswer?.get("type") == "sendBannerDetails"
    }

    fun sendInternalBannerGroup(bannerGroupViewModel: BannerGroupViewModel, sdk: SdkFields?) {
        sendOnly(bannerGroupViewModel.snapshot(sdk))
    }

    private fun reformatResponse(eventResponseModel: EventResponseModel) : ArrayList<RecommendationModel> {
        return RecommendationResponseParser.parse(eventResponseModel) { instanceId, actionId ->
            val interactionModel = InteractionModel()
            interactionModel.instanceId = instanceId
            interactionModel.interactionId = actionId
            sendInteractionEvent(interactionModel, SdkFields(Constant.interactionEventName, type = Constant.impressionStep))
        }
    }
}
