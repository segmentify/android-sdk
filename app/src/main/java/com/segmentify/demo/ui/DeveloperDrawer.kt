package com.segmentify.demo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.segmentify.demo.DemoConfig
import com.segmentify.demo.Sdk
import com.segmentify.demo.devtools.SdkCall
import com.segmentify.demo.devtools.SdkCallState

/** What the SDK was asked to do and what it answered, for a tester without a proxy. */
@Composable
fun DeveloperDrawer() {
    val calls by Sdk.log.calls.collectAsState()

    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("developer-drawer")) {
        item {
            Text("Developer", style = MaterialTheme.typography.headlineSmall)
            Section("Ids")
            SelectionContainer {
                Column {
                    Field("User id", Sdk.userId.ifEmpty { "(not assigned yet)" })
                    Field("Session id", Sdk.sessionId.ifEmpty { "(not assigned yet)" })
                }
            }
            Section("Account")
            Field("API key", DemoConfig.API_KEY)
            Field("Domain", DemoConfig.DOMAIN)
            Field("Events", DemoConfig.EVENT_URL)
            Field("Push", DemoConfig.PUSH_URL)
            Row(Modifier.fillMaxWidth()) {
                Text("SDK calls (${calls.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(top = 20.dp))
                TextButton(onClick = { Sdk.log.clear() }) { Text("Clear") }
            }
            if (calls.isEmpty()) {
                Text("No SDK calls yet.")
            }
        }
        items(calls, key = { it.id }) { call ->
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

internal fun statusLine(call: SdkCall): String {
    val took = call.tookMillis?.let { " in $it ms" }.orEmpty()
    return when (call.state) {
        SdkCallState.WAITING -> "Waiting for an answer"
        SdkCallState.ANSWERED -> "Answered$took: ${call.result.orEmpty()}"
        SdkCallState.FAILED -> "Failed$took: ${call.result.orEmpty()}"
        SdkCallState.SENT -> "Sent; the SDK reports nothing back for this call"
    }
}
