package com.segmentify.demo.shop

/**
 * What the shop tells Segmentify, by the events' shared names. The app's
 * implementation calls the SDK; tests use one that writes the calls down.
 */
interface ShopEvents {
    fun pageView(category: String, subCategory: String?, onRows: (List<ProductRow>) -> Unit)
    fun productView(product: Product, onRows: (List<ProductRow>) -> Unit)
    fun impression(row: ProductRow)
    fun widgetView(row: ProductRow)
    fun click(row: ProductRow, product: Product)
    fun basketAdd(product: Product, quantity: Int)
    fun basketRemove(product: Product, quantity: Int)
    fun viewBasket(lines: List<BasketLine>, total: Double)
    fun customerInformation(lines: List<BasketLine>, total: Double)
    fun paymentInformation(lines: List<BasketLine>, total: Double)
    fun purchase(lines: List<BasketLine>, total: Double, orderNo: String, onRows: (List<ProductRow>) -> Unit)
}

/**
 * The shop flow: what a visitor does, and which events each step sends. The
 * order of the events is the one in the shared screen list (SFY-28799), so a
 * tester can follow a flow in the developer drawer.
 */
class Shop(
    private val events: ShopEvents,
    private val orderNumber: () -> String = { "VM-" + System.currentTimeMillis() }
) {
    val basket = Basket()

    /** A page was opened; [onRows] gets its recommendation rows. Every row that came back is reported as an impression. */
    fun openPage(category: String, subCategory: String? = null, onRows: (List<ProductRow>) -> Unit) {}

    /** A row came into view. */
    fun rowShown(row: ProductRow) {}

    /** A product was opened; [from] is the row it was tapped in, if any. */
    fun openProduct(product: Product, from: ProductRow?, onRows: (List<ProductRow>) -> Unit) {}

    fun addToBasket(product: Product) {}

    fun removeFromBasket(productId: String) {}

    /** The basket tab was opened. */
    fun openBasket(onRows: (List<ProductRow>) -> Unit) {}

    /** Checkout, first step. */
    fun submitCustomerDetails() {}

    /** Checkout, second step. */
    fun submitPayment() {}

    /** Places the order and empties the basket; returns the order number, or null for an empty basket. */
    fun placeOrder(onRows: (List<ProductRow>) -> Unit): String? = null
}
