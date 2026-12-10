package com.segmentify.demo.account

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Who is signed in. The demo has no real accounts: whatever is typed is taken. */
data class Profile(val email: String, val fullName: String = "", val phone: String = "")

/** The channels a user can agree to be contacted on. All but e-mail need a phone number. */
enum class ConsentChannel(val title: String, val needsPhone: Boolean) {
    EMAIL("E-mail", false),
    SMS("SMS", true),
    WHATSAPP("WhatsApp", true),
    CALL("Phone call", true)
}

/**
 * What the account screens tell the SDK. Each function stands for the events
 * of one step of the account flow; the app's implementation sends both the
 * user events and the CDP events, because customers use either.
 */
interface AccountEvents {
    fun register(profile: Profile)
    fun signIn(profile: Profile)
    fun update(profile: Profile)
    fun signOut(profile: Profile)
    fun subscribe(channel: ConsentChannel, profile: Profile)
    fun unsubscribe(channel: ConsentChannel, profile: Profile)

    /** The user's consents as they stand now; a channel that was never set is not in [consents]. */
    fun traits(profile: Profile, consents: Map<ConsentChannel, Boolean>)
}

/**
 * The signed-in user and their consents, kept in memory like the basket.
 *
 * Functions that can be refused return the reason, for the screen to show,
 * or null when they went through. A refused call sends nothing.
 */
class Account(private val events: AccountEvents) {
    private val signedIn = MutableStateFlow<Profile?>(null)
    private val chosen = MutableStateFlow<Map<ConsentChannel, Boolean>>(emptyMap())

    val profile: StateFlow<Profile?> = signedIn

    /** Only the channels the user has set; the others were never asked. */
    val consents: StateFlow<Map<ConsentChannel, Boolean>> = chosen

    // Not written yet: the tests come first.

    fun register(email: String, fullName: String, phone: String): String? = null

    fun signIn(email: String): String? = null

    fun update(fullName: String, phone: String): String? = null

    fun signOut() {
    }

    fun problemWith(channel: ConsentChannel): String? = null

    fun setConsent(channel: ConsentChannel, on: Boolean): String? = null

    fun clear() {
    }

    companion object {
        const val NOT_SIGNED_IN = "Sign in first."
    }
}
