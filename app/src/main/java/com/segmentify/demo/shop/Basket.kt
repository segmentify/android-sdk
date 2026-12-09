package com.segmentify.demo.shop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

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
    fun add(product: Product) = state.update { lines ->
        if (lines.any { it.product.id == product.id }) {
            lines.map { if (it.product.id == product.id) it.copy(quantity = it.quantity + 1) else it }
        } else {
            lines + BasketLine(product, 1)
        }
    }

    /** Takes the whole line out and returns it; null when the product is not in the basket. */
    fun remove(productId: String): BasketLine? {
        val line = state.value.firstOrNull { it.product.id == productId } ?: return null
        state.update { lines -> lines.filterNot { it.product.id == productId } }
        return line
    }

    fun clear() = state.update { emptyList() }
}
