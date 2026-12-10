package com.segmentify.demo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.segmentify.demo.search.FacetedResults
import com.segmentify.demo.search.InstantResults
import com.segmentify.demo.search.Search
import com.segmentify.demo.search.Sort
import com.segmentify.demo.shop.Product
import kotlinx.coroutines.delay

/** How long the visitor must pause before a typed query is searched. */
private const val TYPING_PAUSE_MILLIS = 300L

/**
 * Screen 7: the search box. Opened, it shows last searches and popular
 * products; while typing, the results for what was typed.
 */
@Composable
fun SearchScreen(search: Search, onProduct: (Product) -> Unit, onSubmit: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<InstantResults?>(null) }
    var forgotten by remember { mutableStateOf(setOf<String>()) }

    // The first query is the empty one, sent at once; a typed one waits for a pause.
    LaunchedEffect(query) {
        if (query.isEmpty()) {
            search.focused { results = it }
        } else {
            delay(TYPING_PAUSE_MILLIS)
            search.typed(query) { results = it }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search products") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) onSubmit(query.trim()) }),
            modifier = Modifier.fillMaxWidth().testTag("search-box")
        )
        val shown = results
        if (shown == null) {
            Text("Asking…", modifier = Modifier.padding(top = 12.dp))
        } else {
            InstantResultsView(
                shown,
                lastSearches = shown.lastSearches.filterNot { it in forgotten },
                onKeyword = { query = it },
                onForget = {
                    search.forget(it)
                    forgotten = forgotten + it
                },
                onProduct = {
                    search.resultTapped(shown.instanceId, it)
                    onProduct(it)
                },
                onSubmit = onSubmit
            )
        }
    }
}

@Composable
private fun InstantResultsView(
    shown: InstantResults,
    lastSearches: List<String>,
    onKeyword: (String) -> Unit,
    onForget: (String) -> Unit,
    onProduct: (Product) -> Unit,
    onSubmit: (String) -> Unit
) {
    Column {
        if (shown.query.isEmpty() && lastSearches.isNotEmpty()) {
            Text("Your last searches", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            for (keyword in lastSearches) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(keyword, modifier = Modifier.weight(1f).clickable { onKeyword(keyword) })
                    TextButton(onClick = { onForget(keyword) }, modifier = Modifier.testTag("forget-$keyword")) { Text("Forget") }
                }
            }
        }
        Text(
            if (shown.query.isEmpty()) "Popular products" else "Results for \"${shown.query}\"",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
        )
        if (shown.products.isEmpty()) {
            Text(
                if (shown.query.isEmpty()) {
                    "Nothing came back. The search box needs an active search campaign on this account; the Developer drawer shows the call."
                } else {
                    "No products found."
                }
            )
        }
        for (product in shown.products) {
            ProductLine(product) { onProduct(product) }
            HorizontalDivider()
        }
        if (shown.query.isNotEmpty()) {
            TextButton(onClick = { onSubmit(shown.query) }) { Text("See all results") }
        }
    }
}

/**
 * Screen 8: the results page of a submitted query, with its sorting and
 * filters. Changing either asks again.
 */
@Composable
fun SearchResultsScreen(search: Search, query: String, onProduct: (Product) -> Unit) {
    val page = remember(query) { search.results(query) }
    var results by remember(query) { mutableStateOf<FacetedResults?>(null) }
    var sort by remember(query) { mutableStateOf(Sort.SMART) }

    LaunchedEffect(page) { page.load { results = it } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        val shown = results
        if (shown == null) {
            Text("Asking for the results of \"$query\"…")
        } else {
            ResultsView(
                shown,
                sort,
                onSort = {
                    sort = it
                    page.sortBy(it) { answer -> results = answer }
                },
                onToggle = { facet, value -> page.toggle(facet, value) { answer -> results = answer } },
                onProduct = {
                    search.resultTapped(shown.instanceId, it)
                    onProduct(it)
                }
            )
        }
    }
}

@Composable
private fun ResultsView(
    shown: FacetedResults,
    sort: Sort,
    onSort: (Sort) -> Unit,
    onToggle: (facet: String, value: String) -> Unit,
    onProduct: (Product) -> Unit
) {
    Column {
        Text("${shown.total} results for \"${shown.query}\"", style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            items(Sort.values().toList()) { option ->
                FilterChip(
                    selected = sort == option,
                    onClick = { onSort(option) },
                    label = { Text(option.title) },
                    modifier = Modifier.testTag("sort-${option.sdkName}")
                )
            }
        }
        for (facet in shown.facets) {
            Text(facet.property, style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                items(facet.values) { value ->
                    FilterChip(
                        selected = value.selected,
                        onClick = { onToggle(facet.property, value.value) },
                        label = { Text("${value.value} (${value.count})") },
                        modifier = Modifier.testTag("facet-${facet.property}-${value.value}")
                    )
                }
            }
        }
        if (shown.products.isEmpty()) {
            Text("No products found. The results page needs an active faceted search campaign on this account; the Developer drawer shows the call.")
        }
        for (product in shown.products) {
            ProductLine(product) { onProduct(product) }
            HorizontalDivider()
        }
    }
}

/** A product as one line of a list. */
@Composable
private fun ProductLine(product: Product, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp).testTag("product-${product.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProductImage(product, Modifier.size(56.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(product.name)
            Text(product.priceText, style = MaterialTheme.typography.bodySmall)
        }
    }
}
