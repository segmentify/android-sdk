package com.segmentify.demo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.segmentify.demo.DemoConfig
import com.segmentify.demo.shop.Product
import com.segmentify.demo.shop.ProductRow
import com.segmentify.demo.shop.Shop

/** Screen 1: the categories, then one product row per recommendation campaign of the home page. */
@Composable
fun HomeScreen(shop: Shop, onCategory: (String) -> Unit, onProduct: (Product, ProductRow) -> Unit) {
    val rows = rememberRows("home") { shop.openPage("Home Page", null, it) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                items(DemoConfig.CATEGORIES) { category ->
                    AssistChip(onClick = { onCategory(category) }, label = { Text(category) }, modifier = Modifier.testTag("category-$category"))
                }
            }
        }
        when {
            rows == null -> item { Text("Asking for the home page's recommendations…") }
            rows.isEmpty() -> item {
                Text("No recommendations came back. The home page needs an active recommendation campaign on this account; the Developer drawer shows the call.")
            }
            else -> items(rows, key = { it.instanceId ?: it.title }) { row ->
                ProductRowView(shop, row) { onProduct(it, row) }
            }
        }
    }
}
