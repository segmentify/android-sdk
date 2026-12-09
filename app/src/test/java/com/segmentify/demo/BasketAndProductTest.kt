package com.segmentify.demo

import com.segmentify.demo.shop.Basket
import com.segmentify.demo.shop.formatPrice
import com.segmentify.demo.shop.rows
import com.segmentify.demo.shop.toProduct
import com.segmentify.segmentifyandroidsdk.model.ProductRecommendationModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BasketAndProductTest {
    private val basket = Basket()

    // The basket

    @Test
    fun addingAProductTwiceMakesOneLineOfTwo() {
        basket.add(shirt)
        basket.add(shirt)
        basket.add(mug)

        assertEquals(listOf("shirt-1" to 2, "mug-1" to 1), basket.lines.value.map { it.product.id to it.quantity })
        assertEquals(3, basket.count)
        assertEquals(122.0, basket.total, 0.001)
    }

    @Test
    fun removingTakesTheWholeLineAndReturnsIt() {
        basket.add(shirt)
        basket.add(shirt)

        val line = basket.remove(shirt.id)

        assertEquals(2, line?.quantity)
        assertTrue(basket.lines.value.isEmpty())
        assertNull(basket.remove(shirt.id))
    }

    // Products from recommendations

    private fun recommended(id: String?, name: String? = "Linen Shirt", price: Double? = 49.0): ProductRecommendationModel {
        val product = ProductRecommendationModel()
        product.productId = id
        product.name = name
        product.price = price
        product.image = "https://img.test/$id.webp"
        product.url = "https://shop.test/$id"
        product.categories = arrayListOf("Clothing", "Clothing > Shirts")
        return product
    }

    private fun recommendation(title: String?, instanceId: String?, vararg products: ProductRecommendationModel): RecommendationModel {
        val recommendation = RecommendationModel()
        recommendation.notificationTitle = title
        recommendation.instanceId = instanceId
        recommendation.actionId = "act"
        recommendation.products = arrayListOf(*products)
        return recommendation
    }

    @Test
    fun aRecommendedProductBecomesAShopProduct() {
        val product = recommended("shirt-1").toProduct()!!

        assertEquals("shirt-1", product.id)
        assertEquals("Linen Shirt", product.name)
        assertEquals("$49.00", product.priceText)
        assertEquals("https://img.test/shirt-1.webp", product.image)
        assertEquals(listOf("Clothing", "Clothing > Shirts"), product.categories)
    }

    @Test
    fun aRecommendedProductWithoutAnIdIsLeftOut() {
        assertNull(recommended(null).toProduct())
        assertNull(recommended(" ").toProduct())
    }

    @Test
    fun aProductWithoutANameIsShownByItsId() {
        assertEquals("shirt-1", recommended("shirt-1", name = null).toProduct()?.name)
    }

    @Test
    fun everyRecommendationWithProductsBecomesARow() {
        val result = rows(
            listOf(
                recommendation("Popular right now", "inst-1", recommended("shirt-1"), recommended(null)),
                recommendation("Empty campaign", "inst-2"),
                recommendation(null, "", recommended("mug-1"))
            )
        )

        assertEquals(listOf("Popular right now", "Recommended"), result.map { it.title })
        assertEquals(listOf("shirt-1"), result[0].products.map { it.id })
        assertEquals("inst-1", result[0].instanceId)
        assertNull("an empty campaign id is no campaign id", result[1].instanceId)
    }

    @Test
    fun pricesAreShownInTheAccountsCurrency() {
        assertEquals("$1299.50", formatPrice(1299.5))
        assertEquals("$24.00", formatPrice(24.0))
    }
}
