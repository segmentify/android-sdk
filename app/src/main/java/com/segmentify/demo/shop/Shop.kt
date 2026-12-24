package com.segmentify.demo.shop

/**
 * What the shop tells Segmentify, by the events' shared names. The app's
 * implementation calls the SDK; tests use one that writes the calls down.
 *
 * There is no impression here: the SDK reports one itself for every
 * recommendation it hands over.
 */
interface ShopEvents {
    fun pageView(category: String, subCategory: String?, onRows: (List<ProductRow>) -> Unit)
    fun productView(product: Product, onRows: (List<ProductRow>) -> Unit)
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

    /** Rows already reported as seen since their page last answered. */
    private val seen = HashSet<ProductRow>()

    /** Every product a recommendation row has brought: the only products the app can show. */
    private val loaded = LinkedHashMap<String, Product>()

    /** The product with [id], if a row has brought it. The SDK has no call that looks a product up. */
    fun loadedProduct(id: String): Product? = loaded[id]

    /** The products rows have brought, in the order they first came. */
    fun loadedProducts(): List<Product> = loaded.values.toList()

    /** A page was opened; [onRows] gets its recommendation rows. */
    fun openPage(category: String, subCategory: String? = null, onRows: (List<ProductRow>) -> Unit) {
        events.pageView(category, subCategory, fresh(onRows))
    }

    /** [onRows], for rows that count as not seen yet: a page that answers again shows its rows anew. */
    private fun fresh(onRows: (List<ProductRow>) -> Unit): (List<ProductRow>) -> Unit = { rows ->
        seen.removeAll(rows.toSet())
        rows.forEach { row -> row.products.forEach { loaded[it.id] = it } }
        onRows(rows)
    }

    /**
     * A row came into view. Reported once per answer of its page: a row in a
     * scrolling list comes into view again whenever it is scrolled back to.
     */
    fun rowShown(row: ProductRow) {
        if (row.instanceId != null && seen.add(row)) {
            events.widgetView(row)
        }
    }

    /** A product was opened; [from] is the row it was tapped in, if any. */
    fun openProduct(product: Product, from: ProductRow?, onRows: (List<ProductRow>) -> Unit) {
        if (from?.instanceId != null) {
            events.click(from, product)
        }
        events.productView(product, fresh(onRows))
    }

    fun addToBasket(product: Product) {
        basket.add(product)
        events.basketAdd(product, 1)
    }

    fun removeFromBasket(productId: String) {
        val line = basket.remove(productId) ?: return
        events.basketRemove(line.product, line.quantity)
    }

    /** The basket tab was opened. */
    fun openBasket(onRows: (List<ProductRow>) -> Unit) {
        openPage("Basket Page", null, onRows)
        val lines = basket.lines.value
        if (lines.isNotEmpty()) {
            events.viewBasket(lines, basket.total)
        }
    }

    /** Checkout, first step. */
    fun submitCustomerDetails() {
        val lines = basket.lines.value
        if (lines.isNotEmpty()) {
            events.customerInformation(lines, basket.total)
        }
    }

    /** Checkout, second step. */
    fun submitPayment() {
        val lines = basket.lines.value
        if (lines.isNotEmpty()) {
            events.paymentInformation(lines, basket.total)
        }
    }

    /** Places the order and empties the basket; returns the order number, or null for an empty basket. */
    fun placeOrder(onRows: (List<ProductRow>) -> Unit): String? {
        val lines = basket.lines.value
        if (lines.isEmpty()) {
            return null
        }
        val orderNo = orderNumber()
        events.purchase(lines, basket.total, orderNo, fresh(onRows))
        basket.clear()
        return orderNo
    }
}
