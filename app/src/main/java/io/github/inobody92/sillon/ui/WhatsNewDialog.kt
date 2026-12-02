package io.github.inobody92.sillon.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.inobody92.sillon.data.UpdateChecker
import io.github.inobody92.sillon.data.WhatsNew
import io.github.inobody92.sillon.data.WhatsNewEntry
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Fenêtre « Nouveautés » ouverte une seule fois, au premier lancement après une mise à jour. Elle attend que la fenêtre
 * « Mise à jour disponible » soit fermée, pour ne pas empiler deux fenêtres.
 */
@Composable
fun WhatsNewPrompt() {
    val context = LocalContext.current
    var pending by remember { mutableStateOf(WhatsNew.pendingAtLaunch(context)) }
    val update by UpdateChecker.available.collectAsStateWithLifecycle()
    if (pending.isEmpty() || update != null) return
    WhatsNewDialog(pending, onDismiss = { WhatsNew.markSeen(context); pending = emptyList() })
}

@Composable
fun WhatsNewDialog(entries: List<WhatsNewEntry>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouveautés") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) Spacer(Modifier.height(16.dp))
                    Text("Version ${entry.version}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    entry.items.forEach { item ->
                        Spacer(Modifier.height(10.dp))
                        Text(item.title, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            item.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Compris") } },
    )
}
