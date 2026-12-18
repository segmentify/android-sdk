package com.segmentify.demo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.segmentify.demo.coupon.ClaimState
import com.segmentify.demo.coupon.Coupons
import com.segmentify.segmentifyandroidsdk.model.CouponCampaign
import java.text.DateFormat
import java.util.Date

/**
 * The coupons of pool-linked engagement campaigns (SFY-28188): each campaign
 * an event answer carried, a button that plays it, and what came back. The
 * claim token is never shown.
 */
@Composable
fun CouponsScreen(coupons: Coupons) {
    val campaigns by coupons.campaigns.collectAsState()
    // Read so the screen follows every claim; each row asks coupons for its own state.
    val states by coupons.states.collectAsState()

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("coupons")) {
        item {
            Text("Coupons", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 16.dp))
            Text(
                "Scratch, wheel of fortune and countdown campaigns linked to a coupon pool appear here after any event answer that carries them.",
                modifier = Modifier.padding(vertical = 12.dp)
            )
        }
        if (campaigns.isEmpty()) {
            item {
                Text("No coupon campaign came back yet. This needs a pool-linked engagement campaign (scratch, wheel or countdown) active on this account; open a few pages and come back.")
            }
        } else {
            items(campaigns, key = { it.instanceId }) { campaign ->
                CouponCampaignView(coupons, campaign, states[campaign.instanceId] ?: ClaimState.Idle)
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun CouponCampaignView(coupons: Coupons, campaign: CouponCampaign, state: ClaimState) {
    val id = campaign.instanceId
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("coupon-$id")) {
        Text(id, style = MaterialTheme.typography.titleMedium)
        Text(campaign.type ?: "Unknown type", style = MaterialTheme.typography.bodySmall)
        when (state) {
            ClaimState.Idle -> {}
            ClaimState.Claiming -> Text("Claiming…", modifier = Modifier.padding(top = 8.dp))
            is ClaimState.Won -> Won(state) { coupons.copyCode(id) }
            ClaimState.Lost -> Text("No luck this time", modifier = Modifier.padding(top = 8.dp))
            is ClaimState.Unavailable -> Text(state.text, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        }
        // Read during composition, so it follows the claim and a newer token.
        if (coupons.canPlay(id)) {
            Button(onClick = { coupons.play(id) }, modifier = Modifier.padding(top = 8.dp).testTag("play-$id")) { Text("Play") }
        }
    }
}

@Composable
private fun Won(won: ClaimState.Won, onCopy: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Column(Modifier.padding(top = 8.dp)) {
        Text("You won: ${won.code}", style = MaterialTheme.typography.titleMedium)
        won.description?.let { Text(it) }
        won.expiresAt?.let { Text("Expires ${formatExpiry(it)}", style = MaterialTheme.typography.bodySmall) }
        val url = won.couponUrl
        if (!url.isNullOrEmpty()) {
            TextButton(onClick = { uriHandler.openUri(url) }) { Text("Open the coupon's link") }
        }
        OutlinedButton(onClick = onCopy) { Text("Copy code") }
    }
}

/** A coupon's expiry, in milliseconds since the epoch, as the device writes dates. */
private fun formatExpiry(millis: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))
