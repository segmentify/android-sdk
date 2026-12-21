package com.segmentify.demo.push

import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the user lets the app show notifications. */
enum class PushPermission { NOT_ASKED, GRANTED, DENIED }

/** What a link in a notification asks the app to open. */
sealed interface LinkTarget {
    data class Product(val id: String) : LinkTarget
    data class Category(val name: String) : LinkTarget
}

/**
 * The demo's own links: `velamarket://product/<id>` and
 * `velamarket://category/<name>`. Null for anything else: what a panel user
 * types as a campaign's link is free text, and the app cannot guess a screen
 * from a web address.
 */
fun linkTarget(link: String?): LinkTarget? {
    val rest = link?.trim()?.takeIf { it.startsWith(LINK_SCHEME, ignoreCase = true) }?.substring(LINK_SCHEME.length) ?: return null
    val kind = rest.substringBefore('/').lowercase()
    val value = rest.substringAfter('/', "").substringBefore('?').trim('/').replace("%20", " ").trim()
    if (value.isEmpty()) {
        return null
    }
    return when (kind) {
        "product" -> LinkTarget.Product(value)
        "category" -> LinkTarget.Category(value)
        else -> null
    }
}

const val LINK_SCHEME = "velamarket://"

/**
 * What the push screen tells the SDK. Each function stands for one step of the
 * push flow of the shared screen list.
 */
interface PushEvents {
    /** The push subscription: this device's [token] for the current user. */
    fun register(token: String)

    /** A notification arrived (notification view). */
    fun received(payload: SegmentifyPushPayload)

    /** A notification, or its button [actionId], was tapped (notification click and the campaign's click). */
    fun clicked(payload: SegmentifyPushPayload, actionId: String?)
}

/**
 * The push flow: permission, the device's token, the subscription, and what
 * arrives and is tapped. Kept in memory; the app tells it what the system says.
 *
 * [knowsProduct] says whether the shop has loaded a product: the SDK cannot
 * look one up by its id, so a link to a product the app has not seen cannot
 * be opened.
 */
class Push(private val events: PushEvents, private val knowsProduct: (String) -> Boolean = { false }) {
    private val allowed = MutableStateFlow(PushPermission.NOT_ASKED)
    private val deviceToken = MutableStateFlow<String?>(null)
    private val sentToken = MutableStateFlow<String?>(null)
    private val lastReceived = MutableStateFlow<SegmentifyPushPayload?>(null)
    private val toOpen = MutableStateFlow<LinkTarget?>(null)
    private val linkNote = MutableStateFlow<String?>(null)

    val permission: StateFlow<PushPermission> = allowed
    val token: StateFlow<String?> = deviceToken

    /** The token the subscription was last sent with; null until it has been sent. */
    val registeredToken: StateFlow<String?> = sentToken

    /** The last notification that arrived or was tapped. */
    val last: StateFlow<SegmentifyPushPayload?> = lastReceived

    /** A screen a tapped link asks for; the app opens it and calls [opened]. */
    val open: StateFlow<LinkTarget?> = toOpen

    /** Why the last link was not opened, for the push screen to show. */
    val note: StateFlow<String?> = linkNote

    fun permissionIs(granted: Boolean) {
        allowed.value = if (granted) PushPermission.GRANTED else PushPermission.DENIED
        registerIfReady()
    }

    fun tokenIs(token: String) {
        if (token.isBlank()) {
            return
        }
        deviceToken.value = token
        registerIfReady()
    }

    /** Sends the subscription once per token, and only with permission: without it nothing can be shown. */
    private fun registerIfReady() {
        val token = deviceToken.value ?: return
        if (allowed.value == PushPermission.GRANTED && sentToken.value != token) {
            sentToken.value = token
            events.register(token)
        }
    }

    /** Sends the subscription again, for a tester who changed the user. Refused without permission or a token. */
    fun registerAgain(): String? {
        if (allowed.value != PushPermission.GRANTED) {
            return "Allow notifications first."
        }
        val token = deviceToken.value ?: return "The device has no token yet."
        sentToken.value = token
        events.register(token)
        return null
    }

    fun received(payload: SegmentifyPushPayload) {
        lastReceived.value = payload
        events.received(payload)
    }

    /** A notification was tapped, on the button [actionId] if any; its link is opened when the app can. */
    fun tapped(payload: SegmentifyPushPayload, actionId: String? = null) {
        lastReceived.value = payload
        events.clicked(payload, actionId)
        val button = payload.buttons.firstOrNull { it.actionId == actionId }
        follow(if (button != null) button.targetUrl else payload.targetUrl)
    }

    /** Opens [link] as a tapped notification would, without sending anything: the screen's test link. */
    fun follow(link: String?) {
        toOpen.value = null
        if (link.isNullOrBlank()) {
            linkNote.value = null
            return
        }
        val target = linkTarget(link)
        linkNote.value = when {
            target == null -> "Not a link this app can open: $link. It opens ${LINK_SCHEME}product/<id> and ${LINK_SCHEME}category/<name>."
            target is LinkTarget.Product && !knowsProduct(target.id) ->
                "The link names product ${target.id}, which the app has not loaded. The SDK cannot look a product up by its id."
            else -> null
        }
        if (linkNote.value == null) {
            toOpen.value = target
        }
    }

    /** The app opened what [open] asked for. */
    fun opened() {
        toOpen.value = null
    }

    /** Start over: the next subscription is for the new user. The permission and the token belong to the device and stay. */
    fun clear() {
        sentToken.value = null
        lastReceived.value = null
        toOpen.value = null
        linkNote.value = null
    }
}
