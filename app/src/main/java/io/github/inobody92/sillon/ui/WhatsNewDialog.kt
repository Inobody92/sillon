package io.github.inobody92.sillon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.inobody92.sillon.data.UpdateChecker
import io.github.inobody92.sillon.data.WhatsNew
import io.github.inobody92.sillon.data.WhatsNewEntry
import io.github.inobody92.sillon.data.WhatsNewIcon
import io.github.inobody92.sillon.data.WhatsNewItem

/** Nombre de nouveautés montrées d'emblée ; le reste est derrière « Tout voir ». */
private const val COMPACT = 4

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

/**
 * Carte arrondie aux couleurs de l'app, comme les cartes de l'accueil : pastille de version, une ligne par nouveauté avec son
 * icône dans un rond. Courte d'abord (les [COMPACT] premières nouveautés) ; « Tout voir » déplie le reste.
 */
@Composable
fun WhatsNewDialog(entries: List<WhatsNewEntry>, onDismiss: () -> Unit) {
    val newest = entries.firstOrNull() ?: return
    var expanded by remember { mutableStateOf(false) }
    val total = entries.sumOf { it.items.size }
    val hasMore = total > COMPACT
    val shown = if (expanded) entries else WhatsNew.compact(entries, COMPACT)
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().heightIn(max = maxHeight),
        ) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Nouveautés", style = MaterialTheme.typography.headlineSmall)
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            newest.version,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    shown.forEachIndexed { i, entry ->
                        if (entries.size > 1) {
                            Text("Version ${entry.version}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = if (i > 0) 8.dp else 0.dp))
                        }
                        entry.items.forEach { NoteRow(it) }
                    }
                }
                Spacer(Modifier.height(16.dp))
                if (hasMore && !expanded) {
                    TextButton(onClick = { expanded = true }, modifier = Modifier.align(Alignment.End)) { Text("Tout voir ($total)") }
                }
                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Compris") }
            }
        }
    }
}

@Composable
private fun NoteRow(item: WhatsNewItem) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(44.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(iconFor(item.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun iconFor(icon: WhatsNewIcon): ImageVector = when (icon) {
    WhatsNewIcon.CAST -> Icons.Filled.Cast
    WhatsNewIcon.DOWNLOAD -> Icons.Filled.Download
    WhatsNewIcon.OFFLINE -> Icons.Filled.CloudOff
    WhatsNewIcon.ALPHABET -> Icons.Filled.SortByAlpha
    WhatsNewIcon.FOLDABLE -> Icons.Filled.TabletAndroid
    WhatsNewIcon.VINYL -> Icons.Filled.Album
    WhatsNewIcon.HISTORY -> Icons.Filled.History
    WhatsNewIcon.PASSWORD -> Icons.Filled.Visibility
    WhatsNewIcon.DISCOVER -> Icons.Filled.AutoAwesome
}
