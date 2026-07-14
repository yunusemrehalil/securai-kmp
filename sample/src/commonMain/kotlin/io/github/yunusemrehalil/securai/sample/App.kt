package io.github.yunusemrehalil.securai.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.ktor.client.HttpClient
import kotlinx.coroutines.launch

private val EXAMPLES =
    listOf(
        "benign" to "Great article — thanks for sharing!",
        "payload" to "<script>alert('XSS')</script>",
    )

/**
 * The whole demo UI, shared by every platform: a text field, two example chips, a Send
 * button, and a result card. [client] is a Securai-guarded Ktor client supplied by the
 * platform entry point.
 */
@Composable
fun App(client: HttpClient) {
    MaterialTheme {
        val scope = rememberCoroutineScope()
        var text by remember { mutableStateOf("") }
        var sending by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf<SendResult?>(null) }

        fun submit() {
            if (text.isBlank() || sending) return
            sending = true
            result = null
            scope.launch {
                result = send(client, text)
                sending = false
            }
        }

        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                        .widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Securai demo", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Send a message. Securai inspects the request on-device — an XSS payload " +
                        "is blocked before it ever reaches the network.",
                    style = MaterialTheme.typography.bodyMedium,
                )

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Request body") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EXAMPLES.forEach { (label, sample) ->
                        AssistChip(onClick = { text = sample }, label = { Text(label) })
                    }
                }

                Button(
                    onClick = ::submit,
                    enabled = text.isNotBlank() && !sending,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (sending) "Sending…" else "Send")
                }

                result?.let { ResultCard(it) }
            }
        }
    }
}

@Composable
private fun ResultCard(result: SendResult) {
    val title: String
    val detail: String
    val container =
        when (result) {
            is SendResult.Allowed -> {
                title = "Allowed — request sent"
                detail = "Passed inspection; the server responded ${result.status}."
                MaterialTheme.colorScheme.primaryContainer
            }
            is SendResult.Blocked -> {
                title = "Blocked by Securai"
                detail = "Payload detected in ${result.field ?: "the request"} — nothing was sent to the network."
                MaterialTheme.colorScheme.errorContainer
            }
            is SendResult.Failed -> {
                title = "Network error"
                detail = "Allowed by Securai, but the request failed: ${result.message}"
                MaterialTheme.colorScheme.surfaceVariant
            }
        }

    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
