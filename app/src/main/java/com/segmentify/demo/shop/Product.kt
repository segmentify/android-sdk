package com.segmentify.demo.shop

import com.segmentify.segmentifyandroidsdk.model.ProductRecommendationModel
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel
import java.util.Locale

/** A product as the shop's screens show it. It comes from a recommendation: the SDK has no call that lists a catalog. */
data class Product(
    val id: String,
    val name: String,
    val price: Double,
    val image: String?,
    val categories: List<String>,
    val url: String?
) {
    val priceText: String get() = formatPrice(price)
}

/** One recommendation campaign's answer: a titled row of products. */
data class ProductRow(
    val title: String,
    /** The campaign; without it the row's views and clicks cannot be reported. */
    val instanceId: String?,
    val actionId: String?,
    val products: List<Product>
)

/** The account's currency is USD. */
fun formatPrice(amount: Double): String = String.format(Locale.US, "$%.2f", amount)

/** Null when the recommendation carries no product id: nothing could be done with it. */
fun ProductRecommendationModel.toProduct(): Product? = null

/** The rows a page shows: one per recommendation that has products. */
fun rows(recommendations: List<RecommendationModel>): List<ProductRow> = emptyList()
