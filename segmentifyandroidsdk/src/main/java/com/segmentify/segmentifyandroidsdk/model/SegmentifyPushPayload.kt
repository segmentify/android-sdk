package com.segmentify.segmentifyandroidsdk.model

import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.JsonParser

data class SegmentifyPushAction(
    val action: String,
    val title: String = "",
    val icon: String? = null,
    val redirectUrl: String? = null,
    val deeplink: String? = null
)

/**
 * A button of a push, as the app shows it (SFY-24754).
 *
 * @property actionId `action0` for the first button of the push, `action1` for
 * the second. Pass it to `SegmentifyManager.handlePushClicked(payload, actionId)`.
 * @property title the button's text from the panel.
 * @property targetUrl where the button leads: its deeplink, else its tracked
 * link (`actionUrls`), else its redirect URL.
 */
data class SegmentifyPushButton(
    val actionId: String,
    val title: String,
    val targetUrl: String?
)

data class SegmentifyPushPayload(
    val sgmVersion: String? = null,
    val title: String = "",
    val message: String = "",
    val image: String? = null,
    val icon: String? = null,
    val redirectUrl: String? = null,
    val deeplink: String? = null,
    val tag: String? = null,
    val instanceId: String? = null,
    val apiKey: String? = null,
    val dataCenterUrl: String? = null,
    val userId: String? = null,
    val actions: List<SegmentifyPushAction> = emptyList(),
    val actionUrls: List<String> = emptyList()
) {

    val isV2: Boolean
        get() = sgmVersion != null

    val targetUrl: String?
        get() = deeplink ?: redirectUrl

    /**
     * The buttons to show, at most two, in the order the push sent them.
     * `actions[n]` and `actionUrls[n]` belong to the same button (the backend
     * builds both lists from the same complete buttons), so a button's id is
     * its position, `action0` or `action1`, as the iOS categories number them.
     * A button without a title is left out; the other keeps its id. An item of
     * `actions` without an `action` name keeps its position too (see `from`).
     */
    val buttons: List<SegmentifyPushButton>
        get() = actions.take(ACTION_IDS.size).mapIndexedNotNull { index, action ->
            if (action.title.isBlank()) return@mapIndexedNotNull null
            val trackedUrl = actionUrls.getOrNull(index)?.takeIf { it.isNotBlank() }
            SegmentifyPushButton(ACTION_IDS[index], action.title, action.deeplink ?: trackedUrl ?: action.redirectUrl)
        }

    companion object {

        /** The button ids, by position: also the iOS category action identifiers. */
        @JvmField
        val ACTION_IDS: List<String> = listOf("action0", "action1")

        @JvmStatic
        fun from(data: Map<String, String?>): SegmentifyPushPayload {
            fun value(key: String): String? = data[key]?.takeIf { it.isNotBlank() }

            return SegmentifyPushPayload(
                sgmVersion = value("sgmVersion"),
                title = value("title") ?: "",
                message = value("message") ?: "",
                image = value("image"),
                icon = value("icon"),
                redirectUrl = value("redirectUrl"),
                deeplink = value("deeplink"),
                tag = value("tag"),
                instanceId = value("instanceId"),
                apiKey = value("apiKey"),
                dataCenterUrl = value("dataCenterUrl"),
                userId = value("userId"),
                actions = parseArray(value("actions")).mapIndexedNotNull { index, item -> toAction(item, index) },
                actionUrls = parseArray(value("actionUrls")).map { toUrl(it) ?: "" }
            )
        }

        private fun parseArray(json: String?): List<JsonElement> {
            if (json == null) return emptyList()
            val array = try {
                JsonParser.parseString(json)
            } catch (e: JsonParseException) {
                return emptyList()
            }
            if (!array.isJsonArray) return emptyList()
            return array.asJsonArray.toList()
        }

        /** An entry that is not a URL stays as "", so every link keeps its button's position. */
        private fun toUrl(element: JsonElement): String? {
            if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) return null
            return element.asString.takeIf { it.isNotBlank() }
        }

        /**
         * An item without an `action` name is kept and named by its position
         * (`action0`, `action1`, …): the backend does not require the name, and
         * dropping the item would put the next button on its tracked link
         * (`actionUrls[n]`).
         */
        private fun toAction(element: JsonElement, index: Int): SegmentifyPushAction? {
            if (!element.isJsonObject) return null
            val item = element.asJsonObject
            fun value(key: String): String? =
                item.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }

            val action = value("action") ?: "action$index"
            return SegmentifyPushAction(
                action = action,
                title = value("title") ?: "",
                icon = value("icon"),
                redirectUrl = value("redirectUrl"),
                deeplink = value("deeplink")
            )
        }
    }
}
