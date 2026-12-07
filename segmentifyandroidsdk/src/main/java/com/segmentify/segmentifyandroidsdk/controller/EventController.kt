package com.segmentify.segmentifyandroidsdk.controller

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
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyCallback
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyException
import com.segmentify.segmentifyandroidsdk.utils.SegmentifyLogger
import retrofit2.Call

internal object EventController {

    /**
     * Runs [send] once the event carries a user id and a session id. Events
     * created before the ids arrived (first launch) wait for them instead of
     * being dropped; ids set on the model by the caller are never overwritten.
     */
    private fun whenSessionReady(event: SegmentifyObject, onError: ((SegmentifyException) -> Unit)? = null, send: () -> Unit) {
        val preferences = SegmentifyManager.clientPreferences
        if (preferences == null) {
            report(SegmentifyException(ConnectionManager.NOT_CONFIGURED), onError)
            return
        }
        // The event took the stored session id when it was created; drop it if
        // the session has ended since (SFY-28789).
        if (!event.sessionId.isNullOrEmpty() && event.sessionId == preferences.getSessionId()) {
            event.sessionId = SessionWindow.activeSessionId(preferences)
        }
        val sendOrReport = {
            try {
                SessionWindow.extend(preferences)
                send()
            } catch (e: SegmentifyException) {
                report(e, onError)
            }
        }
        if (!event.userId.isNullOrEmpty() && !event.sessionId.isNullOrEmpty()) {
            sendOrReport()
            return
        }
        KeyController.pendingEvents.submit({ ids ->
            if (event.userId.isNullOrEmpty()) {
                event.userId = ids.userId
            }
            if (event.sessionId.isNullOrEmpty()) {
                event.sessionId = ids.sessionId
            }
            sendOrReport()
        }, { cause ->
            if (onError != null) {
                onError(givenUp(cause))
            }
        })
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
     */
    private fun <T> send(
        event: SegmentifyObject,
        onError: ((SegmentifyException) -> Unit)? = null,
        onEmptyAnswer: (() -> Unit)? = null,
        onAnswer: (T) -> Unit = {},
        request: EventFactory.(apiKey: String) -> Call<T>
    ) {
        whenSessionReady(event, onError) {
            val apiKey = SegmentifyManager.configModel.apiKey
            if (apiKey.isNullOrBlank()) {
                throw SegmentifyException(ConnectionManager.NOT_CONFIGURED)
            }
            ConnectionManager.getEventFactory().request(apiKey).enqueue(object : NetworkCallback<T>() {
                override fun onSuccess(response: T) {
                    onAnswer(response)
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

    /** Sends an event whose answer carries recommendations for [callback]. */
    private fun sendForRecommendations(
        event: SegmentifyObject,
        callback: SegmentifyCallback<ArrayList<RecommendationModel>>,
        request: EventFactory.(apiKey: String) -> Call<EventResponseModel>
    ) {
        send<EventResponseModel>(event, { callback.onError(it) }, onAnswer = { callback.onDataLoaded(reformatResponse(it)) }, request = request)
    }

    fun sendPageView(pageModel: PageModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendForRecommendations(pageModel, segmentifyCallback) { sendPageView(pageModel, it) }
    }

    fun sendCustomEvent(customEventModel: CustomEventModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendForRecommendations(customEventModel, segmentifyCallback) { sendCustomEvent(customEventModel, it) }
    }

    fun sendProductView(productModel: ProductModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendForRecommendations(productModel, segmentifyCallback) { sendProductView(productModel, it) }
    }

    fun sendCheckout(checkoutModel: CheckoutModel, segmentifyCallback: SegmentifyCallback<ArrayList<RecommendationModel>>) {
        sendForRecommendations(checkoutModel, segmentifyCallback) { sendPurchase(checkoutModel, it) }
    }

    fun sendSearchView(pageModel: SearchPageModel, segmentifyCallback: SegmentifyCallback<SearchResponseModel>) {
        send<SearchEventResponseModel>(
            pageModel,
            { segmentifyCallback.onError(it) },
            onAnswer = { segmentifyCallback.onDataLoaded(reformatSearchResponse(it)) }
        ) { sendSearchView(pageModel, it) }
    }

    fun reformatSearchResponse(response: SearchEventResponseModel): SearchResponseModel {
        val result = response.search?.firstOrNull()?.firstOrNull() ?: return SearchResponseModel()
        SegmentifyManager.sendWidgetView("SEARCH", "static")
        SegmentifyManager.sendImpression("SEARCH", "static")
        return result
    }

    fun sendFacetedSearchView(pageModel: SearchFacetedPageModel, segmentifyCallback: SegmentifyCallback<SearchFacetedResponseModel>) {
        send<SearchFacetedEventResponseModel>(
            pageModel,
            { segmentifyCallback.onError(it) },
            onAnswer = { segmentifyCallback.onDataLoaded(reformatSearchFacetedResponse(it)) }
        ) { sendFacetedSearchView(pageModel, it) }
    }

    fun reformatSearchFacetedResponse(response: SearchFacetedEventResponseModel): SearchFacetedResponseModel {
        return response.search?.firstOrNull()?.firstOrNull() ?: SearchFacetedResponseModel()
    }

    /**
     * Puts the basket step in the form the backend accepts. False when it is
     * not a basket step: the event must not be sent, because the backend would
     * reject the whole call (SFY-29151).
     */
    internal fun prepare(basketModel: BasketModel): Boolean {
        val step = EventFieldRules.basketStep(basketModel.step)
        if (step == null) {
            SegmentifyLogger.printErrorLog("Basket event not sent: step must be add, remove or clear, but was \"${basketModel.step}\"")
            return false
        }
        basketModel.step = step
        return true
    }

    /**
     * Puts the birth date and isRegistered in the form the backend accepts,
     * and leaves out one it could not read: the rest of the user event is
     * still sent (SFY-29151, SFY-29442).
     */
    internal fun prepare(userModel: UserModel) {
        userModel.birthDate?.let { given ->
            val birthDate = EventFieldRules.birthDate(given)
            if (birthDate == null) {
                // The value itself is not logged: it is the user's birth date, and this log is always on.
                SegmentifyLogger.printErrorLog("birthDate left out of the user event: expected dd.MM.yyyy or yyyy-MM-dd")
            }
            userModel.birthDate = birthDate
        }
        userModel.isRegistered?.let { given ->
            val isRegistered = EventFieldRules.booleanText(given)
            if (isRegistered == null) {
                SegmentifyLogger.printErrorLog("isRegistered left out of the user event: expected true or false, but was \"$given\"")
            }
            userModel.isRegistered = isRegistered
        }
    }

    fun sendAddOrRemoveBasket(basketModel: BasketModel) {
        if (!prepare(basketModel)) {
            return
        }
        send<Any>(basketModel) { sendAddOrRemoveBasket(basketModel, it) }
    }

    fun sendUserOperation(userModel: UserModel) {
        prepare(userModel)
        send<Any>(userModel) { sendUserOperation(userModel, it) }
    }

    fun sendUserTraits(userTraitsEventModel: UserTraitsEventModel) {
        send<Any>(userTraitsEventModel) { sendUserTraits(userTraitsEventModel, it) }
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
        send<Any>(
            model,
            onError = {
                if (identityPayload != null) {
                    CdpUserProfileStore.default.clearInFlightIdentify(identityPayload)
                }
            },
            onEmptyAnswer = delivered,
            onAnswer = { delivered() }
        ) { sendUserTraits(model, it) }
    }

    fun sendChangeUser(userChangeModel: UserChangeModel, segmentifyCallback: SegmentifyCallback<Boolean>) {
        send<Any>(
            userChangeModel,
            { segmentifyCallback.onError(it) },
            onEmptyAnswer = { segmentifyCallback.onDataLoaded(true) },
            onAnswer = { segmentifyCallback.onDataLoaded(true) }
        ) { sendChangeUser(userChangeModel, it) }
    }

    fun sendInteractionEvent(interactionModel: InteractionModel) {
        send<Any>(interactionModel) { sendInteractionEvent(interactionModel, it) }
    }

    fun sendBannerOperations(bannerOperationOperationsModel: BannerOperationsModel) {
        send<Any>(bannerOperationOperationsModel) { sendBannerOperations(bannerOperationOperationsModel, it) }
    }

    fun sendBannerGroupView(bannerGroupViewModel: BannerGroupViewModel) {
        send<Any>(
            bannerGroupViewModel,
            onAnswer = { response ->
                if (asksForBannerDetails(response)) {
                    SegmentifyManager.sendInternalBannerGroupEvent(bannerGroupViewModel)
                }
            }
        ) { sendBannerGroupView(bannerGroupViewModel, it) }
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

    fun sendInternalBannerGroup(bannerGroupViewModel: BannerGroupViewModel) {
        send<Any>(bannerGroupViewModel) { sendInternalBannerGroup(bannerGroupViewModel, it) }
    }

    private fun reformatResponse(eventResponseModel: EventResponseModel) : ArrayList<RecommendationModel> {
        return RecommendationResponseParser.parse(eventResponseModel) { instanceId, actionId ->
            val interactionModel = InteractionModel()
            interactionModel.eventName = Constant.interactionEventName
            interactionModel.type = "impression"
            interactionModel.instanceId = instanceId
            interactionModel.interactionId = actionId
            sendInteractionEvent(interactionModel)
        }
    }
}
