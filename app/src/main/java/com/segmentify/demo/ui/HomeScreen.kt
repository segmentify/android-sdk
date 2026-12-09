package com.segmentify.demo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.dp
import com.segmentify.demo.Sdk
import com.segmentify.segmentifyandroidsdk.model.RecommendationModel

/**
 * Step 1 of the demo: proves the SDK is configured for the playground
 * account by listing what the home page's recommendations return. The real
 * home screen (banners, product rows) replaces this list in step 2.
 */
@Composable
fun HomeScreen() {
    var recommendations by remember { mutableStateOf<List<RecommendationModel>?>(null) }

    LaunchedEffect(Unit) {
        Sdk.pageView("Home Page") { recommendations = it }
    }

    val loaded = recommendations
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Home", style = MaterialTheme.typography.headlineSmall)
        when {
            loaded == null -> Text("Asking for the home page's recommendations…")
            loaded.isEmpty() -> Text("No recommendations came back. The home page needs an active recommendation campaign on this account; the Developer drawer shows the call.")
            else -> LazyColumn {
                items(loaded) { recommendation ->
                    Text(
                        recommendation.notificationTitle.orEmpty().ifEmpty { "(no title)" },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                    for (product in recommendation.products.orEmpty()) {
                        Text("${product.name.orEmpty()} · ${product.priceText ?: product.price?.toString().orEmpty()}")
                    }
                }
            }
        }
    }
}
