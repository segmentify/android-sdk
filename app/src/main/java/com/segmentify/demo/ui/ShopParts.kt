package com.segmentify.demo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.segmentify.demo.shop.Product
import com.segmentify.demo.shop.ProductRow
import com.segmentify.demo.shop.Shop

/**
 * The rows of a page: null while its event is on its way, then what came
 * back. [load] runs once for [page]; a screen that is opened again asks again.
 */
@Composable
fun rememberRows(page: Any, load: (onRows: (List<ProductRow>) -> Unit) -> Unit): List<ProductRow>? {
    var rows by remember(page) { mutableStateOf<List<ProductRow>?>(null) }
    LaunchedEffect(page) { load { rows = it } }
    return rows
}

/** One campaign's products, side by side. Reported as seen when it enters the screen's list. */
@Composable
fun ProductRowView(shop: Shop, row: ProductRow, onProduct: (Product) -> Unit) {
    LaunchedEffect(row.instanceId) { shop.rowShown(row) }

    Column(Modifier.padding(vertical = 8.dp)) {
        Text(row.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(row.products, key = { it.id }) { product ->
                ProductCard(product, Modifier.width(140.dp)) { onProduct(product) }
            }
        }
    }
}

@Composable
fun ProductCard(product: Product, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick).testTag("product-${product.id}")) {
        ProductImage(product, Modifier.size(140.dp))
        Text(product.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(product.priceText, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ProductImage(product: Product, modifier: Modifier = Modifier) {
    AsyncImage(model = product.image, contentDescription = product.name, contentScale = ContentScale.Crop, modifier = modifier)
}
