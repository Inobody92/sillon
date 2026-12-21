package io.github.inobody92.sillon.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import io.github.inobody92.sillon.data.AppLog
import io.github.inobody92.sillon.data.OfflineStore
import io.github.inobody92.sillon.data.PlaybackPriority
import io.github.inobody92.sillon.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Met en cache le DÉBUT des premiers titres du mix (étiquettes comprises) dès qu'il est affiché : « Écouter » démarre alors depuis
 * le téléphone, sans les allers-retours vers le NAS (3 requêtes de ~150 ms chacune au premier lancement d'un titre).
 * Ne remplit que [HEAD_BYTES] par titre ; le reste arrive en flux comme d'habitude.
 */
@UnstableApi
object HeadWarmer {
    private const val HEAD_BYTES = 1_000_000L
    private const val START_DELAY_MS = 1_500L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var factory: CacheDataSource.Factory? = null
    @Volatile private var pending: List<Song> = emptyList()
    private var job: kotlinx.coroutines.Job? = null

    /** Une lecture démarre : elle a besoin de toute la bande passante. */
    fun cancel() { job?.cancel(); job = null }

    /** Appelé par le service de lecture quand son cache est prêt (et à sa fermeture, avec null). */
    fun attach(f: CacheDataSource.Factory?) {
        factory = f
        if (f != null && pending.isNotEmpty()) warm(pending)
    }

    /** À appeler avec les premiers titres qu'on lancera sans doute. Sans service prêt, la demande est gardée pour plus tard. */
    fun warm(songs: List<Song>) {
        val f = factory
        if (f == null) { pending = songs; return }
        pending = emptyList()
        job?.cancel()
        job = scope.launch {
            delay(START_DELAY_MS) // laisse d'abord s'afficher les pochettes
            for (song in songs) {
                if (OfflineStore.file(song.id) != null) continue
                val uri = MediaItems.song(song, null, null).localConfiguration?.uri ?: continue
                try {
                    CacheWriter(f.createDataSource(), DataSpec.Builder().setUri(uri).setLength(HEAD_BYTES).setHttpRequestHeaders(mapOf(PlaybackPriority.BG_HEADER to "1")).build(), ByteArray(64 * 1024), null).cache()
                } catch (e: Exception) {
                    // Hors réseau ou titre indisponible : la lecture normale s'en chargera.
                    AppLog.w("préchargement", "début du titre ${song.id} : ${e::class.simpleName}: ${e.message}")
                }
            }
        }
    }
}
