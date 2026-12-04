package io.github.inobody92.sillon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.inobody92.sillon.data.CachedSongs
import io.github.inobody92.sillon.data.OfflineAlbum
import io.github.inobody92.sillon.data.offlineSongs
import io.github.inobody92.sillon.data.OfflineStore
import io.github.inobody92.sillon.data.Song
import io.github.inobody92.sillon.data.offlineAlbums
import io.github.inobody92.sillon.data.offlineArtists

/*
 * Parcourir ce qui est téléchargé, sans le NAS : par artiste et par album, comme en ligne. Quand on télécharge beaucoup, la
 * liste des collections ne suffit plus pour s'y retrouver.
 */

/** Titres lisibles sans le NAS : les téléchargés, plus ceux du cache audio. */
@Composable
private fun rememberOfflineSongs(): List<Song> {
    val state by OfflineStore.state.collectAsStateWithLifecycle()
    val cached by CachedSongs.songs.collectAsStateWithLifecycle()
    return remember(state.songs, cached) { offlineSongs(state.songs.values.map { it.song }, cached) }
}

private fun countOf(n: Int, word: String) = "$n $word${if (n > 1) "s" else ""}"

/** Onglet « Artistes » hors ligne : recherche, ascenseur de lettres, et pour chaque artiste le nombre d'albums et de titres. */
@Composable
fun OfflineArtistsTab(onOpenArtist: (String) -> Unit) {
    val all = rememberOfflineSongs()
    val items = remember(all) {
        offlineArtists(offlineAlbums(all)).map { (artist, albums) ->
            IndexItem(artist, artist, "${countOf(albums.size, "album")} · ${countOf(albums.sumOf { it.songs.size }, "titre")}")
        }
    }
    OfflineTabScaffold("Artistes") {
        IndexedList(items, "Rechercher un artiste…", "Rien n'est téléchargé ni en cache", onClick = { onOpenArtist(it.id) })
    }
}

/** Onglet « Albums » hors ligne : pochette, nom et artiste, avec recherche et ascenseur de lettres. */
@Composable
fun OfflineAlbumsTab(onOpenAlbum: (String) -> Unit) {
    val all = rememberOfflineSongs()
    val items = remember(all) {
        offlineAlbums(all).map { a ->
            IndexItem(a.id, a.name, "${a.artist} · ${countOf(a.songs.size, "titre")}", OfflineStore.coverUri(a.songs.first()))
        }
    }
    OfflineTabScaffold("Albums") {
        IndexedList(items, "Rechercher un album ou un artiste…", "Rien n'est téléchargé ni en cache", onClick = { onOpenAlbum(it.id) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineTabScaffold(title: String, content: @Composable () -> Unit) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = { TopAppBar(title = { Text(title) }) },
    ) { padding -> Box(Modifier.fillMaxSize().padding(padding)) { content() } }
}

/** Albums téléchargés d'un artiste, avec un bouton pour tout lire. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineArtistScreen(artist: String, onBack: () -> Unit, onOpenAlbum: (String) -> Unit, onPlay: (List<Song>, Int) -> Unit) {
    val everything = rememberOfflineSongs()
    val albums = remember(everything, artist) { offlineAlbums(everything).filter { it.artist == artist } }
    val all = remember(albums) { albums.flatMap { it.songs } }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = { Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item(key = "play") {
                Button(onClick = { onPlay(all, 0) }, enabled = all.isNotEmpty(), modifier = Modifier.padding(16.dp)) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Text("  Tout lire · ${countOf(all.size, "titre")}")
                }
            }
            itemsIndexed(albums, key = { _, a -> a.id }) { _, a ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenAlbum(a.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Cover(a)
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(countOf(a.songs.size, "titre"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Titres téléchargés d'un album, dans l'ordre de l'album ; toucher un titre lance la lecture à partir de lui. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineAlbumScreen(albumId: String, onBack: () -> Unit, onPlay: (List<Song>, Int) -> Unit) {
    val everything = rememberOfflineSongs()
    val downloaded by OfflineStore.state.collectAsStateWithLifecycle()
    val album = remember(everything, albumId) { offlineAlbums(everything).firstOrNull { it.id == albumId } }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = { Text(album?.name ?: "Album", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") } },
            )
        },
    ) { padding ->
        if (album == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Cet album n'est plus disponible hors ligne", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item(key = "header") {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Cover(album, size = 96)
                    Column {
                        Text(album.artist, style = MaterialTheme.typography.titleMedium)
                        Text(countOf(album.songs.size, "titre"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { onPlay(album.songs, 0) }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Text("  Lire")
                        }
                    }
                }
            }
            itemsIndexed(album.songs, key = { _, s -> s.id }) { index, s ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPlay(album.songs, index) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        if (s.track > 0) s.track.toString() else "–",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(24.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (s.id !in downloaded.songs) {
                            Text("Dans le cache : peut disparaître", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (s.artist.isNotBlank() && s.artist != album.artist) {
                            Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (s.durationSec > 0) Text(formatTime(s.durationSec * 1000L), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Cover(album: OfflineAlbum, size: Int = 48) {
    val uri = remember(album) { OfflineStore.coverUri(album.songs.first()) }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        if (uri != null) {
            AsyncImage(model = uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxSize()) {
                Box(contentAlignment = Alignment.Center) {
                    Text(album.name.firstOrNull()?.uppercase().orEmpty(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
    }
}
