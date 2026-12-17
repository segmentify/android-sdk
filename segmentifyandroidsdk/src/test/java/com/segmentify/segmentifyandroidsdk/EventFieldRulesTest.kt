package com.segmentify.segmentifyandroidsdk

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.controller.EventController
import com.segmentify.segmentifyandroidsdk.controller.SdkFields
import com.segmentify.segmentifyandroidsdk.model.BasketModel
import com.segmentify.segmentifyandroidsdk.model.CheckoutModel
import com.segmentify.segmentifyandroidsdk.model.UserModel
import com.segmentify.segmentifyandroidsdk.utils.Constant
import com.segmentify.segmentifyandroidsdk.utils.EventFieldRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * SFY-29151: a basket step or birth date the backend cannot read makes it
 * reject the whole call, so the SDK only sends forms it accepts
 * (commons BasketOperationsStepValue; UserOperations.birthDate, dd.MM.yyyy).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventFieldRulesTest {

    private fun json(model: Any): JsonObject = Gson().toJsonTree(model) as JsonObject

    private val purchase = SdkFields(Constant.checkoutEventName, step = Constant.paymentPurchaseStep)

    // Basket step

    @Test
    fun theBackendsBasketStepsAreKept() {
        for (step in listOf("add", "remove", "clear")) {
            assertEquals(step, EventFieldRules.basketStep(step))
        }
    }

    @Test
    fun aBasketStepInAnotherCaseOrWithSpacesIsPutRight() {
        assertEquals("add", EventFieldRules.basketStep("ADD"))
        assertEquals("remove", EventFieldRules.basketStep(" Remove "))
    }

    @Test
    fun anythingElseIsNotABasketStep() {
        assertNull(EventFieldRules.basketStep("wishlist"))
        assertNull(EventFieldRules.basketStep(""))
        assertNull(EventFieldRules.basketStep(null))
    }

    @Test
    fun aBasketEventIsSentWithTheStepTheBackendKnows() {
        val basket = BasketModel()
        basket.step = "ADD"

        val event = EventController.basketEvent(basket)

        assertEquals("add", event?.body()?.get("step")?.asString)
        assertEquals("the app's model was changed", "ADD", basket.step)
    }

    @Test
    fun aCheckoutEventSendsTheTrimmedCouponAndLeavesTheModelAlone() {
        val checkout = CheckoutModel()
        checkout.coupon = "  SAVE10 "

        val event = EventController.checkoutEvent(checkout, purchase)

        assertEquals("SAVE10", event?.body()?.get("coupon")?.asString)
        assertEquals("the app's model was changed", "  SAVE10 ", checkout.coupon)
    }

    @Test
    fun aCheckoutEventWithABlankCouponSendsNoCouponKey() {
        val checkout = CheckoutModel()
        checkout.coupon = "   "

        val event = EventController.checkoutEvent(checkout, purchase)

        assertFalse(event?.body()?.has("coupon") ?: true)
    }

    @Test
    fun aCouponIsSentOnThePurchaseOnly() {
        val checkout = CheckoutModel()
        checkout.coupon = "SAVE10"

        for (step in listOf(Constant.viewBasketStep, Constant.customerInformationStep, Constant.paymentInformationStep)) {
            val event = EventController.checkoutEvent(checkout, SdkFields(Constant.checkoutEventName, step = step))
            assertFalse("coupon sent on $step", event?.body()?.has("coupon") ?: true)
        }
        assertEquals("the app's model was changed", "SAVE10", checkout.coupon)
    }

    @Test
    fun aBasketEventWithAnUnknownStepIsNotSent() {
        val basket = BasketModel()
        basket.step = "wishlist"

        assertNull("the backend would reject the whole call", EventController.basketEvent(basket))
    }

    // Birth date

    @Test
    fun aBirthDateInTheBackendsFormIsKept() {
        assertEquals("17.05.1990", EventFieldRules.birthDate("17.05.1990"))
        assertEquals("17.05.1990", EventFieldRules.birthDate(" 17.05.1990 "))
    }

    @Test
    fun anIsoBirthDateIsConverted() {
        assertEquals("17.05.1990", EventFieldRules.birthDate("1990-05-17"))
        assertEquals("29.02.2000", EventFieldRules.birthDate("2000-02-29"))
    }

    @Test
    fun whatIsNotADateIsNotABirthDate() {
        for (value in listOf("31.02.1990", "1990-02-31", "17/05/1990", "05.17.1990", "1990", "17.5.90", "yesterday", "", "01.01.0000", "0000-01-01")) {
            assertNull("accepted \"$value\"", EventFieldRules.birthDate(value))
        }
        assertNull(EventFieldRules.birthDate(null))
    }

    @Test
    fun aUserEventCarriesTheBirthDateInTheBackendsForm() {
        val user = UserModel()
        user.email = "user@example.com"
        user.birthDate = "1990-05-17"

        val body = EventController.userEvent(user)!!.body()

        assertEquals("17.05.1990", body.get("birthDate").asString)
        assertEquals("the app's model was changed", "1990-05-17", user.birthDate)
    }

    @Test
    fun anUnreadableBirthDateIsNotWrittenToTheLog() {
        val user = UserModel()
        user.birthDate = "17/05/1990"

        EventController.userEvent(user)

        val lines = ShadowLog.getLogs().map { it.msg }
        assertTrue("the app's developer is not told: $lines", lines.any { it.contains("birthDate") })
        assertFalse("a user's birth date is in the device log: $lines", lines.any { it.contains("17/05/1990") })
    }

    @Test
    fun aUserEventWithAnUnreadableBirthDateIsSentWithoutIt() {
        val user = UserModel()
        user.email = "user@example.com"
        user.birthDate = "17/05/1990"

        val body = EventController.userEvent(user)!!.body()
        assertFalse("the backend would reject the whole call: $body", body.has("birthDate"))
        assertEquals("user@example.com", body.get("email").asString)
    }

    // isRegistered (commons UserOperations.isRegistered is a Boolean; SFY-29442)

    @Test
    fun trueAndFalseAreKeptInTheFormTheBackendReads() {
        assertEquals("true", EventFieldRules.booleanText("true"))
        assertEquals("false", EventFieldRules.booleanText("false"))
        assertEquals("true", EventFieldRules.booleanText(" TRUE "))
        assertEquals("false", EventFieldRules.booleanText("False"))
    }

    @Test
    fun otherTextsAreNotAYesOrNo() {
        for (value in listOf("yes", "no", "1", "0", "registered", "")) {
            assertNull("accepted \"$value\"", EventFieldRules.booleanText(value))
        }
        assertNull(EventFieldRules.booleanText(null))
    }

    @Test
    fun aUserEventCarriesIsRegisteredInTheFormTheBackendReads() {
        val user = UserModel()
        user.email = "user@example.com"
        user.isRegistered = " TRUE "

        val body = EventController.userEvent(user)!!.body()

        assertEquals("true", body.get("isRegistered").asString)
        assertEquals("the app's model was changed", " TRUE ", user.isRegistered)
    }

    @Test
    fun aUserEventWithAnUnreadableIsRegisteredIsSentWithoutIt() {
        val user = UserModel()
        user.email = "user@example.com"
        user.isRegistered = "yes"

        val body = EventController.userEvent(user)!!.body()
        assertFalse("the backend would reject the whole call: $body", body.has("isRegistered"))
        assertEquals("user@example.com", body.get("email").asString)
    }
}
