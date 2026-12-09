package com.segmentify.demo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.segmentify.demo.DemoConfig
import com.segmentify.demo.Sdk
import com.segmentify.demo.devtools.HttpRequest
import com.segmentify.demo.devtools.summary
import com.segmentify.demo.devtools.title
import com.segmentify.demo.devtools.SdkCall
import com.segmentify.demo.devtools.SdkCallState

/** What the SDK was asked to do and what it answered, for a tester without a proxy. */
@Composable
fun DeveloperDrawer() {
    val calls by Sdk.log.calls.collectAsState()
    val requests by Sdk.requests.requests.collectAsState()
    val resets by Sdk.identityResets.collectAsState()
    var openRequest by rememberSaveable { mutableStateOf<Long?>(null) }

    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("developer-drawer")) {
        item {
            Text("Developer", style = MaterialTheme.typography.headlineSmall)
            Section("Ids")
            // The ids are read from the SDK's storage, which does not announce changes.
            key(resets, requests.size) {
                SelectionContainer {
                    Column {
                        Field("User id", Sdk.userId.ifEmpty { "(not assigned yet)" })
                        Field("Session id", Sdk.sessionId.ifEmpty { "(not assigned yet)" })
                    }
                }
            }
            OutlinedButton(onClick = { Sdk.startOver() }, modifier = Modifier.padding(top = 8.dp)) {
                Text("Start over as a new user")
            }
            Section("Account")
            Field("API key", DemoConfig.API_KEY)
            Field("Domain", DemoConfig.DOMAIN)
            Field("Events", DemoConfig.EVENT_URL)
            Field("Push", DemoConfig.PUSH_URL)
            Row(Modifier.fillMaxWidth()) {
                Text("HTTP requests (${requests.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(top = 20.dp))
                TextButton(onClick = { Sdk.requests.clear() }) { Text("Clear") }
            }
            if (requests.isEmpty()) {
                Text("No requests yet.")
            }
        }
        items(requests, key = { "request-${it.id}" }) { request ->
            RequestRow(request, open = openRequest == request.id) {
                openRequest = if (openRequest == request.id) null else request.id
            }
            HorizontalDivider()
        }
        item {
            Row(Modifier.fillMaxWidth()) {
                Text("SDK calls (${calls.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(top = 20.dp))
                TextButton(onClick = { Sdk.log.clear() }) { Text("Clear") }
            }
            if (calls.isEmpty()) {
                Text("No SDK calls yet.")
            }
        }
        items(calls, key = { "call-${it.id}" }) { call ->
            CallRow(call)
            HorizontalDivider()
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
}

@Composable
private fun Field(name: String, value: String) {
    Text("$name: $value", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun CallRow(call: SdkCall) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(listOf(call.name, call.detail).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
        Text(statusLine(call), style = MaterialTheme.typography.bodySmall)
    }
}

/** One HTTP request; tapped, it shows what was sent and what came back. */
@Composable
private fun RequestRow(request: HttpRequest, open: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(title(request), style = MaterialTheme.typography.bodyLarge)
        Text(summary(request), style = MaterialTheme.typography.bodySmall)
        if (open) {
            SelectionContainer {
                Column {
                    Body("Sent", request.requestBody)
                    Body("Received", request.responseBody ?: request.error)
                }
            }
        }
    }
}

@Composable
private fun Body(name: String, text: String?) {
    Text(name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
    Text(shown(text), style = MaterialTheme.typography.bodySmall)
}

/** A body as the drawer shows it: a long one is cut, since a search answer can be hundreds of kilobytes. */
internal fun shown(body: String?, limit: Int = 4_000): String = when {
    body.isNullOrEmpty() -> "(nothing)"
    body.length <= limit -> body
    else -> body.take(limit) + "\n… (${body.length - limit} more characters)"
}

internal fun statusLine(call: SdkCall): String {
    val took = call.tookMillis?.let { " in $it ms" }.orEmpty()
    return when (call.state) {
        SdkCallState.WAITING -> "Waiting for an answer"
        SdkCallState.ANSWERED -> "Answered$took: ${call.result.orEmpty()}"
        SdkCallState.FAILED -> "Failed$took: ${call.result.orEmpty()}"
        SdkCallState.SENT -> "Sent; the SDK reports nothing back for this call"
    }
}
