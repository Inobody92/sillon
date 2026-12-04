package io.github.inobody92.sillon.data

import io.github.inobody92.sillon.ui.sortKey

/** Un album tel qu'il existe sur le téléphone : les titres téléchargés qui le composent (pas forcément tous ceux de l'album). */
data class OfflineAlbum(val artist: String, val name: String, val songs: List<Song>) {
    val id: String get() = "$artist\u0000$name"
}

/** Artiste d'un titre : l'artiste de l'album (les invités n'éparpillent pas la liste), sinon celui du titre. */
fun offlineArtistOf(s: Song): String = s.albumArtist.ifBlank { s.artist }.ifBlank { "Artiste inconnu" }

fun offlineAlbumNameOf(s: Song): String = s.album.ifBlank { "Sans album" }

/** Albums des titres téléchargés, triés par nom ; leurs titres dans l'ordre de lecture (disque, piste, titre). */
fun offlineAlbums(songs: Collection<Song>): List<OfflineAlbum> =
    songs.groupBy { offlineArtistOf(it) to offlineAlbumNameOf(it) }
        .map { (key, list) ->
            OfflineAlbum(key.first, key.second, list.sortedWith(compareBy({ it.disc }, { it.track }, { sortKey(it.title) })))
        }
        .sortedWith(compareBy({ sortKey(it.name) }, { sortKey(it.artist) }))

/** Artistes des titres téléchargés, triés, avec leurs albums. */
fun offlineArtists(albums: List<OfflineAlbum>): List<Pair<String, List<OfflineAlbum>>> =
    albums.groupBy { it.artist }.toList().sortedBy { sortKey(it.first) }

/** Playlists épinglées sur le téléphone, telles que le NAS les nomme : de quoi les ouvrir quand il ne répond pas. */
fun offlinePlaylists(collections: List<OfflineCollection>): List<Playlist> =
    collections.filter { it.type == "playlist" && it.id.startsWith("playlist:") }
        .map { Playlist(it.id.removePrefix("playlist:"), it.name) }

/** Titres d'une playlist épinglée déjà présents sur le téléphone, dans l'ordre de la playlist ; vide si elle n'est pas épinglée. */
fun offlinePlaylistSongs(state: OfflineState, playlistId: String): List<Song> =
    state.collection(OfflineStore.playlistKey(playlistId))?.let(state::downloadedSongs).orEmpty()
