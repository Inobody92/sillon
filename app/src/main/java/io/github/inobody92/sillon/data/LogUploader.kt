package io.github.inobody92.sillon.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Envoie le journal de l'application (voir [AppLog]) au NAS, pour le lire sans `adb pull` : dans le dossier personnel de
 * l'utilisateur, à côté du profil Sillon, sous `/home/.sillon/logs/<modèle du téléphone>/` (mêmes noms de fichiers que sur le
 * téléphone, remplacés à chaque envoi : le NAS garde donc les mêmes cinq fichiers de 1 Mo au plus).
 *
 * Quand : une fois connecté au NAS (au démarrage) et quand l'application passe en arrière-plan, au plus une fois toutes les
 * [MIN_INTERVAL_MS]. Quoi : seulement les fichiers qui ont changé depuis le dernier envoi réussi. Si le NAS ne répond pas,
 * rien n'est perdu : le journal reste sur le téléphone et part au prochain essai.
 */
object LogUploader {

    private const val DIR = "/home/.sillon/logs"
    private const val MIN_INTERVAL_MS = 10 * 60_000L
    private const val PREFS = "sillon_logupload"
    private const val KEY_SENT = "sent"
    private const val TAG = "SillonLogs"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var prefs: SharedPreferences? = null
    private var lastRun = 0L

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /**
     * Demande un envoi. [force] ignore l'intervalle minimal (démarrage de l'application) ; sans client connecté, ne fait rien.
     */
    fun request(force: Boolean = false) {
        scope.launch { lock.withLock { run(force) } }
    }

    private suspend fun run(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRun < MIN_INTERVAL_MS) return
        // Les journaux partent dans l'espace de l'utilisateur sur le serveur : sans cette capacité (Subsonic), ils restent sur le téléphone.
        val userFiles = SessionHolder.client?.files ?: return
        val store = prefs ?: return
        val sent = decodeSent(store.getString(KEY_SENT, null))
        val files = AppLog.files().associateBy { it.name }
        val todo = pending(files.mapValues { Sig(it.value.length(), it.value.lastModified()) }, sent)
        lastRun = now
        if (todo.isEmpty()) return
        val remote = remoteDir(Build.MODEL)
        var done = 0
        for (name in todo) {
            val file = files[name] ?: continue
            // La signature est prise avant la lecture : si le fichier grossit pendant l'envoi, il repartira au prochain tour.
            val sig = Sig(file.length(), file.lastModified())
            try {
                userFiles.nasFileWrite(remote, name, file.readBytes())
                sent[name] = sig
                done++
            } catch (e: Exception) {
                // NAS injoignable (ou fichier tourné entre-temps) : on s'arrête là, le reste partira au prochain essai.
                Log.w(TAG, "envoi du journal impossible ($name) : ${e.message}")
                break
            }
        }
        sent.keys.retainAll(files.keys)   // un fichier qui n'existe plus sur le téléphone n'a plus de signature à comparer
        store.edit().putString(KEY_SENT, encodeSent(sent)).apply()
        if (done > 0) Log.i(TAG, "journal envoyé au NAS : $done fichier(s) dans $remote")
    }

    /** Taille et date de modification d'un fichier du journal : deux fichiers de même nom sont identiques si elles sont égales. */
    internal data class Sig(val length: Long, val modified: Long)

    /** Noms des fichiers à envoyer : nouveaux, ou changés depuis le dernier envoi réussi. Le plus ancien d'abord. */
    internal fun pending(current: Map<String, Sig>, sent: Map<String, Sig>): List<String> =
        current.filter { (name, sig) -> sent[name] != sig }.keys.sortedByDescending { it }

    /** Dossier du NAS pour ce téléphone : le modèle, sans caractère qui gênerait File Station. */
    internal fun remoteDir(model: String?): String {
        val clean = model.orEmpty().trim().replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').take(40)
        return "$DIR/${clean.ifEmpty { "telephone" }}"
    }

    internal fun encodeSent(sent: Map<String, Sig>): String =
        sent.entries.joinToString("\n") { "${it.key}|${it.value.length}|${it.value.modified}" }

    internal fun decodeSent(text: String?): MutableMap<String, Sig> {
        val out = HashMap<String, Sig>()
        text.orEmpty().lineSequence().forEach { line ->
            val p = line.split('|')
            if (p.size == 3) {
                val length = p[1].toLongOrNull()
                val modified = p[2].toLongOrNull()
                if (length != null && modified != null) out[p[0]] = Sig(length, modified)
            }
        }
        return out
    }
}
