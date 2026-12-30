package io.github.inobody92.sillon.data

import android.os.SystemClock
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException

/**
 * La lecture passe avant tout. Tant qu'un titre se charge (lancement, reprise, tampon vide), tout le reste attend : pochettes,
 * listes, index, profil, préchargements, téléchargements hors ligne. Rien n'est jamais bloqué plus de [MAX_HOLD_MS] : si la
 * lecture n'aboutit pas, le reste reprend quand même. La connexion au NAS (authentification, découverte) n'attend jamais.
 */
object PlaybackPriority {

    /** En-tête posé par les tâches de fond qui passent par le même chemin que la lecture (préchargement, téléchargements). */
    const val BG_HEADER = "X-Sillon-Fond"
    private const val MAX_HOLD_MS = 12_000L
    private val SUBSONIC_PLAYBACK_OR_AUTH = setOf("stream", "ping")

    @Volatile private var loading = false
    @Volatile private var since = 0L

    @Synchronized
    fun begin(reason: String) {
        if (!loading) AppLog.d("priorité", "lecture en chargement ($reason) : le reste attend")
        loading = true
        since = SystemClock.elapsedRealtime()
    }

    @Synchronized
    fun end() {
        if (!loading) return
        loading = false
        AppLog.d("priorité", "lecture chargée après ${SystemClock.elapsedRealtime() - since} ms : le reste reprend")
    }

    fun isLoading(): Boolean = loading && SystemClock.elapsedRealtime() - since < MAX_HOLD_MS

    /** Bloque (au plus [MAX_HOLD_MS]) tant que la lecture se charge. À appeler depuis un thread d'arrière-plan, jamais le principal. */
    fun awaitClear(call: Call? = null) {
        if (!isLoading()) return
        val t0 = SystemClock.elapsedRealtime()
        while (isLoading()) {
            if (call?.isCanceled() == true) throw IOException("Canceled")
            try {
                Thread.sleep(100)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException("interrompu pendant la priorité à la lecture")
            }
        }
        val waited = SystemClock.elapsedRealtime() - t0
        if (waited > 500) AppLog.d("priorité", "tâche de fond retenue $waited ms")
    }

    /** Retient toute requête qui n'est ni la lecture, ni la connexion au NAS ; retire l'en-tête de fond avant l'envoi. */
    val interceptor = Interceptor { chain ->
        val req = chain.request()
        val tagged = req.header(BG_HEADER) != null
        if (tagged || !isPlaybackOrAuth(req)) awaitClear(chain.call())
        chain.proceed(if (tagged) req.newBuilder().removeHeader(BG_HEADER).build() else req)
    }

    /**
     * La lecture et la connexion ne sont jamais retenues. Synology : `stream.cgi` et les APIs `SYNO.API.*`. Subsonic : `stream`
     * (lecture) et `ping` (connexion et sonde). Sans cela, le flux attendrait la fin de son propre chargement.
     */
    internal fun isPlaybackOrAuth(req: Request): Boolean {
        val url = req.url
        if (url.encodedPath.endsWith("stream.cgi")) return true // lecture ; le fond (préchargement…) porte l'en-tête
        if (url.encodedPath.contains("/rest/") && url.pathSegments.last().removeSuffix(".view") in SUBSONIC_PLAYBACK_OR_AUTH) return true
        val api = url.queryParameter("api") ?: (req.body as? FormBody)?.let { body ->
            (0 until body.size).firstOrNull { body.name(it) == "api" }?.let { body.value(it) }
        }
        return api?.startsWith("SYNO.API.") == true
    }
}
