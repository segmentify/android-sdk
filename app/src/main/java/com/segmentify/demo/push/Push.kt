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
fun linkTarget(link: String?): LinkTarget? = null // Not written yet: the tests come first.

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

    // Not written yet: the tests come first.

    fun permissionIs(granted: Boolean) {
    }

    fun tokenIs(token: String) {
    }

    fun registerAgain(): String? = null

    fun received(payload: SegmentifyPushPayload) {
    }

    fun tapped(payload: SegmentifyPushPayload, actionId: String? = null) {
    }

    fun follow(link: String?) {
    }

    fun opened() {
    }

    fun clear() {
    }
}
