package com.segmentify.demo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.segmentify.demo.push.LINK_SCHEME
import com.segmentify.demo.push.Push
import com.segmentify.demo.push.PushPermission
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload

/**
 * Screen 11: whether notifications are allowed, the device's token, whether
 * the subscription was sent, the last notification, and a link to try.
 */
@Composable
fun PushScreen(push: Push, onAskPermission: () -> Unit) {
    val permission by push.permission.collectAsState()
    val token by push.token.collectAsState()
    val registered by push.registeredToken.collectAsState()
    val last by push.last.collectAsState()
    val note by push.note.collectAsState()
    var problem by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf(LINK_SCHEME + "category/Home") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Push notifications", style = MaterialTheme.typography.headlineSmall)

        Text("Permission", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        Text(
            when (permission) {
                PushPermission.GRANTED -> "Notifications are allowed."
                PushPermission.DENIED -> "Notifications are not allowed. Allow them in the system settings of this app."
                PushPermission.NOT_ASKED -> "The app has not asked yet."
            },
            modifier = Modifier.testTag("push-permission")
        )
        if (permission != PushPermission.GRANTED) {
            Button(onClick = onAskPermission, modifier = Modifier.padding(top = 8.dp)) { Text("Allow notifications") }
        }

        Text("Device token", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        SelectionContainer {
            Text(token ?: "The device has no token yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("push-token"))
        }

        Text("Subscription", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        Text(
            when {
                registered == null -> "Not sent yet. It is sent once notifications are allowed and the device has a token."
                registered == token -> "Sent with this token."
                else -> "Sent with an earlier token."
            },
            modifier = Modifier.testTag("push-subscription")
        )
        OutlinedButton(onClick = { problem = push.registerAgain() }, modifier = Modifier.padding(top = 8.dp)) { Text("Send subscription again") }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Text("Last notification", style = MaterialTheme.typography.titleMedium)
        val received = last
        if (received == null) {
            Text("None since the app was started.")
        } else {
            LastNotification(received)
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Text("Try a link", style = MaterialTheme.typography.titleMedium)
        Text(
            "Opens a screen as a tapped notification would, without sending anything. " +
                "The app opens ${LINK_SCHEME}category/<name> and ${LINK_SCHEME}product/<id>.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            value = link,
            onValueChange = { link = it },
            label = { Text("Link") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("push-link")
        )
        Button(onClick = { push.follow(link) }, modifier = Modifier.padding(top = 8.dp)) { Text("Open link") }
        note?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp).testTag("push-note")) }
    }
}

@Composable
private fun LastNotification(payload: SegmentifyPushPayload) {
    Text(payload.title.ifEmpty { "(no title)" }, style = MaterialTheme.typography.titleSmall)
    if (payload.message.isNotEmpty()) {
        Text(payload.message)
    }
    Text("Campaign: ${payload.instanceId ?: "none, so its view and click cannot be reported"}", style = MaterialTheme.typography.bodySmall)
    Text("Link: ${payload.targetUrl ?: "none"}", style = MaterialTheme.typography.bodySmall)
    val buttons = payload.buttons
    if (buttons.isNotEmpty()) {
        Text("Buttons: " + buttons.joinToString { it.title }, style = MaterialTheme.typography.bodySmall)
    }
}
