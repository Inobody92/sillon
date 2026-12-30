package io.github.inobody92.sillon.data

import android.content.Context
import io.github.inobody92.sillon.playback.AudioCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Titres entièrement présents dans le cache audio (ceux qu'on a écoutés jusqu'au bout, ou préchargés) : en mode hors
 * ligne ils se lisent sans le NAS, comme les téléchargements. Le cache ne garde que des octets, pas les fiches :
 * les titres, artistes et albums viennent de l'index local de la bibliothèque.
 */
object CachedSongs {

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    /**
     * Relit le cache (opération disque : hors du fil principal). À rappeler quand l'index de la bibliothèque devient prêt.
     * Les titres que l'index ne connaît pas (le NAS a renuméroté ses titres) sont décrits par leurs propres tags, lus une
     * fois puis gardés dans un fichier.
     */
    suspend fun refresh(context: Context) {
        val found = withContext(Dispatchers.IO) {
            try {
                val complete = AudioCache.completeSongs(context)
                val indexed = LibraryIndex.songsByIds(complete.keys.toList())
                val known = indexed.mapTo(HashSet()) { it.id }
                val orphans = complete.filterKeys { it !in known }
                indexed + tagged(context, orphans)
            } catch (_: Exception) {
                emptyList()
            }
        }
        _songs.value = found
    }

    private fun tagged(context: Context, orphans: Map<String, String>): List<Song> {
        val file = java.io.File(context.applicationContext.filesDir, TAGS_FILE)
        val saved = songsFromJson(runCatching { file.readText() }.getOrDefault("")).associateBy { it.id }
        val result = orphans.map { (id, ext) ->
            saved[id] ?: (AudioCache.readSong(context, id, ext) ?: Song(id, "", "", "", "", 0, 1, 0, ext))
        }
        // On ne réécrit que si quelque chose a changé (nouveaux titres lus, ou titres sortis du cache).
        if (result.map { it.id }.toSet() != saved.keys) runCatching { file.writeText(songsToJson(result)) }
        return result.map { it.withFallbacks() }
    }

    private const val TAGS_FILE = "cached_tags.json"
}

/** Un titre sans tags lisibles reste visible : un nom et un artiste de remplacement. */
internal fun Song.withFallbacks(): Song = copy(
    title = title.ifBlank { "Titre inconnu" },
)

/** Entier en tête d'un tag (« 3/12 » → 3) ; 0 si absent ou illisible. */
fun leadingInt(text: String): Int = text.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 0

internal fun songsToJson(songs: List<Song>): String {
    val arr = org.json.JSONArray()
    songs.forEach { s ->
        arr.put(
            org.json.JSONArray().put(s.id).put(s.title).put(s.artist).put(s.album).put(s.albumArtist).put(s.track)
                .put(s.disc).put(s.durationSec).put(s.ext).put(s.genre).put(s.year).put(s.albumId).put(s.artistId),
        )
    }
    return arr.toString()
}

internal fun songsFromJson(text: String): List<Song> = try {
    val arr = org.json.JSONArray(text)
    List(arr.length()) { i ->
        val a = arr.getJSONArray(i)
        Song(a.getString(0), a.getString(1), a.getString(2), a.getString(3), a.getString(4), a.getInt(5), a.getInt(6), a.getInt(7), a.getString(8), a.getString(9), a.getInt(10), a.optString(11), a.optString(12))
    }
} catch (_: Exception) {
    emptyList()
}

/**
 * L'identifiant du titre et la qualité d'une clé du cache audio (« sillon://song/12.mp3?id=12#ORIGINAL »),
 * ou null pour une clé d'un autre genre.
 */
internal fun parseCacheKey(key: String): Pair<String, String>? {
    if (!key.startsWith("sillon://")) return null
    val quality = key.substringAfterLast('#', "").ifEmpty { return null }
    val query = key.substringBefore('#').substringAfter('?', "")
    val id = query.split('&').firstOrNull { it.startsWith("id=") }?.removePrefix("id=")?.takeIf { it.isNotEmpty() } ?: return null
    return id to quality
}

/** Titres lisibles hors ligne : les téléchargés, puis ceux du cache qui ne le sont pas déjà. */
fun offlineSongs(downloaded: Collection<Song>, cached: Collection<Song>): List<Song> {
    val have = downloaded.mapTo(HashSet()) { it.id }
    return downloaded + cached.filter { have.add(it.id) }
}
