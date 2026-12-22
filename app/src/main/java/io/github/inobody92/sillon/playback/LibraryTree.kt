package io.github.inobody92.sillon.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.inobody92.sillon.data.Album
import io.github.inobody92.sillon.data.CustomRadio
import io.github.inobody92.sillon.data.CustomRadios
import io.github.inobody92.sillon.data.DailyMix
import io.github.inobody92.sillon.data.RadioSpec
import io.github.inobody92.sillon.data.artistName
import io.github.inobody92.sillon.data.artistNameKey
import io.github.inobody92.sillon.data.filterForRadio
import io.github.inobody92.sillon.data.relatedArtistNames
import io.github.inobody92.sillon.data.relatedBoost
import io.github.inobody92.sillon.data.topGenres
import io.github.inobody92.sillon.data.Mood
import io.github.inobody92.sillon.data.MoodStore
import io.github.inobody92.sillon.data.ExposureStore
import io.github.inobody92.sillon.data.Hidden
import io.github.inobody92.sillon.data.LibraryIndex
import io.github.inobody92.sillon.data.PlayHistory
import io.github.inobody92.sillon.data.SongWeigher
import io.github.inobody92.sillon.data.TasteStore
import io.github.inobody92.sillon.data.TasteTuning
import io.github.inobody92.sillon.data.artistKey
import io.github.inobody92.sillon.data.normalizeKey
import io.github.inobody92.sillon.data.weightedSample
import io.github.inobody92.sillon.data.SessionHolder
import io.github.inobody92.sillon.data.Song
import io.github.inobody92.sillon.data.MusicSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Arborescence de la bibliothèque exposée à la voiture (Android Auto) et utilisée par la radio.
 *
 *   root
 *   ├─ mix:daily              (lisible) Mix du jour
 *   ├─ radio                  → radio:<humeur> (lisibles)
 *   ├─ albums                 → album:<artiste>|<nom> → titres
 *   ├─ artists                → artist:<nom> → albums
 *   └─ playlists              → playlist:<id> → titres
 */
class LibraryTree(private val context: Context) {

    /**
     * Dossier d'où vient chaque titre affiché. Android Auto renvoie seulement l'identifiant du titre choisi
     * (les métadonnées ne reviennent pas) : c'est ce qui permet de continuer l'album ou la playlist.
     */
    private val parents = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun parentOf(songId: String): String? = parents[songId]

    suspend fun client(): MusicSource? =
        SessionHolder.client ?: withContext(Dispatchers.IO) { SessionHolder.restore(context) }

    fun rootItem(): MediaItem = MediaItems.folder(ROOT, "Sillon")

    suspend fun item(mediaId: String): MediaItem? = when {
        mediaId == ROOT -> rootItem()
        mediaId == MIX -> mixItem()
        mediaId == RADIO -> MediaItems.folder(RADIO, "Radio", "Mix du jour et humeurs")
        mediaId.startsWith("radio:custom:") -> CustomRadios.find(context, mediaId.removePrefix("radio:custom:"))?.let(::customRadioItem)
        mediaId.startsWith("radio:") -> Mood.entries.firstOrNull { it.id == mediaId.removePrefix("radio:") }?.let(::moodItem)
        mediaId == ALBUMS -> MediaItems.folder(ALBUMS, "Albums")
        mediaId == ARTISTS -> MediaItems.folder(ARTISTS, "Artistes")
        mediaId == PLAYLISTS -> MediaItems.folder(PLAYLISTS, "Playlists")
        mediaId == SHUFFLE_ALL_PLAYLISTS -> shuffleAllItem()
        mediaId.startsWith(SHUFFLE_PLAYLIST) -> shufflePlaylistItem(mediaId.removePrefix(SHUFFLE_PLAYLIST))
        mediaId.startsWith("album:") -> decodeAlbum(mediaId)?.let { albumItem(it) }
        else -> client()?.songsByIds(listOf(mediaId))?.firstOrNull()?.let { songItem(it, null) }
    }

    suspend fun children(parentId: String, page: Int, pageSize: Int): List<MediaItem> {
        val c = client() ?: return emptyList()
        val size = pageSize.coerceIn(1, 100)
        return when {
            parentId == ROOT -> listOf(
                MediaItems.folder(RADIO, "Radio", "Mix du jour et humeurs"),
                MediaItems.folder(ALBUMS, "Albums"),
                MediaItems.folder(ARTISTS, "Artistes"),
                MediaItems.folder(PLAYLISTS, "Playlists"),
            )
            parentId == RADIO -> listOf(mixItem()) + Mood.entries.map(::moodItem) + CustomRadios.list(context).map(::customRadioItem)
            parentId == ALBUMS -> c.albums(page * size, size).map { albumItem(it) }
            parentId == ARTISTS -> c.artists(page * size, size).map {
                MediaItems.folder("artist:${Uri.encode(it.name)}", it.name, type = MediaMetadata.MEDIA_TYPE_ARTIST)
            }
            parentId == PLAYLISTS -> {
                val lists = c.playlists().drop(page * size).take(size).map {
                    MediaItems.folder("playlist:${Uri.encode(it.id)}", it.name, type = MediaMetadata.MEDIA_TYPE_PLAYLIST)
                }
                // Première page : un bouton qui lance toutes les playlists dans le désordre.
                if (page == 0) listOf(shuffleAllItem()) + lists else lists
            }
            parentId.startsWith("artist:") ->
                c.albums(page * size, size, artist = Uri.decode(parentId.removePrefix("artist:"))).map { albumItem(it) }
            parentId.startsWith("album:") -> {
                val album = decodeAlbum(parentId) ?: return emptyList()
                c.songs(album).also { songs -> songs.forEach { parents[it.id] = parentId } }
                    .map { songItem(it, album, parentId) }
            }
            parentId.startsWith("playlist:") -> {
                val songs = c.playlistSongs(Uri.decode(parentId.removePrefix("playlist:")))
                    .also { songs -> songs.forEach { parents[it.id] = parentId } }
                    .map { songItem(it, null, parentId) }
                // Un bouton « Lecture aléatoire » en tête de la playlist (voiture : un seul geste).
                if (page == 0 && songs.isNotEmpty()) {
                    listOf(shufflePlaylistItem(parentId.removePrefix("playlist:"))) + songs
                } else {
                    songs
                }
            }
            else -> emptyList()
        }
    }

    /** Transforme un identifiant « lisible » en titres prêts à jouer ; null si ce n'est pas un conteneur. */
    suspend fun expand(mediaId: String): List<MediaItem>? {
        val c = client() ?: return null
        return when {
            mediaId == MIX -> DailyMix.get(context, c).map { songItem(it, null) }
            mediaId.startsWith("radio:") -> radioBatch(mediaId.removePrefix("radio:"), RADIO_START)
            mediaId.startsWith("album:") -> {
                val album = decodeAlbum(mediaId) ?: return null
                Hidden.visible(c.songs(album)).map { songItem(it, album, mediaId) }
            }
            mediaId.startsWith("playlist:") ->
                Hidden.visible(c.playlistSongs(Uri.decode(mediaId.removePrefix("playlist:")))).map { songItem(it, null, mediaId) }
            mediaId == SHUFFLE_ALL_PLAYLISTS ->
                c.playlists().flatMap { p ->
                    Hidden.visible(c.playlistSongs(p.id)).map { songItem(it, null, "playlist:${Uri.encode(p.id)}") }
                }.distinctBy { it.mediaId }.shuffled()
            mediaId.startsWith(SHUFFLE_PLAYLIST) -> {
                val id = mediaId.removePrefix(SHUFFLE_PLAYLIST)
                Hidden.visible(c.playlistSongs(Uri.decode(id))).map { songItem(it, null, "playlist:$id") }.shuffled()
            }
            mediaId.startsWith("artist:") ->
                Hidden.visible(c.songsByArtist(Uri.decode(mediaId.removePrefix("artist:")))).map { songItem(it, null, mediaId) }
            else -> null
        }
    }

    /** Ce que la radio [radioId] puise : une humeur, une radio de l'utilisateur (« custom:… ») ou d'un artiste (« seed:… »). */
    private suspend fun radioSpec(radioId: String, libraryGenres: () -> List<String>): RadioSpec? = when {
        radioId.startsWith("custom:") -> CustomRadios.find(context, radioId.removePrefix("custom:"))?.spec
        radioId.startsWith("seed:") -> RadioSpec(artists = setOf(Uri.decode(radioId.removePrefix("seed:"))))
        else -> Mood.entries.firstOrNull { it.id == radioId }?.let { RadioSpec(genres = MoodStore.genres(context, it, libraryGenres()).toSet()) }
    }

    /** Une série de titres pour la radio [radioId], en évitant [exclude] et ce qu'on a écouté récemment. */
    suspend fun radioBatch(radioId: String, count: Int, exclude: Set<String> = emptySet()): List<MediaItem> {
        val c = client() ?: return emptyList()
        val libraryGenres = c.genres().map { it.name }
        val spec = radioSpec(radioId) { libraryGenres } ?: return emptyList()
        TasteStore.init(context)
        val weigher = SongWeigher(context, PlayHistory.recent(context, RADIO_RECENT_DAYS))
        val random = Random(System.nanoTime())
        // Index prêt : on puise dans tous les titres qui respectent les genres et la période ; sinon un échantillon du NAS.
        // Aucun critère : la radio puise dans toute la bibliothèque plutôt que de rester muette.
        val all = Hidden.visible(LibraryIndex.allSongs())
        val fromIndex = filterForRadio(all, spec)
        var pool = fromIndex.ifEmpty {
            Hidden.visible(c.randomSongs(count * 6, spec.genres.toList().ifEmpty { null }, random)).let { filterForRadio(it, spec) }
        }
        // Artistes de départ : la radio prend leurs titres et ceux d'artistes proches selon Deezer, mais pas le reste.
        var boost = emptyMap<String, Double>()
        val seedKeys = spec.artists.map(::artistNameKey).toSet()
        if (seedKeys.isNotEmpty()) {
            val related = spec.artists.take(3).flatMap { relatedArtistNames(context, it) }.distinct()
            boost = relatedBoost(all, related)
            val bySeed = all.filter { artistNameKey(artistName(it)) in seedKeys }
            val restricted = (bySeed + all.filter { it.id in boost }).distinctBy { it.id }
                .let { filterForRadio(it, spec.copy(genres = emptySet())) }
            // Peu d'artistes proches dans la bibliothèque : on complète avec les genres principaux des artistes de départ.
            pool = if (restricted.size >= count) restricted else
                (restricted + filterForRadio(all, spec.copy(genres = topGenres(bySeed, 2)))).distinctBy { it.id }
        }
        val seedBoost = boost
        val chosen = weightedSample(
            pool.filter { it.id !in exclude }, count, random,
            weight = { song ->
                val own = if (artistNameKey(artistName(song)) in seedKeys) 3.0 else 1.0 + (seedBoost[song.id] ?: 0.0)
                weigher.weight(song) * own
            },
            group = ::artistKey, maxPerGroup = TasteTuning.MAX_PER_ARTIST,
        )
        ExposureStore.record(context, chosen.map { it.id })
        return chosen.map { songItem(it, null, radio = radioId) }
    }

    /** Recherche pour la voix et le champ de recherche de la voiture. */
    suspend fun search(query: String): List<MediaItem> {
        val c = client() ?: return emptyList()
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val songs = runCatching { c.searchSongs(q, 20) }.getOrDefault(emptyList())
        val albums = runCatching { c.albums(0, 10, filter = q) }.getOrDefault(emptyList())
        val artists = runCatching { c.artists(0, 10, filter = q) }.getOrDefault(emptyList())
        return artists.map { MediaItems.folder("artist:${Uri.encode(it.name)}", it.name, type = MediaMetadata.MEDIA_TYPE_ARTIST) } +
            albums.map { albumItem(it) } +
            songs.map { songItem(it, null) }
    }

    /**
     * Pour une commande vocale (« mets du Indochine ») : ce qu'il faut jouer pour [query].
     * On préfère un artiste, puis un titre, puis un album.
     */
    suspend fun playbackForQuery(query: String): List<MediaItem> {
        val c = client() ?: return emptyList()
        val q = query.trim()
        if (q.isEmpty()) return DailyMix.get(context, c).map { songItem(it, null) }
        c.artists(0, 5, filter = q).firstOrNull()?.let { artist ->
            val songs = c.songsByArtist(artist.name)
            if (songs.isNotEmpty()) return songs.shuffled().map { songItem(it, null) }
        }
        c.searchSongs(q, 20).takeIf { it.isNotEmpty() }?.let { return it.map { s -> songItem(s, null) } }
        c.albums(0, 1, filter = q).firstOrNull()?.let { album ->
            return c.songs(album).map { songItem(it, album) }
        }
        return emptyList()
    }

    // --- éléments ---------------------------------------------------------------------

    private suspend fun songItem(song: Song, album: Album?, parentId: String? = null, radio: String? = null): MediaItem {
        val c = client()
        val artwork = (album?.let { c?.coverUrl(it, withSid = true) } ?: c?.songCoverUrl(song.id, withSid = true))?.let(Uri::parse)
        return MediaItems.song(song, album, artwork, parentId, radio)
    }

    private suspend fun albumItem(album: Album): MediaItem {
        val artwork = client()?.coverUrl(album, withSid = true)?.let(Uri::parse)
        return MediaItems.folder(
            id = encodeAlbum(album),
            title = album.name,
            subtitle = album.displayArtist,
            artwork = artwork,
            type = MediaMetadata.MEDIA_TYPE_ALBUM,
        )
    }

    private fun shuffleAllItem(): MediaItem =
        MediaItems.folder(SHUFFLE_ALL_PLAYLISTS, "Tout en aléatoire", "Toutes les playlists, dans le désordre", playable = true, type = MediaMetadata.MEDIA_TYPE_PLAYLIST)

    private fun shufflePlaylistItem(encodedId: String): MediaItem =
        MediaItems.folder("$SHUFFLE_PLAYLIST$encodedId", "Lecture aléatoire", "Cette playlist, dans le désordre", playable = true, type = MediaMetadata.MEDIA_TYPE_PLAYLIST)

    private fun mixItem(): MediaItem =
        MediaItems.folder(MIX, "Mix du jour", "Une sélection pour aujourd'hui", playable = true, type = MediaMetadata.MEDIA_TYPE_PLAYLIST)

    private fun customRadioItem(radio: CustomRadio): MediaItem =
        MediaItems.folder("radio:custom:${radio.id}", radio.name, radio.summary(), playable = true, type = MediaMetadata.MEDIA_TYPE_RADIO_STATION)

    private fun moodItem(mood: Mood): MediaItem =
        MediaItems.folder("radio:${mood.id}", mood.label, "Radio sans fin", playable = true, type = MediaMetadata.MEDIA_TYPE_RADIO_STATION)

    private fun encodeAlbum(a: Album) =
        "album:${Uri.encode(a.albumArtist)}|${Uri.encode(a.name)}|${Uri.encode(a.artist)}|${a.year}" +
            if (a.id.isEmpty()) "" else "|${Uri.encode(a.id)}"

    private fun decodeAlbum(id: String): Album? {
        val parts = id.removePrefix("album:").split('|')
        if (parts.size != 4 && parts.size != 5) return null
        return Album(
            name = Uri.decode(parts[1]),
            albumArtist = Uri.decode(parts[0]),
            artist = Uri.decode(parts[2]),
            year = parts[3].toIntOrNull() ?: 0,
            id = parts.getOrNull(4)?.let { Uri.decode(it) }.orEmpty(),
        )
    }

    companion object {
        const val ROOT = "root"
        const val MIX = "mix:daily"
        const val RADIO = "radio"
        const val ALBUMS = "albums"
        const val ARTISTS = "artists"
        const val PLAYLISTS = "playlists"
        const val SHUFFLE_ALL_PLAYLISTS = "shuffle:playlists"
        const val SHUFFLE_PLAYLIST = "shuffle:playlist:"

        const val RADIO_START = 15
        const val RADIO_REFILL = 12
        private const val RADIO_RECENT_DAYS = 3
    }
}
