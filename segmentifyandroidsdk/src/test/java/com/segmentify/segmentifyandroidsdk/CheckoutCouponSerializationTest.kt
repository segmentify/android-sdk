package com.segmentify.segmentifyandroidsdk

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.segmentify.segmentifyandroidsdk.model.CheckoutModel
import com.segmentify.segmentifyandroidsdk.utils.CheckoutCoupon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CheckoutCouponSerializationTest {

    private val gson = Gson()

    private fun toJson(model: CheckoutModel): JsonObject =
        JsonParser.parseString(gson.toJson(model)).asJsonObject

    private fun purchase(): CheckoutModel = CheckoutModel().apply {
        checkoutStep = "PURCHASE"
        orderNo = "order-1"
        totalPrice = 120.5
    }

    @Test
    fun purchaseCarriesCoupon() {
        val json = toJson(purchase().apply { coupon = "SAVE10" })

        assertEquals("SAVE10", json.get("coupon").asString)
    }

    @Test
    fun purchaseWithoutCouponSendsNoCouponKey() {
        val json = toJson(purchase())

        assertFalse(json.has("coupon"))
    }

    @Test
    fun existingCheckoutFieldsSerializeAsBefore() {
        val json = toJson(purchase().apply { coupon = "SAVE10" })

        assertEquals("PURCHASE", json.get("step").asString)
        assertEquals("order-1", json.get("orderNo").asString)
        assertEquals(120.5, json.get("totalPrice").asDouble, 0.0)
        assertFalse(json.has("checkoutStep"))
    }

    @Test
    fun couponIsTrimmed() {
        assertEquals("SAVE10", CheckoutCoupon.normalize("  SAVE10 "))
    }

    @Test
    fun blankCouponBecomesNull() {
        assertNull(CheckoutCoupon.normalize(null))
        assertNull(CheckoutCoupon.normalize(""))
        assertNull(CheckoutCoupon.normalize("   "))
    }

    @Test
    fun blankCouponSendsNoCouponKey() {
        val json = toJson(purchase().apply { coupon = CheckoutCoupon.normalize(" ") })

        assertFalse(json.has("coupon"))
    }
}
