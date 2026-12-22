package io.github.inobody92.sillon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.History
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import io.github.inobody92.sillon.data.SearchHistory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import io.github.inobody92.sillon.data.Album
import io.github.inobody92.sillon.data.Artist
import io.github.inobody92.sillon.data.LibraryIndex
import io.github.inobody92.sillon.data.RemoteArtist
import io.github.inobody92.sillon.data.deezerPlaylistId
import io.github.inobody92.sillon.data.Song
import io.github.inobody92.sillon.data.MusicSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SearchState(
    val query: String = "",
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val songs: List<Song> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
) {
    val hasResults get() = artists.isNotEmpty() || albums.isNotEmpty() || songs.isNotEmpty()
}

class SearchViewModel(private val client: MusicSource) : ViewModel() {

    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        // Dès que l'index devient prêt, on relance la recherche en cours avec la version souple.
        viewModelScope.launch {
            LibraryIndex.state.map { it.ready }.distinctUntilChanged().collect { ready ->
                if (ready && _state.value.query.isNotBlank()) onQueryChange(_state.value.query)
            }
        }
    }

    /**
     * Recherche locale instantanée si l'index est prêt (souple : accents, fautes de frappe, plusieurs champs).
     * Sinon, repli sur la recherche du NAS, après une courte pause de frappe pour ne pas l'interroger à chaque lettre.
     */
    fun onQueryChange(query: String) {
        _state.value = _state.value.copy(query = query)
        job?.cancel()
        if (query.isBlank()) {
            _state.value = SearchState(query = query)
            return
        }
        job = viewModelScope.launch {
            if (LibraryIndex.isReady) {
                val r = withContext(Dispatchers.Default) { LibraryIndex.search(query) }
                _state.value = _state.value.copy(artists = r.artists, albums = r.albums, songs = r.songs, loading = false, error = null)
                return@launch
            }
            if (query.trim().length < MIN_CHARS) {
                _state.value = SearchState(query = query)
                return@launch
            }
            delay(DEBOUNCE_MS)
            _state.value = _state.value.copy(loading = true, error = null)
            val q = query.trim()
            try {
                // Les trois requêtes sont lancées en parallèle.
                val results = coroutineScope {
                    val ar = async { client.artists(0, MAX_ARTISTS, filter = q) }
                    val a = async { client.albums(0, MAX_ALBUMS, filter = q) }
                    val t = async { client.searchSongs(q, MAX_SONGS) }
                    Triple(ar.await(), a.await(), t.await())
                }
                _state.value = _state.value.copy(
                    artists = results.first,
                    albums = results.second.filterNot { io.github.inobody92.sillon.data.isTempDownloadAlbum(it.name) },
                    songs = results.third,
                    loading = false,
                )
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: "Erreur de recherche")
            }
        }
    }

    private companion object {
        const val MIN_CHARS = 2
        const val DEBOUNCE_MS = 350L
        const val MAX_ARTISTS = 10
        const val MAX_ALBUMS = 30
        const val MAX_SONGS = 50
    }
}

@Composable
fun SearchScreen(
    vm: SearchViewModel,
    client: MusicSource,
    imageLoader: ImageLoader,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (String) -> Unit,
    onPlaySong: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    /** Null quand aucun serveur de téléchargement n'est configuré : la recherche reste purement locale. */
    hub: DownloadHubViewModel? = null,
    onOpenProgress: () -> Unit = {},
    pollQueue: Boolean = true,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val index by LibraryIndex.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { SearchHistory.init(context) }
    val history by SearchHistory.items.collectAsStateWithLifecycle()
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    // Une recherche entre dans l'historique quand on la valide au clavier ou qu'on ouvre l'un de ses résultats.
    val recordSearch = { SearchHistory.record(state.query) }
    val emptyHub = remember { MutableStateFlow(DownloadHubState()) }
    val remote by (hub?.state ?: emptyHub).collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf<RemoteArtist?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Le serveur est interrogé (avec une pause de frappe) en même temps que la bibliothèque.
    LaunchedEffect(hub, state.query) { hub?.searchRemote(state.query) }
    // La file de téléchargement est relue toutes les 2,5 s tant que cet écran est visible.
    LaunchedEffect(hub, lifecycle, pollQueue) {
        if (hub == null || !pollQueue) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                hub.refreshQueue()
                delay(2_500)
            }
        }
    }
    val link = hub != null && looksLikeLink(state.query) && deezerPlaylistId(state.query) == null
    val (missingSongs, missingArtists, missingAlbums) = remember(remote.songs, remote.artists, remote.albums, state.songs, state.artists, state.albums) {
        missingFromLibrary(remote.songs, remote.artists, state.songs, state.artists, remote.albums, state.albums)
    }
    val hasRemote = missingSongs.isNotEmpty() || missingArtists.isNotEmpty() || missingAlbums.isNotEmpty() || remote.playlists.isNotEmpty() || link

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::onQueryChange,
                placeholder = { Text("Artiste, album, titre…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { vm.onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Effacer")
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { recordSearch(); focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(16.dp).onFocusChanged { focused = it.isFocused },
            )
            if (index.building && !index.ready) {
                Text(
                    "Indexation de ta bibliothèque… la recherche sera ensuite instantanée et plus souple.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                )
            }
            Box(Modifier.fillMaxSize()) {
                when {
                    // Champ touché et vide : les dernières recherches.
                    focused && state.query.isBlank() && history.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                        item(key = "h-history") { SectionTitle("Recherches récentes") }
                        items(history, key = { "hist/$it" }) { q ->
                            Row(
                                Modifier.fillMaxWidth().clickable { vm.onQueryChange(q) }.padding(start = 16.dp, top = 2.dp, bottom = 2.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(q, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                IconButton(onClick = { SearchHistory.remove(q) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Retirer « $q » de l'historique", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    state.error != null -> Text(
                        state.error!!,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.TopCenter).padding(24.dp),
                    )
                    state.loading && !state.hasResults && !hasRemote -> CircularProgressIndicator(Modifier.align(Alignment.TopCenter))
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        // Échecs de demandes lancées depuis l'application et encore relançables.
                        val failed = remote.queue?.finished.orEmpty().filter { it.status == "echec" && hub?.canRetry(it) == true }
                        items(failed, key = { "failed-${it.number}@${it.finishedAt}" }) { f ->
                            FailureCard(f, onRetry = { hub?.retry(f) }, onOpenProgress = onOpenProgress)
                        }
                        item(key = "queue-banner") { QueueBanner(remote, onOpenProgress) }
                        if (state.query.isNotBlank() && !state.loading && !state.hasResults && !hasRemote && !remote.searching) {
                            item(key = "none") {
                                Text(
                                    "Aucun résultat pour « ${state.query.trim()} »",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(24.dp),
                                )
                            }
                        }
                        if (state.artists.isNotEmpty()) {
                            item(key = "h-artists") { SectionTitle("Artistes") }
                            items(state.artists, key = { "ar/${it.name}" }) { artist ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { recordSearch(); onOpenArtist(artist.name) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(artist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (state.albums.isNotEmpty()) {
                            item(key = "h-albums") { SectionTitle("Albums") }
                            items(state.albums, key = { "a/${it.albumArtist}/${it.name}" }) { album ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { recordSearch(); onOpenAlbum(album) }
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CoverImage(
                                        url = client.coverUrl(album, withSid = true),
                                        imageLoader = imageLoader,
                                        contentDescription = null,
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(album.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            album.displayArtist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        if (state.songs.isNotEmpty()) {
                            item(key = "h-songs") { SectionTitle("Titres") }
                            items(state.songs, key = { "s/${it.id}" }) { song ->
                                SongSearchRow(
                                    song, client, imageLoader,
                                    onClick = { recordSearch(); onPlaySong(song) },
                                    onPlayNext = { onPlayNext(song) },
                                    onAddToQueue = { onAddToQueue(song) },
                                    onAddToPlaylist = { onAddToPlaylist(song) },
                                )
                            }
                        }
                        if (link) {
                            item(key = "h-link") { SectionTitle("Lien") }
                            item(key = "link") {
                                val url = state.query.trim()
                                val done = url in remote.requested
                                Row(
                                    Modifier.fillMaxWidth().clickable(enabled = !done) { hub?.downloadLink(url) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Icon(if (done) Icons.Filled.Check else Icons.Filled.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        if (done) "Lien envoyé au serveur" else "Télécharger ce lien dans ta bibliothèque",
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                }
                            }
                        }
                        if (hub != null && !link && state.query.trim().length >= 2 && (hasRemote || remote.searching || remote.error != null)) {
                            item(key = "h-remote") {
                                SectionTitle(if (state.hasResults) "Pas dans ta bibliothèque ? Télécharge-le" else "Pas dans ta bibliothèque : télécharge-le")
                            }
                            if (remote.searching && !hasRemote) item(key = "remote-searching") {
                                Text("Recherche en ligne…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                            }
                            remote.error?.let { e ->
                                item(key = "remote-error") {
                                    Text("Recherche en ligne impossible : $e", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                }
                            }
                            remoteResults(missingSongs, missingArtists, missingAlbums, remote.playlists, remote.requested, imageLoader, onImportPlaylist = { hub.planPlaylist(it) }, onDownloadSong = { hub.downloadSong(it) }, onDownloadAlbum = { hub.downloadAlbum(it) }, onChooseArtist = { choosing = it })
                        }
                    }
                }
            }
        }
    }

    if (remote.planning) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Lecture de la playlist…") },
        )
    }
    remote.plan?.let { plan -> ImportPlanDialog(plan, onDismiss = { hub?.dismissPlan() }, onConfirm = { hub?.confirmPlan() }) }
    choosing?.let { artist ->
        ArtistDownloadDialog(
            artist,
            onDismiss = { choosing = null },
            onChoose = { count -> choosing = null; hub?.downloadArtist(artist, count) },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SongSearchRow(
    song: Song,
    client: MusicSource,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(
            url = client.songCoverUrl(song.id, withSid = true),
            imageLoader = imageLoader,
            contentDescription = null,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
        )
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LikeButton(song.id, client)
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Options") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Lire ensuite") }, onClick = { menu = false; onPlayNext() })
                DropdownMenuItem(text = { Text("Ajouter à la file") }, onClick = { menu = false; onAddToQueue() })
                DropdownMenuItem(text = { Text("Ajouter à une playlist") }, onClick = { menu = false; onAddToPlaylist() })
                HideMenuItem(song.id, client) { menu = false }
            }
        }
    }
}
