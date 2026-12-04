package io.github.inobody92.sillon.playback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import io.github.inobody92.sillon.data.AppSettings
import io.github.inobody92.sillon.data.AudioQuality
import io.github.inobody92.sillon.data.parseCacheKey
import java.io.File
import java.io.RandomAccessFile
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import io.github.inobody92.sillon.data.Song
import io.github.inobody92.sillon.data.leadingInt

/**
 * Cache disque des morceaux déjà lus ou préchargés. Un titre écouté deux fois, ou rejoué après une coupure
 * réseau, ne repasse pas par le NAS. Il vit dans le dossier de cache (Android peut le vider si le téléphone
 * manque de place) et s'efface tout seul, du plus ancien au plus récent, au-delà de la taille choisie.
 */
@UnstableApi
object AudioCache {

    private var cache: SimpleCache? = null

    private fun dir(context: Context) = File(context.applicationContext.cacheDir, "audio")

    /** Une seule instance par dossier est autorisée : le service et les réglages passent par ici. */
    @Synchronized
    fun get(context: Context): SimpleCache =
        cache ?: SimpleCache(
            dir(context).apply { mkdirs() },
            // La taille est lue à la création : un changement dans les réglages s'applique au prochain démarrage.
            LeastRecentlyUsedCacheEvictor(AppSettings.cacheMaxMb.value * 1024L * 1024L),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it }

    fun usedBytes(context: Context): Long = get(context).cacheSpace

    /** Le titre `base` (adresse interne, sans qualité) est-il entièrement dans le cache, dans la qualité [quality] ? */
    private fun isComplete(c: SimpleCache, base: String, quality: String): Boolean {
        val key = "$base#$quality"
        val length = ContentMetadata.getContentLength(c.getContentMetadata(key))
        return length > 0 && c.isCached(key, 0, length)
    }

    /**
     * Clé de cache d'un titre : la qualité actuelle, sauf si le titre n'est complet que dans une autre (écouté en Wi-Fi,
     * rejoué hors ligne en « mobile ») : on relit alors celle-là plutôt que de repartir vers le NAS.
     */
    fun keyFor(context: Context, base: String): String {
        val c = get(context)
        val current = AppSettings.currentQuality(context.applicationContext).name
        if (isComplete(c, base, current)) return "$base#$current"
        val other = AudioQuality.entries.map { it.name }.firstOrNull { it != current && isComplete(c, base, it) }
        return "$base#${other ?: current}"
    }

    /**
     * Titres entièrement en cache, dans n'importe quelle qualité : identifiant → extension du fichier. La lecture reprend
     * la qualité complète (voir [keyFor]).
     */
    fun completeSongs(context: Context): Map<String, String> {
        val c = get(context)
        val found = LinkedHashMap<String, String>()
        for (key in c.keys.toList()) {
            val (id, q) = parseCacheKey(key) ?: continue
            if (id in found) continue
            val base = key.substringBefore('#')
            if (isComplete(c, base, q)) found[id] = base.substringBefore('?').substringAfterLast('.', "")
        }
        return found
    }

    /**
     * Fiche d'un titre lue dans ses propres tags, à partir du cache : sert quand l'index de la bibliothèque ne le connaît
     * plus (le NAS a renuméroté ses titres). Null si le fichier est illisible.
     */
    fun readSong(context: Context, id: String, ext: String): Song? {
        val c = get(context)
        val base = "sillon://song/$id.$ext?id=$id"
        val key = AudioQuality.entries.map { "$base#${it.name}" }.firstOrNull { k ->
            val len = ContentMetadata.getContentLength(c.getContentMetadata(k))
            len > 0 && c.isCached(k, 0, len)
        } ?: return null
        val length = ContentMetadata.getContentLength(c.getContentMetadata(key))
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(CacheSource(c, key, length))
            fun tag(k: Int) = retriever.extractMetadata(k)?.trim().orEmpty()
            val artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            Song(
                id = id,
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = artist,
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                track = leadingInt(tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                disc = leadingInt(tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)).coerceAtLeast(1),
                durationSec = leadingInt(tag(MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000,
                ext = ext,
                genre = tag(MediaMetadataRetriever.METADATA_KEY_GENRE),
                year = leadingInt(tag(MediaMetadataRetriever.METADATA_KEY_YEAR)),
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Lecture d'un titre complet directement dans les fichiers du cache (sans réseau). */
    private class CacheSource(private val cache: SimpleCache, private val key: String, private val length: Long) : MediaDataSource() {
        private val spans = cache.getCachedSpans(key).filter { it.isCached && it.file != null }.sortedBy { it.position }

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= length) return -1
            val span = spans.firstOrNull { position >= it.position && position < it.position + it.length } ?: return -1
            val inSpan = position - span.position
            val n = minOf(size.toLong(), span.length - inSpan).toInt()
            return RandomAccessFile(span.file!!, "r").use { f ->
                f.seek(inSpan)
                f.read(buffer, offset, n)
            }
        }

        override fun getSize(): Long = length
        override fun close() {}
    }

    /** Vide le cache sans casser une lecture en cours (on retire les entrées une à une). */
    fun clear(context: Context) {
        val c = get(context)
        c.keys.toList().forEach { c.removeResource(it) }
    }
}
