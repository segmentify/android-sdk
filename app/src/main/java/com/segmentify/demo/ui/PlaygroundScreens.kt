package com.segmentify.demo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.segmentify.demo.playground.Playground

/**
 * Screen 12: where engagement campaigns will be shown. The SDKs do not render
 * them yet (SFY-28800), so the screen says so instead of showing something
 * that looks like a campaign.
 */
@Composable
fun EngagementScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Engagement", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Pop-ups, banners and other engagement campaigns are not shown by the app SDKs yet. This screen will show them once they are (SFY-28800).",
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Text(
            "Nothing is sent from here: the events of the shop, the search and the account are what an engagement campaign is chosen by.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}

/**
 * Screen 13: the events no screen of the shop sends. Each button sends one;
 * the developer drawer shows the call and its request.
 */
@Composable
fun PlaygroundScreen(playground: Playground) {
    val favourites by playground.favourites.collectAsState()
    val note by playground.note.collectAsState()
    var type by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Event playground", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Events the shop's screens do not send. Open the Developer drawer to see each call and its request.",
            modifier = Modifier.padding(vertical = 12.dp)
        )
        note?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp).testTag("playground-note")) }

        Text("Custom event", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        OutlinedTextField(
            value = type,
            onValueChange = { type = it },
            label = { Text("Type") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("playground-custom-type")
        )
        Button(onClick = { playground.sendCustom(type) }, modifier = Modifier.padding(top = 8.dp)) { Text("Send custom event") }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Text("Banners", style = MaterialTheme.typography.titleMedium)
        Text(
            "The shop shows no banners, so these two stand for a slider named \"${Playground.GROUP}\".",
            style = MaterialTheme.typography.bodySmall
        )
        Button(onClick = { playground.showBanners() }, modifier = Modifier.padding(top = 8.dp)) { Text("Show the banners") }
        for (banner in playground.banners) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${banner.order}. ${banner.title}", modifier = Modifier.weight(1f))
                TextButton(onClick = { playground.tapBanner(banner) }, modifier = Modifier.testTag("banner-click-${banner.order}")) { Text("Click") }
                TextButton(onClick = { playground.updateBanner(banner) }, modifier = Modifier.testTag("banner-update-${banner.order}")) { Text("Update") }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Text("Wishlist", style = MaterialTheme.typography.titleMedium)
        // Read when the screen is drawn: the shop may have loaded products since it was last open.
        val candidates = playground.candidates()
        if (candidates.isEmpty()) {
            Text("The app has loaded no product yet. Open Home first: only products a recommendation has brought can become favourites.")
        }
        for (product in candidates) {
            val favourite = favourites.any { it.id == product.id }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(product.name, modifier = Modifier.weight(1f))
                if (favourite) {
                    TextButton(onClick = { playground.openFavourite(product) }, modifier = Modifier.testTag("wishlist-open-${product.id}")) { Text("Open") }
                    TextButton(onClick = { playground.removeFavourite(product) }, modifier = Modifier.testTag("wishlist-remove-${product.id}")) { Text("Remove") }
                } else {
                    TextButton(onClick = { playground.addFavourite(product) }, modifier = Modifier.testTag("wishlist-add-${product.id}")) { Text("Add") }
                }
            }
        }
        OutlinedButton(onClick = { playground.viewFavourites() }, modifier = Modifier.padding(top = 8.dp)) {
            Text("View favourites (${favourites.size})")
        }
    }
}
