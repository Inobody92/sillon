package io.github.inobody92.sillon.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.inobody92.sillon.data.ImportKind
import io.github.inobody92.sillon.data.PlaylistPlan
import io.github.inobody92.sillon.data.tracksToRequest

private const val PREFS = "sillon_deezer_account"
private const val KEY = "user"

/** Dernier compte saisi, pour ne pas le retaper. */
private fun storedAccount(context: Context): String =
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()

private fun rememberAccount(context: Context, id: String) {
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, id).apply()
}

/** Au-delà, le téléchargement peut durer des heures : on prévient avant. */
private const val LARGE = 300

/**
 * Importe un compte Deezer entier : titres favoris, playlists et albums favoris. Seul un profil public est lisible.
 * Ce qui manque est demandé au serveur ; chaque playlist est créée dans Audio Station quand ses titres sont arrivés.
 * Rien n'est téléchargé avant la confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeezerAccountScreen(vm: DownloadHubViewModel, onClose: () -> Unit) {
    val phase by vm.account.collectAsStateWithLifecycle()
    val error by vm.accountError.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf(storedAccount(context)) }
    val busy = phase is AccountPhase.Reading || phase is AccountPhase.Running
    // Un compte déjà lu est rouvert tel quel, sans relire Deezer : « Actualiser » le relit.
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.openSavedAccount() }
    val analyse = {
        vm.readAccount(input)
        io.github.inobody92.sillon.data.deezerUserId(input)?.let { rememberAccount(context, it) }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopAppBar(
                title = { Text("Importer mon compte Deezer") },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") } },
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (phase is AccountPhase.Idle || phase is AccountPhase.Reading) {
                    item(key = "form") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it },
                                label = { Text("Lien de ton profil ou numéro de compte") },
                                singleLine = true,
                                enabled = phase is AccountPhase.Idle,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { analyse() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(onClick = { analyse() }, enabled = phase is AccountPhase.Idle && input.isNotBlank()) {
                                Text(if (phase is AccountPhase.Reading) "Lecture…" else "Analyser")
                            }
                        }
                    }
                }
                (phase as? AccountPhase.Reading)?.let { r ->
                    item(key = "reading") { Text(r.label, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (phase is AccountPhase.Idle) {
                    item(key = "help") {
                        Text(
                            "Sans connexion à Deezer : seul un profil public est lisible. Ouvre ton profil sur deezer.com, copie l'adresse " +
                                "de la page (…/profile/123456) et rends tes favoris publics si besoin (Paramètres > Confidentialité). " +
                                "Rien n'est téléchargé avant ta confirmation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                error?.let { e -> item(key = "error") { Text(e, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) } }

                when (val p = phase) {
                    is AccountPhase.Review -> reviewItems(p, vm, busy)
                    is AccountPhase.Running -> item(key = "running") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinearProgressIndicator(progress = { if (p.total > 0) p.done.toFloat() / p.total else 0f }, modifier = Modifier.fillMaxWidth())
                            Text(
                                "${p.done} sur ${p.total} envoyés au serveur" + if (p.label.isNotBlank()) " · ${p.label}" else "",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = vm::stopAccountImport) { Text("Arrêter l'envoi") }
                        }
                    }
                    is AccountPhase.Done -> item(key = "done") {
                        val s = p.summary
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                (if (s.stopped) "Envoi arrêté. " else if (s.error != null) "Envoi interrompu. " else "Envoi terminé. ") +
                                    "${plural(s.songs, "titre")} et ${plural(s.albums, "album")} envoyés au serveur" +
                                    (if (s.refused > 0) ", ${s.refused} refusés ou déjà demandés" else "") + ". " +
                                    "Suis l'avancement dans le suivi des téléchargements : les playlists apparaîtront dans Audio Station quand " +
                                    "les titres seront arrivés (même si tu fermes l'application).",
                            )
                            OutlinedButton(onClick = vm::resetAccount) { Text("Fermer") }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.reviewItems(p: AccountPhase.Review, vm: DownloadHubViewModel, busy: Boolean) {
    val lists = p.plan.playlists.filter { it.key in p.pickedLists }
    val albums = p.plan.albums.filter { it.album.id in p.pickedAlbums }
    val nSongs = tracksToRequest(lists).size
    val nPlaylists = lists.count { it.kind == ImportKind.PLAYLIST }
    item(key = "who") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                buildString {
                    append("Compte de ${p.name}")
                    if (p.skipped > 0) append(" · ${plural(p.skipped, "playlist")} illisible${if (p.skipped > 1) "s" else ""} (privée ou supprimée)")
                },
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                "Lu sur Deezer ${io.github.inobody92.sillon.data.ageLabel(p.readAt)}. Les favoris ou playlists ajoutés depuis n'y sont pas encore.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::refreshAccount, enabled = !busy) { Text("Actualiser") }
                OutlinedButton(onClick = vm::forgetAccount, enabled = !busy) { Text("Changer de compte") }
            }
        }
    }
    if (p.plan.playlists.isNotEmpty()) item(key = "h-lists") {
        SectionHeader("Playlists", p.plan.playlists.all { it.key in p.pickedLists }, !busy, vm::setAllAccountPlaylists)
    }
    items(p.plan.playlists, key = { "pl-${it.key}" }) { plan ->
        PickRow(
            checked = plan.key in p.pickedLists,
            title = planTitle(plan),
            subtitle = "${plural(plan.tracks.size, "titre")} · ${plan.present} déjà là · ${plan.missing.size} à télécharger" +
                if (plan.kind == ImportKind.PLAYLIST && plan.name.lowercase() in p.existing) " · une playlist de ce nom existe déjà" else "",
            onToggle = { vm.toggleAccountPlaylist(plan.key) },
        )
    }
    if (p.plan.albums.isNotEmpty()) item(key = "h-albums") {
        SectionHeader("Albums favoris", p.plan.albums.all { it.album.id in p.pickedAlbums }, !busy, vm::setAllAccountAlbums)
    }
    items(p.plan.albums, key = { "al-${it.album.id}" }) { a ->
        PickRow(
            checked = a.album.id in p.pickedAlbums,
            title = a.album.title,
            subtitle = listOfNotNull(a.album.artist.ifBlank { null }, a.album.tracks?.let { plural(it, "titre") }, if (a.present) "déjà dans la bibliothèque" else null).joinToString(" · "),
            onToggle = { vm.toggleAccountAlbum(a.album.id) },
        )
    }
    item(key = "summary") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Text(
                "${plural(nSongs, "titre")} et ${plural(albums.size, "album")} seront demandés au serveur ; " +
                    "${plural(nPlaylists, "playlist")} créée${if (nPlaylists > 1) "s" else ""}" +
                    (if (lists.any { it.kind == ImportKind.LIKES }) " et les favoris ajoutés à tes titres likés" else "") +
                    " dans Audio Station, à leur arrivée.",
            )
            if (nSongs + albums.size * 10 > LARGE) {
                Text(
                    "Ça fait beaucoup : le téléchargement peut durer des heures et occuper pas mal d'espace sur le NAS. Tu peux décocher des " +
                        "éléments, et relancer l'import plus tard : ce qui est déjà là ne sera pas redemandé.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::startAccountImport, enabled = !busy && (lists.isNotEmpty() || albums.isNotEmpty())) { Text("Importer la sélection") }
                OutlinedButton(onClick = vm::resetAccount, enabled = !busy) { Text("Annuler") }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, allChecked: Boolean, enabled: Boolean, onToggleAll: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        androidx.compose.material3.TextButton(onClick = onToggleAll, enabled = enabled) { Text(if (allChecked) "Tout décocher" else "Tout cocher") }
    }
}

private fun planTitle(p: PlaylistPlan): String = when {
    p.kind == ImportKind.LIKES -> "Titres favoris → tes Titres likés"
    p.loved -> "Titres favoris → playlist « ${p.name} » (en plus)"
    else -> p.name
}

@Composable
private fun PickRow(checked: Boolean, title: String, subtitle: String, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
