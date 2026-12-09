package com.segmentify.demo

import com.segmentify.demo.shop.BasketLine
import com.segmentify.demo.shop.Product
import com.segmentify.demo.shop.ProductRow
import com.segmentify.demo.shop.ShopEvents
import com.segmentify.demo.shop.formatPrice

/**
 * Writes down what the shop would send, in the words of the shared screen
 * list, and answers every page with [rowsFor] that page.
 */
class FakeShopEvents(private val rowsFor: (page: String) -> List<ProductRow> = { emptyList() }) : ShopEvents {
    val sent = mutableListOf<String>()

    private fun basket(lines: List<BasketLine>, total: Double) =
        lines.joinToString(",") { "${it.product.id}x${it.quantity}" } + " " + formatPrice(total)

    override fun pageView(category: String, subCategory: String?, onRows: (List<ProductRow>) -> Unit) {
        sent += listOfNotNull("PAGE_VIEW", category, subCategory).joinToString(" ")
        onRows(rowsFor(listOfNotNull(category, subCategory).joinToString(" ")))
    }

    override fun productView(product: Product, onRows: (List<ProductRow>) -> Unit) {
        sent += "PRODUCT_VIEW ${product.id}"
        onRows(rowsFor("Product Page"))
    }

    override fun impression(row: ProductRow) {
        sent += "INTERACTION impression ${row.instanceId}"
    }

    override fun widgetView(row: ProductRow) {
        sent += "INTERACTION widget-view ${row.instanceId}"
    }

    override fun click(row: ProductRow, product: Product) {
        sent += "INTERACTION click ${row.instanceId} ${product.id}"
    }

    override fun basketAdd(product: Product, quantity: Int) {
        sent += "BASKET_OPERATIONS add ${product.id}x$quantity"
    }

    override fun basketRemove(product: Product, quantity: Int) {
        sent += "BASKET_OPERATIONS remove ${product.id}x$quantity"
    }

    override fun viewBasket(lines: List<BasketLine>, total: Double) {
        sent += "CHECKOUT view-basket ${basket(lines, total)}"
    }

    override fun customerInformation(lines: List<BasketLine>, total: Double) {
        sent += "CHECKOUT customer-info ${basket(lines, total)}"
    }

    override fun paymentInformation(lines: List<BasketLine>, total: Double) {
        sent += "CHECKOUT payment-info ${basket(lines, total)}"
    }

    override fun purchase(lines: List<BasketLine>, total: Double, orderNo: String, onRows: (List<ProductRow>) -> Unit) {
        sent += "CHECKOUT purchase ${basket(lines, total)} $orderNo"
        onRows(rowsFor("Purchase Success Page"))
    }
}

val shirt = Product("shirt-1", "Linen Shirt", 49.0, "https://img.test/shirt.webp", listOf("Clothing"), "https://shop.test/shirt")
val mug = Product("mug-1", "Stoneware Mug", 24.0, "https://img.test/mug.webp", listOf("Home"), "https://shop.test/mug")
val popular = ProductRow("Popular right now", "inst-home", "act-home", listOf(shirt, mug))
val similar = ProductRow("Similar products", "inst-product", "act-product", listOf(mug))
