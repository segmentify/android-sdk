package com.segmentify.segmentifyandroidsdk.controller

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.segmentify.segmentifyandroidsdk.model.ClickedBannerObject
import com.segmentify.segmentifyandroidsdk.model.SegmentifyObject
import java.util.UUID

/**
 * What an event held at the moment the app sent it, as the JSON that goes to
 * the backend.
 *
 * The app's models are mutable and apps reuse them. An event can leave later
 * than the call that sent it: it waits for the user id and session id on
 * first launch, and a failed request is sent again seconds later. Sending
 * this copy instead of the model means the event cannot change in between,
 * and the SDK never writes to the app's model.
 *
 * A snapshot never changes; [with] gives a new one.
 */
internal class EventSnapshot private constructor(private val json: JsonObject) {

    val userId: String? get() = text(USER_ID)
    val sessionId: String? get() = text(SESSION_ID)

    /** The text sent under [name]; null when it is absent or not a text. */
    fun text(name: String): String? {
        val value = json.get(name) as? JsonPrimitive ?: return null
        return if (value.isString) value.asString else null
    }

    /** A snapshot that sends [value] under [name], or leaves [name] out when [value] is null. */
    fun with(name: String, value: String?): EventSnapshot {
        val changed = json.deepCopy()
        if (value == null) {
            changed.remove(name)
        } else {
            changed.addProperty(name, value)
        }
        return EventSnapshot(changed)
    }

    /**
     * A snapshot that also says what the SDK decided about this event. Parts
     * the SDK did not decide stay as the app's model had them.
     */
    fun with(sdk: SdkFields?): EventSnapshot {
        if (sdk == null) {
            return this
        }
        val changed = json.deepCopy()
        changed.addProperty(NAME, sdk.name)
        sdk.step?.let { changed.addProperty(STEP, it) }
        sdk.type?.let { changed.addProperty(TYPE, it) }
        sdk.activeBanners?.let { changed.add(ACTIVE_BANNERS, gson.toJsonTree(it)) }
        return EventSnapshot(changed)
    }

    /**
     * This event under an [EVENT_ID] of its own (SFY-30719). The backend drops
     * a basket or checkout event whose id it has already seen, so every event
     * needs a new one, while the retries of one event have to keep theirs.
     */
    fun withNewEventId(): EventSnapshot = with(EVENT_ID, UUID.randomUUID().toString())

    /** The request body. A copy, so that nothing can change this snapshot through it. */
    fun body(): JsonObject = json.deepCopy()

    companion object {
        const val USER_ID = "userId"
        const val SESSION_ID = "sessionId"
        const val EVENT_ID = "eventId"
        const val NAME = "name"
        const val STEP = "step"
        const val TYPE = "type"
        const val ACTIVE_BANNERS = "activeBanners"

        // Same settings as the Gson that Retrofit's converter uses, so the JSON
        // is what the model itself would have been sent as.
        private val gson = Gson()

        /**
         * Reads [event] as [type], the type its request was declared with.
         * Throws what Gson throws for a model it cannot write, for example a
         * price that is not a number (NaN).
         */
        fun <E : SegmentifyObject> of(event: E, type: Class<E>): EventSnapshot {
            return EventSnapshot(gson.toJsonTree(event, type).asJsonObject)
        }
    }
}

/**
 * What the SDK itself decides about an event, as opposed to what the app put
 * into its model: the event's [name], for some events its [step] or [type],
 * and the banners the user clicked before it.
 */
internal class SdkFields(
    val name: String,
    val step: String? = null,
    val type: String? = null,
    val activeBanners: List<ClickedBannerObject>? = null
)
