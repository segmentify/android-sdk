package com.segmentify.demo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.segmentify.demo.shop.BasketLine
import com.segmentify.demo.shop.Product
import com.segmentify.demo.shop.ProductRow
import com.segmentify.demo.shop.Shop
import com.segmentify.demo.shop.formatPrice

/** Screen 2: the products of one category, from the category page's recommendations. */
@Composable
fun CategoryScreen(shop: Shop, category: String, onProduct: (Product, ProductRow) -> Unit) {
    val rows = rememberRows("category $category") { shop.openPage("Category Page", category, it) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        when {
            rows == null -> Text("Asking for the recommendations of $category…")
            rows.isEmpty() -> Text("Nothing to show for $category. This screen lists what the category page's recommendation campaigns return, and none answered; the Developer drawer shows the call.")
            else -> for (row in rows) {
                ProductRowView(shop, row) { onProduct(it, row) }
            }
        }
    }
}

/** Screen 3: one product, add to basket, and the product page's recommendations. */
@Composable
fun ProductScreen(shop: Shop, product: Product, from: ProductRow?, onProduct: (Product, ProductRow) -> Unit) {
    val rows = rememberRows("product ${product.id}") { shop.openProduct(product, from, it) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ProductImage(product, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(product.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
        Text(product.priceText, style = MaterialTheme.typography.titleMedium)
        Button(onClick = { shop.addToBasket(product) }, modifier = Modifier.padding(vertical = 12.dp)) {
            Text("Add to basket")
        }
        for (row in rows.orEmpty()) {
            ProductRowView(shop, row) { onProduct(it, row) }
        }
    }
}

/** Screen 4: the basket's lines and total, and the basket page's recommendations. */
@Composable
fun BasketScreen(shop: Shop, onCheckout: () -> Unit, onProduct: (Product, ProductRow) -> Unit) {
    val lines by shop.basket.lines.collectAsState()
    val rows = rememberRows("basket") { shop.openBasket(it) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Basket", style = MaterialTheme.typography.headlineSmall)
        if (lines.isEmpty()) {
            Text("Your basket is empty.", modifier = Modifier.padding(vertical = 12.dp))
        } else {
            for (line in lines) {
                LineRow(line) { shop.removeFromBasket(line.product.id) }
                HorizontalDivider()
            }
            Text("Total: ${formatPrice(lines.sumOf { it.total })}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
            Button(onClick = onCheckout, modifier = Modifier.padding(vertical = 12.dp)) { Text("Checkout") }
        }
        for (row in rows.orEmpty()) {
            ProductRowView(shop, row) { onProduct(it, row) }
        }
    }
}

@Composable
private fun LineRow(line: BasketLine, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ProductImage(line.product, Modifier.size(56.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(line.product.name)
            Text("${line.quantity} × ${line.product.priceText}", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onRemove) { Text("Remove") }
    }
}

/**
 * Screen 5: two steps on one screen. Nothing is asked for and nothing is
 * charged: the checkout events carry the basket, not the customer.
 */
@Composable
fun CheckoutScreen(shop: Shop, onPlaced: (orderNo: String) -> Unit, onOrderRows: (List<ProductRow>) -> Unit) {
    val lines by shop.basket.lines.collectAsState()
    var payment by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(if (payment) "Step 2 of 2: payment" else "Step 1 of 2: your details", style = MaterialTheme.typography.headlineSmall)
        Text("This is a demo: no details are asked for and nothing is charged. Each step sends its checkout event.", modifier = Modifier.padding(vertical = 12.dp))
        for (line in lines) {
            Text("${line.quantity} × ${line.product.name} · ${formatPrice(line.total)}")
        }
        Text("Total: ${formatPrice(lines.sumOf { it.total })}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        if (!payment) {
            Button(
                onClick = {
                    shop.submitCustomerDetails()
                    payment = true
                },
                enabled = lines.isNotEmpty(),
                modifier = Modifier.padding(vertical = 12.dp)
            ) { Text("Continue to payment") }
        } else {
            Button(
                onClick = {
                    shop.submitPayment()
                    // The purchase page's recommendations can arrive after the order screen is shown.
                    shop.placeOrder(onOrderRows)?.let(onPlaced)
                },
                enabled = lines.isNotEmpty(),
                modifier = Modifier.padding(vertical = 12.dp)
            ) { Text("Place order") }
        }
    }
}

/** Screen 6: the order number and the purchase page's recommendations. */
@Composable
fun OrderPlacedScreen(shop: Shop, orderNo: String, rows: List<ProductRow>, onProduct: (Product, ProductRow) -> Unit, onDone: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Order placed", style = MaterialTheme.typography.headlineSmall)
        Text("Order number $orderNo", modifier = Modifier.padding(vertical = 12.dp))
        for (row in rows) {
            ProductRowView(shop, row) { onProduct(it, row) }
        }
        Button(onClick = onDone, modifier = Modifier.padding(vertical = 12.dp)) { Text("Back to the shop") }
    }
}
