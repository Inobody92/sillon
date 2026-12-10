package io.github.inobody92.sillon.ui

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.inobody92.sillon.data.AppSettings
import io.github.inobody92.sillon.data.AudioQuality
import io.github.inobody92.sillon.data.Downloads
import io.github.inobody92.sillon.data.OfflineStore
import io.github.inobody92.sillon.playback.AudioCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.inobody92.sillon.data.SynoClient
import io.github.inobody92.sillon.data.PlayerVisual
import io.github.inobody92.sillon.data.TurntableSpeed
import io.github.inobody92.sillon.data.UpdateChecker
import io.github.inobody92.sillon.data.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    client: SynoClient,
    onClose: () -> Unit,
    onOpenDownloads: () -> Unit,
    /** Null : pas de serveur de téléchargement configuré, donc pas d'import de compte Deezer. */
    onOpenDeezerAccount: (() -> Unit)? = null,
    onOpenTaste: () -> Unit,
    onOpenHidden: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onLogout: () -> Unit,
) {
    val theme by AppSettings.theme.collectAsStateWithLifecycle()
    val dynamicColors by AppSettings.dynamicColors.collectAsStateWithLifecycle()
    val visual by AppSettings.playerVisual.collectAsStateWithLifecycle()
    val turntableSpeed by AppSettings.turntableSpeed.collectAsStateWithLifecycle()
    val wifiOnly by AppSettings.downloadWifiOnly.collectAsStateWithLifecycle()
    val autoLikes by AppSettings.autoDownloadLikes.collectAsStateWithLifecycle()
    val similarAfterSingle by AppSettings.similarAfterSingle.collectAsStateWithLifecycle()
    val offline by OfflineStore.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheMb by AppSettings.cacheMaxMb.collectAsStateWithLifecycle()
    var cacheUsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { cacheUsed = withContext(Dispatchers.IO) { AudioCache.usedBytes(context) } }
    val savedWifi by AppSettings.wifiQuality.collectAsStateWithLifecycle()
    val savedMobile by AppSettings.mobileQuality.collectAsStateWithLifecycle()
    // Sans conversion possible, la qualité réellement appliquée est toujours l'originale.
    val wifi = if (client.canTranscodeMp3) savedWifi else AudioQuality.ORIGINAL
    val mobile = if (client.canTranscodeMp3) savedMobile else AudioQuality.ORIGINAL

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopAppBar(
                title = { Text("Réglages") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                Section("Apparence")
                ThemeMode.entries.forEach { mode ->
                    OptionRow(mode.label, selected = theme == mode) { AppSettings.setTheme(mode) }
                }
                OutlinedButton(onClick = onOpenTheme, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("Personnaliser les couleurs")
                }

                WidgetSection()

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Section("Son")
                OutlinedButton(onClick = onOpenEqualizer, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("Égaliseur et préréglages")
                }

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Section("Écran de lecture")
                PlayerVisual.entries.forEach { v ->
                    OptionRow(v.label, selected = visual == v) { AppSettings.setPlayerVisual(v) }
                }
                if (visual == PlayerVisual.TURNTABLE) {
                    Section("Vitesse du vinyle")
                    TurntableSpeed.entries.forEach { sp ->
                        OptionRow(sp.label, selected = turntableSpeed == sp) { AppSettings.setTurntableSpeed(sp) }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                val canConvert = client.canTranscodeMp3
                Section("Qualité audio · Wi-Fi")
                AudioQuality.entries.forEach { q ->
                    OptionRow(q.label, selected = wifi == q, enabled = canConvert || q == AudioQuality.ORIGINAL) {
                        AppSettings.setWifiQuality(q)
                    }
                }

                Section("Qualité audio · données mobiles")
                AudioQuality.entries.forEach { q ->
                    OptionRow(q.label, selected = mobile == q, enabled = canConvert || q == AudioQuality.ORIGINAL) {
                        AppSettings.setMobileQuality(q)
                    }
                }
                Text(
                    if (canConvert) {
                        "Hors qualité originale, le NAS convertit chaque morceau en MP3 avant de l'envoyer : " +
                            "cela économise de la data mais sollicite le processeur du NAS, et le déplacement " +
                            "dans un morceau peut être limité. Le changement s'applique au morceau suivant."
                    } else {
                        "Ce NAS n'annonce pas de conversion MP3 (réponse « transcode » d'Audio Station) : " +
                            "les morceaux sont lus en qualité originale. La conversion dépend de la " +
                            "configuration d'Audio Station sur le NAS."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Section("Cache de lecture")
                Text(
                    "Les titres déjà écoutés ou préchargés sont gardés ici : ils repartent sans repasser par le NAS " +
                        "et l'enchaînement ne dépend plus du réseau.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                listOf(256, 512, 1024, 2048, 5120).forEach { mb ->
                    OptionRow(if (mb >= 1024) "${mb / 1024} Go" else "$mb Mo", selected = cacheMb == mb) {
                        AppSettings.setCacheMaxMb(mb)
                    }
                }
                Text(
                    "Taille appliquée au prochain démarrage de la lecture. Actuellement utilisé : ${formatBytes(cacheUsed)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                OutlinedButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            AudioCache.clear(context)
                            cacheUsed = AudioCache.usedBytes(context)
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                ) { Text("Vider le cache") }

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Section("Hors-ligne")
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Télécharger uniquement en Wi-Fi", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Évite de consommer ta data mobile",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = wifiOnly,
                        onCheckedChange = {
                            AppSettings.setDownloadWifiOnly(it)
                            // Recalcule la contrainte réseau des téléchargements déjà en attente.
                            if (offline.pendingCount > 0) Downloads.schedule(context, replace = true)
                        },
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Télécharger mes titres likés", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Chaque titre liké est téléchargé automatiquement. Désactiver n'efface rien.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = autoLikes, onCheckedChange = { AppSettings.setAutoDownloadLikes(it) })
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Enchaîner des titres proches", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Un titre lancé seul est suivi de titres de ta bibliothèque proches par le genre, l'époque, ton goût et les artistes que Deezer juge proches (il reçoit le nom de l'artiste lancé).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = similarAfterSingle, onCheckedChange = { AppSettings.setSimilarAfterSingle(it) })
                }
                OutlinedButton(onClick = onOpenDownloads, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("Gérer les téléchargements · ${formatBytes(offline.bytes)}")
                }

                if (onOpenDeezerAccount != null) {
                    OutlinedButton(onClick = onOpenDeezerAccount, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text("Importer mon compte Deezer")
                    }
                }
                OutlinedButton(onClick = onOpenTaste, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("Mes goûts (notes par artiste et genre)")
                }
                OutlinedButton(onClick = onOpenHidden, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("Titres masqués")
                }

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Section("Découvertes")
                val discovery by AppSettings.discovery.collectAsStateWithLifecycle()
                val discoveryNotify by AppSettings.discoveryNotify.collectAsStateWithLifecycle()
                val context = androidx.compose.ui.platform.LocalContext.current
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Suggestions du jour", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Chaque jour : sorties récentes de tes artistes, artistes proches et pépites peu connues, à télécharger d'un geste. " +
                                "Rien n'est téléchargé sans ton accord. Nécessite le serveur de téléchargement ; les noms de tes artistes " +
                                "préférés sont envoyés à Deezer pour trouver des artistes proches.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = discovery, onCheckedChange = { AppSettings.setDiscovery(it); io.github.inobody92.sillon.data.DiscoveryScheduler.update(context) })
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Notification quotidienne", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = discoveryNotify && discovery, enabled = discovery, onCheckedChange = { AppSettings.setDiscoveryNotify(it) })
                }

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                DownloadServerSection()

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                UpdateSection()

                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Section("Compte")
                Text(
                    "${client.creds.account} · ${client.creds.url.removePrefix("https://")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                OutlinedButton(onClick = onLogout, modifier = Modifier.padding(16.dp)) { Text("Se déconnecter") }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun OptionRow(label: String, selected: Boolean, enabled: Boolean = true, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp),
        )
    }
}

/** Réglage de la vérification de mise à jour, avec un bouton pour la lancer tout de suite. */
@Composable
private fun UpdateSection() {
    val enabled by AppSettings.checkUpdates.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    Section("Mises à jour")
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Vérifier au lancement", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Une requête anonyme vers GitHub, au plus toutes les 12 h, pour savoir si une nouvelle version existe. " +
                    "Rien n'est installé sans ta confirmation.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = enabled, onCheckedChange = { AppSettings.setCheckUpdates(it) })
    }
    OutlinedButton(
        onClick = {
            checking = true
            status = null
            scope.launch {
                status = when (val r = UpdateChecker.checkNow(context.applicationContext)) {
                    UpdateChecker.Result.UpToDate -> "Sillon est à jour (${UpdateChecker.installedVersion(context)})."
                    UpdateChecker.Result.Failed -> "Vérification impossible : GitHub est injoignable."
                    is UpdateChecker.Result.Available -> "La version ${r.release.version} est disponible."
                }
                checking = false
            }
        },
        enabled = !checking,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) { Text(if (checking) "Vérification…" else "Vérifier maintenant") }
    status?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    }
    var showNotes by remember { mutableStateOf(false) }
    TextButton(onClick = { showNotes = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Voir les nouveautés") }
    if (showNotes) {
        io.github.inobody92.sillon.ui.WhatsNewDialog(
            io.github.inobody92.sillon.data.WhatsNew.entries.take(io.github.inobody92.sillon.data.WhatsNew.MAX_SHOWN),
            onDismiss = { showNotes = false },
        )
    }
}

/** Propose d'épingler le widget de lecture sur l'écran d'accueil (Android demande la confirmation). */
@Composable
private fun WidgetSection() {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }

    // Android demande lui-même la confirmation et la place sur l'écran d'accueil.
    fun pin(receiver: Class<*>) {
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        message = if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(android.content.ComponentName(context, receiver), null, null)
            null
        } else {
            "Ton écran d'accueil ne permet pas d'ajouter un widget d'ici : appuie longuement sur l'écran d'accueil, puis Widgets, puis Sillon."
        }
    }

    Section("Widget")
    Text(
        "La pochette et les boutons de lecture directement sur l'écran d'accueil, en grand (avec le titre) ou en petit carré.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { pin(io.github.inobody92.sillon.widget.SillonWidgetReceiver::class.java) }) { Text("Ajouter 4×2") }
        OutlinedButton(onClick = { pin(io.github.inobody92.sillon.widget.SillonCompactWidgetReceiver::class.java) }) { Text("Ajouter 2×2") }
    }
    message?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    }
}
