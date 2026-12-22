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
import io.github.inobody92.sillon.data.DeezerSource
import io.github.inobody92.sillon.data.DownloadRequest
import io.github.inobody92.sillon.data.AccountPlan
import io.github.inobody92.sillon.data.AccountRunSummary
import io.github.inobody92.sillon.data.AccountData
import io.github.inobody92.sillon.data.ACCOUNT_MAX_TRACKS
import io.github.inobody92.sillon.data.DownloadSender
import io.github.inobody92.sillon.data.DzPlaylist
import io.github.inobody92.sillon.data.ImportKind
import io.github.inobody92.sillon.data.Likes
import io.github.inobody92.sillon.data.QueuedTask
import io.github.inobody92.sillon.data.defaultAlbumPicks
import io.github.inobody92.sillon.data.defaultPlaylistPicks
import io.github.inobody92.sillon.data.deezerUserId
import io.github.inobody92.sillon.data.planAccount
import io.github.inobody92.sillon.data.runAccountImport
import io.github.inobody92.sillon.data.tracksToRequest
import io.github.inobody92.sillon.data.user
import io.github.inobody92.sillon.data.userAlbums
import io.github.inobody92.sillon.data.userLovedTracks
import io.github.inobody92.sillon.data.userPlaylists
import io.github.inobody92.sillon.data.DzTrack
import io.github.inobody92.sillon.data.PendingImport
import io.github.inobody92.sillon.data.PlaylistImports
import io.github.inobody92.sillon.data.deezerPlaylistId
import io.github.inobody92.sillon.data.matchPlaylist
import io.github.inobody92.sillon.data.playlistInfo
import io.github.inobody92.sillon.data.playlistTracks
import io.github.inobody92.sillon.data.searchPlaylists
import io.github.inobody92.sillon.data.RemoteFinished
import io.github.inobody92.sillon.data.RemoteAlbum
import io.github.inobody92.sillon.data.RemoteArtist
import io.github.inobody92.sillon.data.RemoteQueue
import io.github.inobody92.sillon.data.RemoteSong
import io.github.inobody92.sillon.data.RemoteTask
import io.github.inobody92.sillon.data.MusicSource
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Résultats « pas dans ta bibliothèque » proposés sous la recherche, et suivi des téléchargements demandés. */
data class DownloadHubState(
    val songs: List<RemoteSong> = emptyList(),
    val artists: List<RemoteArtist> = emptyList(),
    val albums: List<RemoteAlbum> = emptyList(),
    /** Playlists Deezer trouvées (ou celle d'un lien collé) : importables dans la bibliothèque. */
    val playlists: List<DzPlaylist> = emptyList(),
    /** Playlist en cours d'examen avant import ([planning]) puis en attente de confirmation ([plan]). */
    val planning: Boolean = false,
    val plan: ImportPlan? = null,
    val searching: Boolean = false,
    val error: String? = null,
    /** Identifiants (chanson ou artiste) déjà demandés pendant cette session : le bouton devient une coche. */
    val requested: Set<String> = emptySet(),
    val queue: RemoteQueue? = null,
    val queueError: String? = null,
)

/** Ce qu'importer une playlist va faire : titres déjà présents (dans l'ordre) et titres à télécharger. */
data class ImportPlan(val name: String, val tracks: List<DzTrack>, val presentIds: List<String>, val missing: List<DzTrack>)

/** Où en est l'import d'un compte Deezer entier (écran « Importer mon compte Deezer »). */
sealed interface AccountPhase {
    data object Idle : AccountPhase
    data class Reading(val label: String) : AccountPhase
    data class Review(
        val name: String,
        val plan: AccountPlan,
        /** Playlists dont la lecture a échoué (privées ou supprimées). */
        val skipped: Int,
        /** Noms (en minuscules) des playlists déjà présentes dans Audio Station. */
        val existing: Set<String>,
        val pickedLists: Set<String>,
        val pickedAlbums: Set<String>,
        /** Quand Deezer a été lu pour la dernière fois (0 : à l'instant). */
        val readAt: Long = 0,
    ) : AccountPhase
    data class Running(val done: Int, val total: Int, val label: String) : AccountPhase
    data class Done(val summary: AccountRunSummary) : AccountPhase
}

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
    private val library: MusicSource,
    /** Appelé avec le numéro de chaque demande acceptée par le serveur (pour la suivre en arrière-plan). */
    private val onQueued: (Int) -> Unit = {},
    /** Mémoire des demandes, pour pouvoir relancer celles qui ont échoué ou ont été annulées. */
    private val requests: io.github.inobody92.sillon.data.DownloadRequestLog? = null,
    /** Playlists Deezer (recherche, titres). Null : pas d'import de playlist. */
    private val deezer: DeezerSource? = null,
    private val imports: PlaylistImports? = null,
    /** Compte Deezer déjà lu, pour ne pas le relire à chaque import. */
    private val accountCache: io.github.inobody92.sillon.data.AccountCache? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(DownloadHubState())
    val state: StateFlow<DownloadHubState> = _state.asStateFlow()

    private val _account = MutableStateFlow<AccountPhase>(AccountPhase.Idle)
    val account: StateFlow<AccountPhase> = _account.asStateFlow()
    private val _accountError = MutableStateFlow<String?>(null)
    val accountError: StateFlow<String?> = _accountError.asStateFlow()
    private var stopAccount = false

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Téléchargements terminés déjà annoncés. Null tant que la première lecture n'a pas eu lieu (on n'annonce pas l'ancien). */
    private var seen: MutableSet<String>? = null
    private var searchJob: Job? = null
    private var finalizer: Job? = null

    init {
        if (imports?.all()?.isNotEmpty() == true) startFinalizer()
    }

    /** Cherche chez le serveur, après une pause de frappe. Sans effet (et vide) pour un texte trop court ou un lien. */
    fun searchRemote(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < MIN_CHARS || looksLikeLink(q)) {
            _state.update { it.copy(songs = emptyList(), artists = emptyList(), albums = emptyList(), playlists = emptyList(), searching = false, error = null) }
            if (deezer != null) deezerPlaylistId(q)?.let { id -> viewModelScope.launch { linkedPlaylist(id) } }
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
                val playlists = deezer?.let { d -> try { d.searchPlaylists(q) } catch (_: Exception) { emptyList() } }.orEmpty()
                _state.update { it.copy(songs = songs.take(MAX_SONGS), artists = artists.take(MAX_ARTISTS), albums = albums.take(MAX_ALBUMS), playlists = playlists, searching = false) }
            } catch (e: DownloadServerException) {
                _state.update { it.copy(searching = false, songs = emptyList(), artists = emptyList(), albums = emptyList(), playlists = emptyList(), error = e.message) }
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

    private suspend fun linkedPlaylist(id: String) {
        val info = try { deezer?.playlistInfo(id) } catch (_: Exception) { null }
        _state.update { it.copy(playlists = listOfNotNull(info)) }
    }

    /** Examine une playlist Deezer : lit ses titres et les compare à la bibliothèque, avant de demander confirmation. */
    fun planPlaylist(playlist: DzPlaylist) {
        val d = deezer ?: return
        if (_state.value.planning) return
        _state.update { it.copy(planning = true) }
        viewModelScope.launch {
            try {
                val tracks = d.playlistTracks(playlist.id)
                if (tracks.isEmpty()) {
                    _messages.emit("Cette playlist ne contient aucun titre téléchargeable")
                    _state.update { it.copy(planning = false) }
                    return@launch
                }
                val match = matchPlaylist(tracks, LibraryIndex.allSongs())
                _state.update { it.copy(planning = false, plan = ImportPlan(playlist.title, tracks, match.songIds, match.missing)) }
            } catch (e: Exception) {
                _state.update { it.copy(planning = false) }
                _messages.emit("Playlist illisible : ${e.message ?: "Deezer injoignable"}")
            }
        }
    }

    fun dismissPlan() = _state.update { it.copy(plan = null) }

    /** Demande au serveur les titres manquants, puis crée la playlist dès que tout est arrivé (voir [startFinalizer]). */
    fun confirmPlan() {
        val plan = _state.value.plan ?: return
        _state.update { it.copy(plan = null) }
        viewModelScope.launch {
            var sent = 0
            var refused = 0
            var aborted: String? = null
            // L'importation est enregistrée d'abord : même si l'application se ferme en cours d'envoi, la playlist sera créée.
            var pending = PendingImport(plan.name, plan.tracks, System.currentTimeMillis())
            imports?.add(pending)
            for (t in plan.missing) {
                try {
                    val task = server.downloadSong(t.id)
                    requests?.remember(task.number, task.name, DownloadRequest.Song(t.id))
                    // Les numéros de tâche permettent de savoir quand le serveur en a fini avec cette importation.
                    pending = pending.copy(taskNumbers = pending.taskNumbers + task.number)
                    imports?.add(pending)
                    sent++
                } catch (e: DownloadServerException) {
                    // « Déjà en cours » ou titre introuvable : on passe au suivant ; réseau ou jeton : on arrête.
                    if (e.kind == DownloadServerException.Kind.SERVER) refused++ else { aborted = e.message; break }
                }
                delay(150)
            }
            if (aborted != null) {
                imports?.remove(pending)
                _messages.emit("Import interrompu : $aborted")
                return@launch
            }
            _messages.emit(
                if (plan.missing.isEmpty()) "Création de la playlist « ${plan.name} »…"
                else "« ${plan.name} » : ${plural(sent, "titre")} envoyé${if (sent > 1) "s" else ""} au serveur" +
                    (if (refused > 0) " (${refused} déjà demandé${if (refused > 1) "s" else ""} ou refusé${if (refused > 1) "s" else ""})" else "") +
                    ". La playlist sera créée à leur arrivée.",
            )
            refreshQueue()
            startFinalizer()
        }
    }

    /** Lit un compte Deezer public (favoris, playlists, albums) et prépare le plan, sans rien télécharger. */
    fun readAccount(input: String) {
        val d = deezer ?: return
        if (_account.value is AccountPhase.Reading) return
        _accountError.value = null
        val id = deezerUserId(input)
        if (id == null) {
            _accountError.value = "Colle le lien de ton profil Deezer (https://www.deezer.com/fr/profile/…) ou ton numéro de compte."
            return
        }
        viewModelScope.launch {
            try {
                _account.value = AccountPhase.Reading("Compte…")
                val user = d.user(id)
                _account.value = AccountPhase.Reading("Playlists…")
                val lists = d.userPlaylists(id)
                val lovedList = lists.firstOrNull { it.loved }
                _account.value = AccountPhase.Reading("Titres favoris…")
                val loved = try {
                    if (lovedList != null) d.playlistTracks(lovedList.id, ACCOUNT_MAX_TRACKS) else d.userLovedTracks(id)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() } // favoris privés
                val others = lists.filter { !it.loved && (it.trackCount ?: 1) > 0 }
                val playlists = ArrayList<Pair<DzPlaylist, List<DzTrack>>>()
                var skipped = 0
                for ((i, info) in others.withIndex()) {
                    _account.value = AccountPhase.Reading("Playlist ${i + 1} sur ${others.size} : ${info.title}")
                    try { playlists += info to d.playlistTracks(info.id, ACCOUNT_MAX_TRACKS) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { skipped++ }
                }
                _account.value = AccountPhase.Reading("Albums favoris…")
                val albums = try { d.userAlbums(id) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
                val saved = io.github.inobody92.sillon.data.SavedAccount(id, user.name, System.currentTimeMillis(), skipped, AccountData(loved, playlists, albums))
                // Rien à garder si le compte est vide (profil privé) : on relira à la prochaine tentative.
                if (loved.isNotEmpty() || playlists.isNotEmpty() || albums.isNotEmpty()) accountCache?.save(saved)
                showSaved(saved)
                if (_account.value.let { it is AccountPhase.Review && it.plan.playlists.isEmpty() && it.plan.albums.isEmpty() }) {
                    _accountError.value = "Rien à importer : ce compte n'a aucun favori ni playlist visible. Les favoris doivent être rendus publics dans les paramètres de confidentialité de Deezer."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _account.value = AccountPhase.Idle
                _accountError.value = "${e.message ?: "Deezer injoignable"}. Le profil et les favoris doivent être publics (Deezer > Paramètres > Confidentialité)."
            }
        }
    }

    /** Affiche le compte [saved] : ce qui est déjà dans la bibliothèque est recalculé maintenant, Deezer n'est pas relu. */
    private suspend fun showSaved(saved: io.github.inobody92.sillon.data.SavedAccount) {
        LibraryIndex.ensure(library)
        // L'index se charge depuis le disque au démarrage : sans lui, tout paraîtrait « à télécharger ».
        kotlinx.coroutines.withTimeoutOrNull(8_000) { LibraryIndex.state.first { it.ready } }
        // Des milliers de comparaisons : jamais sur le thread principal (viewModelScope), sinon l'app ne répond plus.
        val songs = LibraryIndex.allSongs()
        val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { planAccount(saved.data, songs) }
        val existing = try { library.playlists().map { it.name.lowercase() }.toSet() } catch (_: Exception) { emptySet() }
        _account.value = AccountPhase.Review(
            saved.name, plan, saved.skipped, existing, defaultPlaylistPicks(plan, existing), defaultAlbumPicks(plan), saved.readAt,
        )
    }

    /** Le compte déjà lu, s'il y en a un : affiché sans relire Deezer. Faux s'il n'y en a pas. */
    fun openSavedAccount(): Boolean {
        val saved = accountCache?.load() ?: return false
        if (_account.value !is AccountPhase.Idle) return true
        viewModelScope.launch { showSaved(saved) }
        return true
    }

    /** Le compte retenu (pour afficher son numéro dans le formulaire), s'il y en a un. */
    fun savedAccountId(): String? = accountCache?.load()?.userId

    /** Relit Deezer pour le compte retenu (bouton « Actualiser »). */
    fun refreshAccount() {
        val id = accountCache?.load()?.userId ?: return
        readAccount(id)
    }

    /** Oublie le compte retenu : le formulaire revient. */
    fun forgetAccount() {
        if (_account.value is AccountPhase.Running || _account.value is AccountPhase.Reading) return
        accountCache?.clear()
        _account.value = AccountPhase.Idle
        _accountError.value = null
    }

    fun toggleAccountPlaylist(key: String) = _account.update { p ->
        if (p is AccountPhase.Review) p.copy(pickedLists = if (key in p.pickedLists) p.pickedLists - key else p.pickedLists + key) else p
    }

    /** Coche toutes les playlists du compte, ou les décoche si elles le sont déjà toutes. */
    fun setAllAccountPlaylists() = _account.update { p ->
        if (p is AccountPhase.Review) {
            val all = p.plan.playlists.map { it.key }.toSet()
            p.copy(pickedLists = if (p.pickedLists.containsAll(all)) emptySet() else all)
        } else p
    }

    /** Idem pour les albums favoris. */
    fun setAllAccountAlbums() = _account.update { p ->
        if (p is AccountPhase.Review) {
            val all = p.plan.albums.map { it.album.id }.toSet()
            p.copy(pickedAlbums = if (p.pickedAlbums.containsAll(all)) emptySet() else all)
        } else p
    }

    fun toggleAccountAlbum(id: String) = _account.update { p ->
        if (p is AccountPhase.Review) p.copy(pickedAlbums = if (id in p.pickedAlbums) p.pickedAlbums - id else p.pickedAlbums + id) else p
    }

    fun resetAccount() {
        if (_account.value is AccountPhase.Running || _account.value is AccountPhase.Reading) return
        _accountError.value = null
        // Un compte retenu : on y revient (recalculé), sans relire Deezer ; sinon le formulaire.
        val saved = accountCache?.load()
        if (saved != null) viewModelScope.launch { showSaved(saved) } else _account.value = AccountPhase.Idle
    }

    fun stopAccountImport() { stopAccount = true }

    /** Envoie la sélection au serveur ; les playlists sont créées à l'arrivée des titres (voir [startFinalizer]). */
    fun startAccountImport() {
        val review = _account.value as? AccountPhase.Review ?: return
        val lists = review.plan.playlists.filter { it.key in review.pickedLists }
        val albums = review.plan.albums.filter { it.album.id in review.pickedAlbums }.map { it.album }
        stopAccount = false
        _account.value = AccountPhase.Running(0, albums.size + tracksToRequest(lists).size, "")
        viewModelScope.launch {
            val summary = runAccountImport(
                playlists = lists,
                albums = albums,
                sender = object : DownloadSender {
                    override suspend fun song(id: String): QueuedTask = server.downloadSong(id)
                    override suspend fun album(id: String): QueuedTask = server.downloadAlbum(id)
                },
                store = imports,
                shouldStop = { stopAccount },
                onSent = { n, name, request ->
                    requests?.remember(n, name, request)
                    onQueued(n)
                },
                onProgress = { p -> _account.value = AccountPhase.Running(p.done, p.total, p.label) },
            )
            summary.error?.let { _messages.emit("Import interrompu : $it") }
            refreshQueue()
            startFinalizer()
            _account.value = AccountPhase.Done(summary)
        }
    }

    private fun startFinalizer() {
        if (finalizer?.isActive == true) return
        finalizer = viewModelScope.launch {
            while (true) {
                val store = imports ?: return@launch
                val items = store.all()
                if (items.isEmpty()) return@launch
                refreshQueue()
                LibraryIndex.ensure(library)
                val queue = _state.value.queue
                val idle = queue?.tasks?.isEmpty() == true
                val active = queue?.tasks?.map { it.number }?.toSet()
                val now = System.currentTimeMillis()
                settledSince.keys.retainAll(items.map { it.key() }.toSet())
                for (item in items) {
                    // Importation dont le serveur a traité toutes les tâches : la playlist n'a plus de raison d'attendre
                    // (hors le retard d'indexation du NAS), même si d'autres téléchargements occupent encore la file.
                    val settled = active != null && item.taskNumbers.isNotEmpty() && item.taskNumbers.none { it in active }
                    if (settled) settledSince.getOrPut(item.key()) { now } else settledSince.remove(item.key())
                    finalizeImport(store, item, idle, settledFor = settledSince[item.key()]?.let { now - it })
                }
                delay(FINALIZE_EVERY_MS)
            }
        }
    }

    private fun PendingImport.key() = "${kind.name}:$name@$requestedAt"

    /** Depuis quand (ms) le serveur a fini de traiter une importation ; absent tant que des tâches sont en cours. */
    private val settledSince = mutableMapOf<String, Long>()

    private suspend fun finalizeImport(store: PlaylistImports, item: PendingImport, idle: Boolean, settledFor: Long?) {
        val match = matchPlaylist(item.tracks, LibraryIndex.allSongs())
        val everything = match.missing.isEmpty()
        // Le NAS indexe avec du retard : une fois la file vide, on laisse un délai avant de se contenter de ce qui est là.
        val gaveUp = (idle && System.currentTimeMillis() - item.requestedAt > GRACE_MS) ||
            (settledFor != null && settledFor > SETTLED_GRACE_MS)
        if (!everything && !gaveUp) return
        if (match.songIds.isEmpty()) {
            store.remove(item)
            _messages.emit(
                if (item.kind == ImportKind.LIKES) "Favoris Deezer : aucun titre n'a pu être ajouté aux titres likés"
                else "« ${item.name} » : aucun titre n'a pu être ajouté, playlist non créée",
            )
            return
        }
        if (item.kind == ImportKind.LIKES) {
            try {
                val added = Likes.addMany(library, match.songIds)
                store.remove(item)
                _messages.emit(
                    "${plural(added, "titre")} Deezer ajouté${if (added > 1) "s" else ""} à tes titres likés" +
                        (if (match.missing.isNotEmpty()) " (${match.missing.size} introuvable${if (match.missing.size > 1) "s" else ""})" else ""),
                )
            } catch (_: Exception) {
                // NAS injoignable : on réessaiera au prochain passage.
            }
            return
        }
        try {
            val taken = library.playlists().map { it.name.lowercase() }.toSet()
            var name = item.name
            var n = 2
            while (name.lowercase() in taken) name = "${item.name} (${n++})"
            library.createPlaylist(name, match.songIds)
            store.remove(item)
            _messages.emit(
                "Playlist « $name » créée : ${plural(match.songIds.size, "titre")}" +
                    (if (match.missing.isNotEmpty()) " (${match.missing.size} introuvable${if (match.missing.size > 1) "s" else ""})" else ""),
            )
        } catch (_: Exception) {
            // NAS injoignable : on réessaiera au prochain passage.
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
        const val FINALIZE_EVERY_MS = 30_000L
        const val SETTLED_GRACE_MS = 2 * 60_000L
        const val GRACE_MS = 10 * 60_000L
    }
}

private const val MAX_PLAYLISTS = 3

internal fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

/** Résultats du serveur, présentés dans la liste de recherche sous les résultats de la bibliothèque. */
internal fun androidx.compose.foundation.lazy.LazyListScope.remoteResults(
    songs: List<RemoteSong>,
    artists: List<RemoteArtist>,
    albums: List<RemoteAlbum>,
    playlists: List<DzPlaylist>,
    requested: Set<String>,
    imageLoader: ImageLoader,
    onImportPlaylist: (DzPlaylist) -> Unit,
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
    // Les playlists passent après les artistes et les albums, et en petit nombre : elles noyaient le reste.
    if (playlists.isNotEmpty()) {
        items(playlists.take(MAX_PLAYLISTS), key = { "r-playlist-${it.id}" }) { PlaylistResult(it, imageLoader) { onImportPlaylist(it) } }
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
private fun PlaylistResult(playlist: DzPlaylist, imageLoader: ImageLoader, onImport: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onImport).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(playlist.cover, imageLoader, null, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f)) {
            Text(playlist.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull("Playlist Deezer", playlist.trackCount?.let { "$it titres" }, playlist.owner).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onImport) {
            Icon(Icons.Filled.Download, contentDescription = "Importer la playlist ${playlist.title}")
        }
    }
}

/** Confirmation avant d'importer une playlist : ce qui est déjà là, ce qui sera téléchargé. */
@Composable
internal fun ImportPlanDialog(plan: ImportPlan, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(plan.name) },
        text = {
            Text(
                "${plural(plan.tracks.size, "titre")} dans la playlist : ${plan.presentIds.size} déjà dans ta bibliothèque, " +
                    "${plan.missing.size} à télécharger.\n\n" +
                    "Une playlist du même nom sera créée dans Audio Station quand les téléchargements seront terminés.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(if (plan.missing.isEmpty()) "Créer la playlist" else "Télécharger et créer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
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
