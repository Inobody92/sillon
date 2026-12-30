package io.github.inobody92.sillon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.inobody92.sillon.playback.CastSupport

/** Bouton « Diffuser » du lecteur : absent si le SDK Cast n'est pas disponible (pas de Google Play Services). */
@Composable
fun CastButton() {
    val state by CastSupport.ui.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    if (!state.supported) return
    IconButton(onClick = { open = true }) {
        Icon(
            if (state.connectedName != null) Icons.Filled.CastConnected else Icons.Filled.Cast,
            contentDescription = if (state.connectedName != null) "Diffusion vers ${state.connectedName}" else "Diffuser vers un appareil",
            tint = if (state.connectedName != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
    if (open) CastDialog(onDismiss = { open = false })
}

/** Liste des appareils Cast trouvés sur le réseau ; la recherche active ne dure que tant que la fenêtre est ouverte. */
@Composable
private fun CastDialog(onDismiss: () -> Unit) {
    val state by CastSupport.ui.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        CastSupport.startDiscovery()
        onDispose { CastSupport.stopDiscovery() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Diffuser vers") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state.connecting) Text("Connexion…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.devices.forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().clickable { CastSupport.select(d.id); onDismiss() }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = MaterialTheme.typography.bodyLarge)
                            d.detail?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        if (d.selected) Icon(Icons.Filled.Check, contentDescription = "Connecté", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (state.devices.isEmpty() && !state.connecting) {
                    Text("Recherche d'appareils sur le réseau…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "L'appareil lit le flux depuis le NAS : il doit pouvoir le joindre, avec un certificat HTTPS valide. L'égaliseur du téléphone ne s'applique pas pendant la diffusion.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            if (state.connectedName != null) TextButton(onClick = { CastSupport.disconnect(); onDismiss() }) { Text("Revenir sur ce téléphone") }
            else TextButton(onClick = onDismiss) { Text("Fermer") }
        },
        dismissButton = { if (state.connectedName != null) TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}
