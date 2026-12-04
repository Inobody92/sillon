package io.github.inobody92.sillon.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader

/**
 * Écran affiché quand le NAS est injoignable : seuls les titres téléchargés sont lisibles.
 * La lecture passe par le même service que d'habitude, qui lit les fichiers locaux sans réseau.
 */
@Composable
fun OfflineHost(playerViewModel: PlayerViewModel, onRetry: () -> Unit) {
    val context = LocalContext.current
    val player = playerViewModel.controller
    val playerUi by player.ui.collectAsStateWithLifecycle()
    val sleep by player.sleep.collectAsStateWithLifecycle()
    // Les pochettes sont des fichiers locaux : le chargeur d'images standard suffit (pas de client NAS).
    val imageLoader = remember { ImageLoader.Builder(context).build() }
    var nowPlaying by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    // Parcourir les téléchargements : 0 = collections, 1 = artistes, 2 = albums ; l'artiste et l'album ouverts s'y superposent.
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openArtist by rememberSaveable { mutableStateOf<String?>(null) }
    var openAlbum by rememberSaveable { mutableStateOf<String?>(null) }
    val overlay = nowPlaying || showQueue || showEqualizer
    val play: (List<io.github.inobody92.sillon.data.Song>, Int) -> Unit = { songs, index -> player.play(null, songs, index) }

    // Titres du cache audio : relus quand l'index local de la bibliothèque est prêt (il se charge depuis le disque au démarrage).
    val indexReady by io.github.inobody92.sillon.data.LibraryIndex.state.collectAsStateWithLifecycle()
    LaunchedEffect(indexReady.ready) { io.github.inobody92.sillon.data.CachedSongs.refresh(context) }

    val openRequest by OpenPlayerRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openRequest) {
        if (!openRequest) return@LaunchedEffect
        val ready = withTimeoutOrNull(5_000) { snapshotFlow { playerUi.hasItem }.first { it } }
        if (ready == true) {
            showQueue = false; showEqualizer = false
            nowPlaying = true
        }
        OpenPlayerRequest.clear()
    }

    BackHandler(enabled = openAlbum != null && !overlay) { openAlbum = null }
    BackHandler(enabled = openAlbum == null && openArtist != null && !overlay) { openArtist = null }
    BackHandler(enabled = showEqualizer) { showEqualizer = false }
    BackHandler(enabled = showQueue && !showEqualizer) { showQueue = false }
    BackHandler(enabled = nowPlaying && !showQueue && !showEqualizer) { nowPlaying = false }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                val album = openAlbum
                val artist = openArtist
                when {
                    album != null -> OfflineAlbumScreen(album, onBack = { openAlbum = null }, onPlay = play)
                    tab == 1 && artist != null -> OfflineArtistScreen(artist, onBack = { openArtist = null }, onOpenAlbum = { openAlbum = it }, onPlay = play)
                    tab == 1 -> OfflineArtistsTab(onOpenArtist = { openArtist = it })
                    tab == 2 -> OfflineAlbumsTab(onOpenAlbum = { openAlbum = it })
                    else -> DownloadsScreen(
                        client = null,
                        onClose = null,
                        onRetry = onRetry,
                        onPlay = play,
                        onMessage = {},
                    )
                }
            }
            Surface(tonalElevation = 3.dp) {
                Column {
                    if (playerUi.hasItem) {
                        MiniPlayer(playerUi, player, imageLoader, onOpen = { nowPlaying = true })
                    }
                    NavigationBar {
                        listOf(
                            Triple("Téléchargés", Icons.Filled.Download, 0),
                            Triple("Artistes", Icons.Filled.Person, 1),
                            Triple("Albums", Icons.Filled.Album, 2),
                        ).forEach { (label, icon, index) ->
                            NavigationBarItem(
                                selected = tab == index,
                                onClick = { tab = index; openArtist = null; openAlbum = null },
                                icon = { Icon(icon, contentDescription = null) },
                                label = { FitLabel(label) },
                            )
                        }
                    }
                }
            }
        }
        if (nowPlaying && playerUi.hasItem) {
            NowPlayingScreen(
                playerUi, player, imageLoader,
                client = null, // notation et ajout à une playlist demandent le NAS
                sleep = sleep,
                onSetSleep = player::setSleepTimer,
                onClose = { nowPlaying = false },
                onOpenQueue = { showQueue = true },
                onAddToPlaylist = null,
                onOpenEqualizer = { showEqualizer = true },
            )
        }
        if (showQueue && playerUi.hasItem) {
            QueueScreen(playerUi, player, imageLoader, client = null, onClose = { showQueue = false })
        }
        if (showEqualizer) EqualizerScreen(onClose = { showEqualizer = false })
    }
}
