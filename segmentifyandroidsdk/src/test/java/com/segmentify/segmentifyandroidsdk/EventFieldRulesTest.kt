package com.segmentify.segmentifyandroidsdk

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.controller.EventController
import com.segmentify.segmentifyandroidsdk.model.BasketModel
import com.segmentify.segmentifyandroidsdk.model.UserModel
import com.segmentify.segmentifyandroidsdk.utils.EventFieldRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SFY-29151: a basket step or birth date the backend cannot read makes it
 * reject the whole call, so the SDK only sends forms it accepts
 * (commons BasketOperationsStepValue; UserOperations.birthDate, dd.MM.yyyy).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventFieldRulesTest {

    private fun json(model: Any): JsonObject = Gson().toJsonTree(model) as JsonObject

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

        assertTrue(EventController.prepare(basket))

        assertEquals("add", json(basket).get("step").asString)
    }

    @Test
    fun aBasketEventWithAnUnknownStepIsNotSent() {
        val basket = BasketModel()
        basket.step = "wishlist"

        assertFalse("the backend would reject the whole call", EventController.prepare(basket))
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
        for (value in listOf("31.02.1990", "1990-02-31", "17/05/1990", "05.17.1990", "1990", "17.5.90", "yesterday", "")) {
            assertNull("accepted \"$value\"", EventFieldRules.birthDate(value))
        }
        assertNull(EventFieldRules.birthDate(null))
    }

    @Test
    fun aUserEventCarriesTheBirthDateInTheBackendsForm() {
        val user = UserModel()
        user.email = "user@example.com"
        user.birthDate = "1990-05-17"

        EventController.prepare(user)

        assertEquals("17.05.1990", json(user).get("birthDate").asString)
    }

    @Test
    fun aUserEventWithAnUnreadableBirthDateIsSentWithoutIt() {
        val user = UserModel()
        user.email = "user@example.com"
        user.birthDate = "17/05/1990"

        EventController.prepare(user)

        val body = json(user)
        assertFalse("the backend would reject the whole call: $body", body.has("birthDate"))
        assertEquals("user@example.com", body.get("email").asString)
    }
}
