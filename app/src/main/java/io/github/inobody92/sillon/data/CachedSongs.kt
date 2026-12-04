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

    /** Relit le cache (opération disque : hors du fil principal). À rappeler quand l'index de la bibliothèque devient prêt. */
    suspend fun refresh(context: Context) {
        val found = withContext(Dispatchers.IO) {
            try {
                LibraryIndex.songsByIds(AudioCache.completeSongIds(context).toList())
            } catch (_: Exception) {
                emptyList()
            }
        }
        _songs.value = found
    }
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
