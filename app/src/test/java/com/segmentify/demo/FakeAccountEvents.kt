package com.segmentify.demo

import com.segmentify.demo.account.AccountEvents
import com.segmentify.demo.account.ConsentChannel
import com.segmentify.demo.account.Profile

/** Writes down what the account screens would send, by the names the backend receives. */
class FakeAccountEvents : AccountEvents {
    val sent = mutableListOf<String>()

    private fun who(profile: Profile) = listOf(profile.email, profile.fullName, profile.phone).filter { it.isNotEmpty() }.joinToString(" | ")

    override fun register(profile: Profile) {
        sent += "USER_OPERATIONS signup ${who(profile)}"
        sent += "USER_REGISTER ${who(profile)}"
    }

    override fun signIn(profile: Profile) {
        sent += "USER_OPERATIONS signin ${who(profile)}"
        sent += "USER_LOGIN ${who(profile)}"
        sent += "USER_IDENTITY ${who(profile)}"
    }

    override fun update(profile: Profile) {
        sent += "USER_OPERATIONS update ${who(profile)}"
    }

    override fun signOut(profile: Profile) {
        sent += "USER_OPERATIONS signout ${who(profile)}"
        sent += "USER_LOGOUT ${who(profile)}"
    }

    override fun subscribe(channel: ConsentChannel, profile: Profile) {
        sent += "USER_SUBSCRIBE ${channel.name} ${if (channel.needsPhone) profile.phone else profile.email}"
    }

    override fun unsubscribe(channel: ConsentChannel, profile: Profile) {
        sent += "USER_UNSUBSCRIBE ${channel.name} ${if (channel.needsPhone) profile.phone else profile.email}"
    }

    override fun traits(profile: Profile, consents: Map<ConsentChannel, Boolean>) {
        sent += "USER_TRAITS " + consents.entries.sortedBy { it.key }.joinToString(",") { "${it.key.name}=${if (it.value) "on" else "off"}" }
    }
}
