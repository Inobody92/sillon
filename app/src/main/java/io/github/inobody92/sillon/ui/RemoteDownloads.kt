package io.github.inobody92.sillon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import io.github.inobody92.sillon.data.DownloadServerClient
import io.github.inobody92.sillon.data.DownloadServerException
import io.github.inobody92.sillon.data.LibraryIndex
import io.github.inobody92.sillon.data.DownloadRequest
import io.github.inobody92.sillon.data.RemoteFinished
import io.github.inobody92.sillon.data.RemoteAlbum
import io.github.inobody92.sillon.data.RemoteArtist
import io.github.inobody92.sillon.data.RemoteQueue
import io.github.inobody92.sillon.data.RemoteSong
import io.github.inobody92.sillon.data.RemoteTask
import io.github.inobody92.sillon.data.SynoClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Résultats « pas dans ta bibliothèque » proposés sous la recherche, et suivi des téléchargements demandés. */
data class DownloadHubState(
    val songs: List<RemoteSong> = emptyList(),
    val artists: List<RemoteArtist> = emptyList(),
    val albums: List<RemoteAlbum> = emptyList(),
    val searching: Boolean = false,
    val error: String? = null,
    /** Identifiants (chanson ou artiste) déjà demandés pendant cette session : le bouton devient une coche. */
    val requested: Set<String> = emptySet(),
    val queue: RemoteQueue? = null,
    val queueError: String? = null,
)

/** Un texte collé qui est un lien (vidéo ou playlist) : on propose de le télécharger tel quel. */
internal fun looksLikeLink(text: String): Boolean {
    val t = text.trim()
    return (t.startsWith("http://") || t.startsWith("https://")) && !t.contains(' ')
}

/**
 * Ne garde des résultats du serveur que ce qui manque à la bibliothèque : une chanson est « présente » si un titre
 * local a le même titre et un artiste qui correspond (l'un contient l'autre), un artiste si le nom est identique.
 */
internal fun missingFromLibrary(
    songs: List<RemoteSong>,
    artists: List<RemoteArtist>,
    localSongs: List<io.github.inobody92.sillon.data.Song>,
    localArtists: List<io.github.inobody92.sillon.data.Artist>,
    albums: List<RemoteAlbum> = emptyList(),
    localAlbums: List<io.github.inobody92.sillon.data.Album> = emptyList(),
): Triple<List<RemoteSong>, List<RemoteArtist>, List<RemoteAlbum>> {
    val norm = io.github.inobody92.sillon.data.SearchEngine.Companion::norm
    val haveAlbums = localAlbums.map { norm(it.name) to norm(it.displayArtist) }
    val missingAlbums = albums.filter { r ->
        val title = norm(r.title)
        val artist = norm(r.artist)
        haveAlbums.none { (t, a) -> t == title && (a.contains(artist) || artist.contains(a) || a.isEmpty() || artist.isEmpty()) }
    }
    val haveArtists = localArtists.map { norm(it.name) }.toSet()
    val haveSongs = localSongs.map { norm(it.title) to norm(it.artist) }
    val missingSongs = songs.filter { r ->
        val title = norm(r.title)
        val artist = norm(r.artist)
        haveSongs.none { (t, a) -> t == title && (a.contains(artist) || artist.contains(a) || a.isEmpty() || artist.isEmpty()) }
    }
    val missingArtists = artists.filter { norm(it.name) !in haveArtists }
    return Triple(missingSongs, missingArtists, missingAlbums)
}

class DownloadHubViewModel(
    private val server: DownloadServerClient,
    private val library: SynoClient,
    /** Appelé avec le numéro de chaque demande acceptée par le serveur (pour la suivre en arrière-plan). */
    private val onQueued: (Int) -> Unit = {},
    /** Mémoire des demandes, pour pouvoir relancer celles qui ont échoué ou ont été annulées. */
    private val requests: io.github.inobody92.sillon.data.DownloadRequestLog? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(DownloadHubState())
    val state: StateFlow<DownloadHubState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Téléchargements terminés déjà annoncés. Null tant que la première lecture n'a pas eu lieu (on n'annonce pas l'ancien). */
    private var seen: MutableSet<String>? = null
    private var searchJob: Job? = null

    /** Cherche chez le serveur, après une pause de frappe. Sans effet (et vide) pour un texte trop court ou un lien. */
    fun searchRemote(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < MIN_CHARS || looksLikeLink(q)) {
            _state.update { it.copy(songs = emptyList(), artists = emptyList(), albums = emptyList(), searching = false, error = null) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            _state.update { it.copy(searching = true, error = null) }
            try {
                val (songs, artists, albums) = coroutineScope {
                    val s = async { server.searchSongs(q) }
                    val a = async { server.searchArtists(q) }
                    // Un serveur sans la route des albums répond 404 : les albums sont alors simplement absents.
                    val al = async { try { server.searchAlbums(q) } catch (e: DownloadServerException) { if (e.kind == DownloadServerException.Kind.SERVER) emptyList() else throw e } }
                    Triple(s.await(), a.await(), al.await())
                }
                _state.update { it.copy(songs = songs.take(MAX_SONGS), artists = artists.take(MAX_ARTISTS), albums = albums.take(MAX_ALBUMS), searching = false) }
            } catch (e: DownloadServerException) {
                _state.update { it.copy(searching = false, songs = emptyList(), artists = emptyList(), albums = emptyList(), error = e.message) }
            }
        }
    }

    fun downloadSong(song: RemoteSong) = enqueue(DownloadRequest.Song(song.id), song.id)
    fun downloadAlbum(album: RemoteAlbum) = enqueue(DownloadRequest.Album(album.id), album.id)
    fun downloadArtist(artist: RemoteArtist, count: Int) = enqueue(DownloadRequest.Artist(artist.id, count), artist.id)
    fun downloadLink(url: String) = enqueue(DownloadRequest.Link(url.trim()), url.trim())

    /** Vrai si on se souvient de la demande derrière [finished] et qu'elle n'a pas abouti : un « Réessayer » a un sens. */
    fun canRetry(finished: RemoteFinished): Boolean =
        finished.status != "termine" && requests?.find(finished.number, finished.name) != null

    fun retry(finished: RemoteFinished) {
        val request = requests?.find(finished.number, finished.name) ?: return
        enqueue(request, key = null, replacing = finished.number)
    }

    private fun enqueue(request: DownloadRequest, key: String?, replacing: Int? = null) {
        viewModelScope.launch {
            try {
                val task = when (request) {
                    is DownloadRequest.Song -> server.downloadSong(request.id)
                    is DownloadRequest.Album -> server.downloadAlbum(request.id)
                    is DownloadRequest.Artist -> server.downloadArtist(request.id, request.count)
                    is DownloadRequest.Link -> server.downloadLink(request.url)
                }
                requests?.remember(task.number, task.name, request)
                // L'ancienne tentative est remplacée par la nouvelle : plus de bouton ni de bandeau pour elle.
                replacing?.let { requests?.forget(it) }
                if (key != null) _state.update { it.copy(requested = it.requested + key) }
                onQueued(task.number)
                _messages.emit(
                    if (task.position == 0) "Téléchargement lancé : ${task.name}"
                    else "Ajouté à la file (position ${task.position}) : ${task.name}",
                )
                refreshQueue()
            } catch (e: DownloadServerException) {
                _messages.emit(e.message ?: "Échec de la demande")
            }
        }
    }

    fun cancel(task: RemoteTask) {
        viewModelScope.launch {
            try {
                _messages.emit(server.cancel(task.number).ifBlank { "Annulation demandée" })
                refreshQueue()
            } catch (e: DownloadServerException) {
                _messages.emit(e.message ?: "Annulation impossible")
            }
        }
    }

    suspend fun refreshQueue() {
        try {
            val queue = server.queue()
            announceFinished(queue)
            _state.update { it.copy(queue = queue, queueError = null) }
        } catch (e: DownloadServerException) {
            _state.update { it.copy(queueError = e.message) }
        }
    }

    private fun announceFinished(queue: RemoteQueue) {
        val keys = queue.finished.associateBy { "${it.number}@${it.finishedAt}" }
        val known = seen
        if (known == null) {
            seen = keys.keys.toMutableSet()
            return
        }
        var gotMusic = false
        keys.forEach { (key, f) ->
            if (!known.add(key)) return@forEach
            _messages.tryEmit(
                when (f.status) {
                    "echec" -> "Échec : ${f.name}" + (f.error?.let { " ($it)" } ?: "")
                    "annule" -> "Annulé : ${f.name}"
                    else -> if (f.downloaded > 0) "Terminé : ${f.name} · ${plural(f.downloaded, "titre")}" else "${f.name} : déjà dans la bibliothèque"
                },
            )
            if (f.downloaded > 0) gotMusic = true
        }
        if (gotMusic) scheduleLibraryRefresh()
    }

    /** Le NAS indexe les nouveaux fichiers avec un peu de retard : on revérifie la bibliothèque deux fois. */
    private fun scheduleLibraryRefresh() {
        viewModelScope.launch {
            delay(30_000)
            LibraryIndex.ensure(library)
            delay(120_000)
            LibraryIndex.ensure(library)
        }
    }

    private companion object {
        const val MIN_CHARS = 2
        const val DEBOUNCE_MS = 600L
        const val MAX_SONGS = 6
        const val MAX_ARTISTS = 3
        const val MAX_ALBUMS = 4
    }
}

internal fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

/** Résultats du serveur, présentés dans la liste de recherche sous les résultats de la bibliothèque. */
internal fun androidx.compose.foundation.lazy.LazyListScope.remoteResults(
    songs: List<RemoteSong>,
    artists: List<RemoteArtist>,
    albums: List<RemoteAlbum>,
    requested: Set<String>,
    imageLoader: ImageLoader,
    onDownloadSong: (RemoteSong) -> Unit,
    onDownloadAlbum: (RemoteAlbum) -> Unit,
    onChooseArtist: (RemoteArtist) -> Unit,
) {
    if (artists.isNotEmpty()) {
        items(artists, key = { "r-artist-${it.id}" }) { ArtistResult(it, imageLoader, it.id in requested) { onChooseArtist(it) } }
    }
    if (albums.isNotEmpty()) {
        items(albums, key = { "r-album-${it.id}" }) { AlbumResult(it, imageLoader, it.id in requested) { onDownloadAlbum(it) } }
    }
    if (songs.isNotEmpty()) {
        items(songs, key = { "r-song-${it.id}" }) { SongResult(it, imageLoader, it.id in requested) { onDownloadSong(it) } }
    }
}

/** Choix du périmètre quand on télécharge un artiste. */
@Composable
internal fun ArtistDownloadDialog(artist: RemoteArtist, onDismiss: () -> Unit, onChoose: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(artist.name) },
        text = { Text("Les titres déjà présents dans la bibliothèque sont sautés.") },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { onChoose(0) }) { Text("Toute la discographie") }
                TextButton(onClick = { onChoose(10) }) { Text("Les 10 titres les plus populaires") }
                TextButton(onClick = onDismiss) { Text("Annuler") }
            }
        },
    )
}

/** Bandeau « N téléchargements en cours » ; toucher ouvre le suivi détaillé. */
@Composable
internal fun QueueBanner(state: DownloadHubState, onOpenProgress: () -> Unit) {
    val tasks = state.queue?.tasks.orEmpty()
    if (state.queueError != null) {
        Text(
            "Suivi indisponible : ${state.queueError}",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(16.dp),
        )
        return
    }
    if (tasks.isEmpty()) return
    val running = tasks.firstOrNull { it.running }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable(onClick = onOpenProgress)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Downloading, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(
                    if (tasks.size == 1) "1 téléchargement en cours" else "${tasks.size} téléchargements (en cours ou en attente)",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    running?.let { "${it.name} · ${it.percent.toInt()} %" } ?: "En attente de démarrage",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("Suivi", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Échec d'une demande lancée depuis l'application : la raison et un « Réessayer », sans ouvrir le suivi. */
@Composable
internal fun FailureCard(f: RemoteFinished, onRetry: () -> Unit, onOpenProgress: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Échec : ${f.name}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                f.error ?: "Le serveur n'a pas donné de raison.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRetry) { Text("Réessayer") }
                TextButton(onClick = onOpenProgress) { Text("Voir le suivi") }
            }
        }
    }
}

@Composable
private fun SongResult(song: RemoteSong, imageLoader: ImageLoader, requested: Boolean, onDownload: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !requested, onClick = onDownload).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(song.cover, imageLoader, null, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(song.artist, song.album.ifBlank { null }, song.durationSec?.let { formatTime(it * 1000L) }, song.fans?.let { fansLabel(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onDownload, enabled = !requested) {
            Icon(if (requested) Icons.Filled.Check else Icons.Filled.Download, contentDescription = if (requested) "Demandé" else "Télécharger ${song.title}")
        }
    }
}

@Composable
private fun AlbumResult(album: RemoteAlbum, imageLoader: ImageLoader, requested: Boolean, onDownload: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !requested, onClick = onDownload).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(album.cover, imageLoader, null, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f)) {
            Text(album.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull("Album", album.artist.ifBlank { null }, album.year, album.tracks?.let { "$it titres" }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onDownload, enabled = !requested) {
            Icon(if (requested) Icons.Filled.Check else Icons.Filled.Download, contentDescription = if (requested) "Demandé" else "Télécharger l'album ${album.title}")
        }
    }
}

@Composable
private fun ArtistResult(artist: RemoteArtist, imageLoader: ImageLoader, requested: Boolean, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !requested, onClick = onChoose).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(artist.photo, imageLoader, null, Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)))
        Column(Modifier.weight(1f)) {
            Text(artist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    if (artist.isGroup) "Groupe" else artist.realName,
                    artist.albums?.let { "$it album" + if (it > 1) "s" else "" },
                    artist.tracks?.let { "~$it titres" },
                    artist.fans?.let { fansLabel(it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onChoose, enabled = !requested) {
            Icon(if (requested) Icons.Filled.Check else Icons.Filled.Download, contentDescription = if (requested) "Demandé" else "Télécharger ${artist.name}")
        }
    }
}

private fun fansLabel(n: Long): String = when {
    n >= 1_000_000 -> "%.1f M fans".format(n / 1_000_000.0).replace(".0", "").replace('.', ',')
    n >= 1_000 -> "${n / 1_000} k fans"
    else -> "$n fans"
}
