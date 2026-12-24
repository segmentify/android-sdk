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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.segmentify.demo.account.Account
import com.segmentify.demo.account.ConsentChannel
import com.segmentify.demo.account.Profile

/**
 * Screen 9: register or sign in; once signed in, the profile, sign out and what sits under Account.
 * Coupons (SFY-28188), push, engagement and the event playground need no sign-in, so they are open from both states.
 */
@Composable
fun AccountScreen(
    account: Account,
    onConsent: () -> Unit,
    onCoupons: () -> Unit,
    onPush: () -> Unit,
    onEngagement: () -> Unit,
    onPlayground: () -> Unit
) {
    val profile by account.profile.collectAsState()

    val signedIn = profile
    // Its own scroll position for each of the two states: signing in or out starts at the top.
    key(signedIn != null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (signedIn == null) {
                SignedOut(account)
            } else {
                SignedIn(account, signedIn, onConsent)
            }
            HorizontalDivider(Modifier.padding(top = 12.dp))
            TextButton(onClick = onCoupons) { Text("Coupons") }
            TextButton(onClick = onPush) { Text("Push notifications") }
            TextButton(onClick = onEngagement) { Text("Engagement") }
            TextButton(onClick = onPlayground) { Text("Event playground") }
        }
    }
}

@Composable
private fun SignedOut(account: Account) {
    var email by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    Text("Account", style = MaterialTheme.typography.headlineSmall)
    Text(
        "This is a demo: there are no real accounts and no password. Whatever you type is sent to the playground account, so do not use a real address or number.",
        modifier = Modifier.padding(vertical = 12.dp)
    )
    Field("E-mail", email, "account-email") { email = it }
    Field("Full name (to register)", fullName, "account-name") { fullName = it }
    Field("Phone (to register)", phone, "account-phone") { phone = it }
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
    Row(Modifier.padding(vertical = 12.dp)) {
        Button(onClick = { problem = account.register(email, fullName, phone) }) { Text("Register") }
        OutlinedButton(onClick = { problem = account.signIn(email) }, modifier = Modifier.padding(start = 12.dp)) { Text("Sign in") }
    }
    Text("Sign in uses the e-mail only.", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun SignedIn(account: Account, profile: Profile, onConsent: () -> Unit) {
    // Start again from the stored profile whenever it changes, so the fields show what was saved.
    var fullName by remember(profile) { mutableStateOf(profile.fullName) }
    var phone by remember(profile) { mutableStateOf(profile.phone) }

    Text("Signed in", style = MaterialTheme.typography.headlineSmall)
    Text(profile.email, modifier = Modifier.padding(vertical = 12.dp).testTag("account-signed-in"))
    Field("Full name", fullName, "account-name") { fullName = it }
    Field("Phone", phone, "account-phone") { phone = it }
    Text(
        "A new phone number turns off the SMS, WhatsApp and call consents given for the old one.",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 4.dp)
    )
    Row(Modifier.padding(vertical = 12.dp)) {
        Button(onClick = { account.update(fullName, phone) }) { Text("Save profile") }
        OutlinedButton(onClick = { account.signOut() }, modifier = Modifier.padding(start = 12.dp)) { Text("Sign out") }
    }
    HorizontalDivider()
    TextButton(onClick = onConsent) { Text("Consent and subscriptions") }
}

@Composable
private fun Field(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag(tag)
    )
}

/** Screen 10: one switch per channel. A switch that cannot be used says why. */
@Composable
fun ConsentScreen(account: Account) {
    val profile by account.profile.collectAsState()
    val consents by account.consents.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Consent and subscriptions", style = MaterialTheme.typography.headlineSmall)
        if (profile == null) {
            Text("Sign in first: a consent belongs to a user's e-mail address or phone number.", modifier = Modifier.padding(vertical = 12.dp))
        } else {
            ConsentSwitches(account, consents)
        }
    }
}

@Composable
private fun ConsentSwitches(account: Account, consents: Map<ConsentChannel, Boolean>) {
    Text(
        "Each switch subscribes or unsubscribes the signed-in user for marketing messages on that channel, and sends the consents as user traits.",
        modifier = Modifier.padding(vertical = 12.dp)
    )
    for (channel in ConsentChannel.values()) {
        // Read during composition, so it follows the profile.
        val problem = account.problemWith(channel)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(channel.title)
                problem?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            Switch(
                checked = consents[channel] ?: false,
                onCheckedChange = { account.setConsent(channel, it) },
                enabled = problem == null,
                modifier = Modifier.testTag("consent-${channel.name}")
            )
        }
    }
}
