package com.segmentify.demo

import com.segmentify.demo.account.Account
import com.segmentify.demo.account.ConsentChannel
import com.segmentify.demo.account.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The account flow of the shared screen list: which events each step sends. */
class AccountTest {
    private val events = FakeAccountEvents()
    private val account = Account(events)

    private fun signedIn(phone: String = "") {
        assertNull(account.register("ada@example.com", "Ada", phone))
        events.sent.clear()
    }

    @Test
    fun registeringSendsTheUserEventAndTheCdpEventAndSignsIn() {
        val problem = account.register(" ada@example.com ", "Ada Lovelace", "+15550100")

        assertNull(problem)
        assertEquals(
            listOf(
                "USER_OPERATIONS signup ada@example.com | Ada Lovelace | +15550100",
                "USER_REGISTER ada@example.com | Ada Lovelace | +15550100"
            ),
            events.sent
        )
        assertEquals(Profile("ada@example.com", "Ada Lovelace", "+15550100"), account.profile.value)
    }

    @Test
    fun registeringWithoutAnEmailAddressSendsNothingAndSaysWhy() {
        for (email in listOf("", "ada", "@example.com", "ada@")) {
            assertEquals("for '$email'", "Enter an e-mail address.", account.register(email, "Ada", ""))
        }

        assertEquals(emptyList<String>(), events.sent)
        assertNull(account.profile.value)
    }

    @Test
    fun signingInSendsTheUserEventTheCdpLoginAndTheIdentity() {
        assertNull(account.signIn("ada@example.com"))

        assertEquals(
            listOf("USER_OPERATIONS signin ada@example.com", "USER_LOGIN ada@example.com", "USER_IDENTITY ada@example.com"),
            events.sent
        )
        assertEquals(Profile("ada@example.com"), account.profile.value)
    }

    @Test
    fun signingInWithoutAnEmailAddressSendsNothing() {
        assertEquals("Enter an e-mail address.", account.signIn("ada"))

        assertEquals(emptyList<String>(), events.sent)
        assertNull(account.profile.value)
    }

    @Test
    fun editingTheProfileSendsAnUpdateWithTheNewValuesAndKeepsTheEmail() {
        signedIn()

        assertNull(account.update("Ada King", "+15550199"))

        assertEquals(listOf("USER_OPERATIONS update ada@example.com | Ada King | +15550199"), events.sent)
        assertEquals(Profile("ada@example.com", "Ada King", "+15550199"), account.profile.value)
    }

    @Test
    fun savingAProfileThatDidNotChangeSendsNothing() {
        signedIn()

        assertNull(account.update(" Ada ", ""))

        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun editingTheProfileWhenNobodyIsSignedInIsRefused() {
        assertEquals("Sign in first.", account.update("Ada", ""))

        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun signingOutSendsTheUserEventAndTheCdpLogoutAndForgetsTheUser() {
        signedIn()
        account.setConsent(ConsentChannel.EMAIL, true)
        events.sent.clear()

        account.signOut()

        assertEquals(listOf("USER_OPERATIONS signout ada@example.com | Ada", "USER_LOGOUT ada@example.com | Ada"), events.sent)
        assertNull(account.profile.value)
        assertEquals(emptyMap<ConsentChannel, Boolean>(), account.consents.value)
    }

    @Test
    fun signingOutWhenNobodyIsSignedInSendsNothing() {
        account.signOut()

        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun givingAConsentSubscribesAndSendsTheConsentsAsTraits() {
        signedIn()

        assertNull(account.setConsent(ConsentChannel.EMAIL, true))

        assertEquals(listOf("USER_SUBSCRIBE EMAIL ada@example.com", "USER_TRAITS EMAIL=on"), events.sent)
        assertEquals(mapOf(ConsentChannel.EMAIL to true), account.consents.value)
    }

    @Test
    fun takingAConsentBackUnsubscribes() {
        signedIn(phone = "+15550100")
        account.setConsent(ConsentChannel.EMAIL, true)
        account.setConsent(ConsentChannel.SMS, true)
        events.sent.clear()

        assertNull(account.setConsent(ConsentChannel.SMS, false))

        assertEquals(listOf("USER_UNSUBSCRIBE SMS +15550100", "USER_TRAITS EMAIL=on,SMS=off"), events.sent)
    }

    @Test
    fun aPhoneChannelIsSubscribedWithThePhoneNumber() {
        signedIn(phone = "+15550100")

        for (channel in listOf(ConsentChannel.SMS, ConsentChannel.WHATSAPP, ConsentChannel.CALL)) {
            assertNull(account.setConsent(channel, true))
        }

        assertEquals(
            listOf("USER_SUBSCRIBE SMS +15550100", "USER_SUBSCRIBE WHATSAPP +15550100", "USER_SUBSCRIBE CALL +15550100"),
            events.sent.filter { it.startsWith("USER_SUBSCRIBE") }
        )
    }

    @Test
    fun aPhoneChannelWithoutAPhoneNumberIsRefused() {
        signedIn()

        assertEquals("Add a phone number to your profile first.", account.setConsent(ConsentChannel.SMS, true))
        assertNotNull(account.problemWith(ConsentChannel.WHATSAPP))
        assertNull(account.problemWith(ConsentChannel.EMAIL))

        assertEquals(emptyList<String>(), events.sent)
        assertEquals(emptyMap<ConsentChannel, Boolean>(), account.consents.value)
    }

    @Test
    fun aConsentThatDoesNotChangeSendsNothing() {
        signedIn()

        // Never asked and off are the same to the user: turning off what was never on is not news.
        assertNull(account.setConsent(ConsentChannel.EMAIL, false))
        account.setConsent(ConsentChannel.EMAIL, true)
        events.sent.clear()
        assertNull(account.setConsent(ConsentChannel.EMAIL, true))

        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun aConsentWhenNobodyIsSignedInIsRefused() {
        assertEquals("Sign in first.", account.setConsent(ConsentChannel.EMAIL, true))

        assertEquals(emptyList<String>(), events.sent)
    }

    @Test
    fun aNewPhoneNumberTurnsOffWhatWasAgreedForTheOldOne() {
        signedIn(phone = "+15550100")
        account.setConsent(ConsentChannel.EMAIL, true)
        account.setConsent(ConsentChannel.SMS, true)
        events.sent.clear()

        assertNull(account.update("Ada", "+15550199"))

        // Unsubscribed with the old number, before the update tells the backend the new one.
        assertEquals(
            listOf(
                "USER_UNSUBSCRIBE SMS +15550100",
                "USER_TRAITS EMAIL=on,SMS=off",
                "USER_OPERATIONS update ada@example.com | Ada | +15550199"
            ),
            events.sent
        )
        assertEquals(mapOf(ConsentChannel.EMAIL to true, ConsentChannel.SMS to false), account.consents.value)
    }

    @Test
    fun signingInAsSomeoneElseStartsWithoutTheFirstUsersConsents() {
        signedIn()
        account.setConsent(ConsentChannel.EMAIL, true)

        account.signIn("grace@example.com")

        assertEquals(emptyMap<ConsentChannel, Boolean>(), account.consents.value)
    }

    @Test
    fun startingOverForgetsTheUserWithoutSendingAnything() {
        signedIn()

        account.clear()

        assertNull(account.profile.value)
        assertEquals(emptyList<String>(), events.sent)
    }
}
