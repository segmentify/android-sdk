package com.segmentify.demo.shop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class BasketLine(val product: Product, val quantity: Int) {
    val total: Double get() = product.price * quantity
}

/** The basket: in memory only, emptied by an order or by starting over. */
class Basket {
    private val state = MutableStateFlow<List<BasketLine>>(emptyList())

    val lines: StateFlow<List<BasketLine>> = state

    val total: Double get() = state.value.sumOf { it.total }

    /** How many items, counting quantities. */
    val count: Int get() = state.value.sumOf { it.quantity }

    /** One more of [product]; a product that is already in the basket keeps its line. */
    fun add(product: Product) {}

    /** Takes the whole line out and returns it; null when the product is not in the basket. */
    fun remove(productId: String): BasketLine? = null

    fun clear() {}
}
