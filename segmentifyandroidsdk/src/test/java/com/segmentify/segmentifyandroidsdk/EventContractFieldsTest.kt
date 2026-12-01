package com.segmentify.segmentifyandroidsdk

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.segmentify.segmentifyandroidsdk.model.CheckoutModel
import com.segmentify.segmentifyandroidsdk.model.UserModel
import com.segmentify.segmentifyandroidsdk.utils.Constant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** SFY-29151: values and names the backend (commons) accepts, see docs/contract.md. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventContractFieldsTest {

    /** commons CheckoutStepValue. Any other value makes gandalf reject the whole call. */
    private val checkoutSteps = setOf("view-basket", "customer-info", "payment-info", "purchase", "offline-purchase")

    private fun json(model: Any): JsonObject = Gson().toJsonTree(model) as JsonObject

    @Test
    fun everyCheckoutStepTheSdkSendsIsOneTheBackendKnows() {
        val sent = listOf(
            Constant.viewBasketStep,
            Constant.customerInformationStep,
            Constant.paymentInformationStep,
            Constant.paymentPurchaseStep
        )

        assertTrue("unknown to the backend: ${sent - checkoutSteps}", checkoutSteps.containsAll(sent))
    }

    @Test
    fun theCustomerInformationCheckoutIsSentAsCustomerInfo() {
        val checkout = CheckoutModel()
        checkout.checkoutStep = Constant.customerInformationStep

        assertEquals("customer-info", json(checkout).get("step").asString)
    }

    @Test
    fun thePhoneNumberIsSentAsPhone() {
        val user = UserModel()
        user.mobilePhone = "+905550000000"

        val body = json(user)

        assertEquals("+905550000000", body.get("phone")?.asString)
        assertFalse("sent under a name the backend does not read", body.has("mobilePhone"))
    }
}
