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

    fun register(email: String, fullName: String, phone: String): String? {
        val profile = Profile(email.trim(), fullName.trim(), phone.trim())
        problemWith(profile.email)?.let { return it }
        signedIn.value = profile
        chosen.value = emptyMap()
        events.register(profile)
        return null
    }

    fun signIn(email: String): String? {
        val profile = Profile(email.trim())
        problemWith(profile.email)?.let { return it }
        signedIn.value = profile
        chosen.value = emptyMap()
        events.signIn(profile)
        return null
    }

    /**
     * Changes the name and phone number; the e-mail is what the user is known
     * by and stays. A consent given for the old phone number does not carry
     * over to a new one: those channels are turned off first.
     */
    fun update(fullName: String, phone: String): String? {
        val before = signedIn.value ?: return NOT_SIGNED_IN
        val after = before.copy(fullName = fullName.trim(), phone = phone.trim())
        if (after == before) {
            return null
        }
        if (after.phone != before.phone) {
            val given = chosen.value.filter { it.key.needsPhone && it.value }.keys
            if (given.isNotEmpty()) {
                chosen.value = chosen.value + given.associateWith { false }
                given.forEach { events.unsubscribe(it, before) }
                events.traits(before, chosen.value)
            }
        }
        signedIn.value = after
        events.update(after)
        return null
    }

    fun signOut() {
        val profile = signedIn.value ?: return
        signedIn.value = null
        chosen.value = emptyMap()
        events.signOut(profile)
    }

    /** Why [channel] cannot be switched now, or null when it can. */
    fun problemWith(channel: ConsentChannel): String? {
        val profile = signedIn.value ?: return NOT_SIGNED_IN
        return if (channel.needsPhone && profile.phone.isEmpty()) "Add a phone number to your profile first." else null
    }

    fun setConsent(channel: ConsentChannel, on: Boolean): String? {
        problemWith(channel)?.let { return it }
        val profile = signedIn.value ?: return NOT_SIGNED_IN
        // Never set and off are the same to the user, but only a change from on tells the backend something new.
        if ((chosen.value[channel] ?: false) == on) {
            return null
        }
        chosen.value = chosen.value + (channel to on)
        if (on) events.subscribe(channel, profile) else events.unsubscribe(channel, profile)
        events.traits(profile, chosen.value)
        return null
    }

    /** Forgets the user without telling the SDK: for "start over", which resets the SDK's own identity. */
    fun clear() {
        signedIn.value = null
        chosen.value = emptyMap()
    }

    private fun problemWith(email: String): String? =
        if (email.contains('@') && !email.startsWith('@') && !email.endsWith('@')) null else "Enter an e-mail address."

    companion object {
        const val NOT_SIGNED_IN = "Sign in first."
    }
}
