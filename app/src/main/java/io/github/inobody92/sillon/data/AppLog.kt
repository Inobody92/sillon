package io.github.inobody92.sillon.data

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.util.Log
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.net.InetSocketAddress
import java.net.Proxy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Journal de l'application, écrit dans des fichiers : de quoi comprendre après coup ce qui s'est passé, sans logcat ni téléphone
 * branché. Dossier : `Android/data/<appli>/files/logs/` (lisible avec `adb pull`). Cinq fichiers de 1 Mo au plus, le plus ancien
 * est écrasé. Jamais de mot de passe, de sid ni d'adresse de NAS : seulement des chemins d'API et des ports.
 */
object AppLog {

    private const val FILE = "sillon.log"
    private const val MAX_BYTES = 1_000_000L
    private const val KEEP = 5

    private val lock = Any()
    private val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "AppLog").apply { isDaemon = true } }

    private var dir: File? = null
    private var writer: BufferedWriter? = null
    private var written = 0L
    private var started = false
    private var lastNetwork = ""

    fun init(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            if (started) return
            started = true
            dir = (app.getExternalFilesDir("logs") ?: File(app.filesDir, "logs")).apply { mkdirs() }
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            writeNow("E", "crash", "exception non rattrapée dans ${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
        val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
        i("app", "démarrage v$version, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.SDK_INT}, qualité Wi-Fi=${AppSettings.wifiQuality.value} mobile=${AppSettings.mobileQuality.value}")
        logExitReasons(app)
        watchNetwork(app)
    }

    /** Fichiers du journal qui existent (le plus récent d'abord), pour les envoyer au NAS : voir [LogUploader]. */
    fun files(): List<File> {
        val folder = synchronized(lock) { dir } ?: return emptyList()
        return (listOf(FILE) + (1 until KEEP).map { "sillon.$it.log" }).map { File(folder, it) }.filter { it.isFile }
    }

    fun d(tag: String, msg: String) = log("D", tag, msg, null)
    fun i(tag: String, msg: String) = log("I", tag, msg, null)
    fun w(tag: String, msg: String, t: Throwable? = null) = log("W", tag, msg, t)
    fun e(tag: String, msg: String, t: Throwable? = null) = log("E", tag, msg, t)

    private fun log(level: String, tag: String, msg: String, t: Throwable?) {
        val priority = when (level) { "E" -> Log.ERROR; "W" -> Log.WARN; "D" -> Log.DEBUG; else -> Log.INFO }
        Log.println(priority, "Sillon", "$tag: $msg" + if (t != null) "\n" + Log.getStackTraceString(t) else "")
        val at = System.currentTimeMillis()
        executor.execute { write(at, level, tag, msg, t) }
    }

    /** Écriture immédiate, pour un plantage : le processus peut s'arrêter juste après. */
    private fun writeNow(level: String, tag: String, msg: String, t: Throwable?) =
        runCatching { write(System.currentTimeMillis(), level, tag, msg, t) }

    private fun write(at: Long, level: String, tag: String, msg: String, t: Throwable?) {
        synchronized(lock) {
            val folder = dir ?: return
            try {
                val out = writer ?: BufferedWriter(FileWriter(File(folder, FILE), true)).also {
                    writer = it
                    written = File(folder, FILE).length()
                }
                val line = buildString {
                    append(format.format(Date(at))).append(' ').append(level).append('/').append(tag).append(' ').append(msg)
                    if (t != null) append('\n').append(Log.getStackTraceString(t).trimEnd())
                    append('\n')
                }
                out.write(line)
                out.flush()
                written += line.length
                if (written > MAX_BYTES) rotate(folder)
            } catch (_: Exception) {
                // Le journal ne doit jamais faire planter l'application.
                writer = null
            }
        }
    }

    private fun rotate(folder: File) {
        runCatching { writer?.close() }
        writer = null
        File(folder, "sillon.${KEEP - 1}.log").delete()
        for (n in KEEP - 2 downTo 1) File(folder, "sillon.$n.log").renameTo(File(folder, "sillon.${n + 1}.log"))
        File(folder, FILE).renameTo(File(folder, "sillon.1.log"))
        written = 0L
    }

    /** Pourquoi le processus s'est arrêté les fois précédentes (plantage, blocage, manque de mémoire, arrêt forcé). */
    private fun logExitReasons(app: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        runCatching {
            val prefs = app.getSharedPreferences("sillon_applog", Context.MODE_PRIVATE)
            val last = prefs.getLong("exitTs", 0L)
            val infos = app.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(app.packageName, 0, 10)
                .filter { it.timestamp > last }
            infos.reversed().forEach { info ->
                i("fin-processus", "${format.format(Date(info.timestamp))} ${info.processName} : ${exitReason(info.reason)} (importance ${info.importance}) ${info.description.orEmpty()}")
            }
            infos.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong("exitTs", it).apply() }
        }
    }

    private fun exitReason(code: Int) = when (code) {
        1 -> "sortie volontaire"; 2 -> "signal"; 3 -> "manque de mémoire"; 4 -> "PLANTAGE"; 5 -> "plantage natif"
        6 -> "ANR (application bloquée)"; 7 -> "échec d'initialisation"; 8 -> "changement de permission"
        9 -> "ressources excessives"; 10 -> "arrêt demandé par l'utilisateur"; 11 -> "arrêt utilisateur"
        12 -> "dépendance morte"; 13 -> "autre arrêt système"; 14 -> "gel"; 15 -> "changement de paquet"
        16 -> "mise à jour du paquet"; else -> "raison $code"
    }

    /** Réseau par défaut : Wi-Fi ou mobile, validé par Android ou non, portail captif (Wi-Fi de gare, de train, d'hôtel). */
    private fun watchNetwork(app: Context) {
        runCatching {
            val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val kind = when {
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                        else -> "autre"
                    }
                    val s = "réseau par défaut : $kind, validé=${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)}, " +
                        "portail captif=${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)}, " +
                        "non mesuré=${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)}"
                    val changed = synchronized(lock) { (s != lastNetwork).also { lastNetwork = s } }
                    if (changed) i("réseau", s)
                }

                override fun onLost(network: Network) {
                    synchronized(lock) { lastNetwork = "" }
                    w("réseau", "plus de réseau par défaut")
                }
            })
        }
    }

    /** Écouteur OkHttp : n'écrit que les échecs, les erreurs HTTP et les réponses lentes (jamais le contenu ni le sid). */
    val http: EventListener.Factory = EventListener.Factory { HttpListener() }

    private class HttpListener : EventListener() {
        private var t0 = 0L
        private var label = ""
        private fun ms() = SystemClock.elapsedRealtime() - t0

        override fun callStart(call: Call) {
            t0 = SystemClock.elapsedRealtime()
            label = describe(call.request())
        }

        override fun connectFailed(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: okhttp3.Protocol?, ioe: java.io.IOException) {
            w("http", "connexion impossible vers le port ${inetSocketAddress.port} après ${ms()} ms : ${ioe::class.simpleName}: ${ioe.message} [$label]")
        }

        override fun callFailed(call: Call, ioe: java.io.IOException) {
            if (call.isCanceled()) return // annulé exprès (défilement, titre suivant) : pas une panne
            w("http", "échec après ${ms()} ms : ${ioe::class.simpleName}: ${ioe.message} [$label]")
        }

        override fun responseHeadersEnd(call: Call, response: Response) {
            if (response.code >= 400 || ms() > 1_500) w("http", "réponse ${response.code} après ${ms()} ms [$label]")
        }

        private fun describe(req: Request): String {
            val u = req.url
            val api = listOfNotNull(u.queryParameter("api"), u.queryParameter("method")).joinToString(".")
            return "${req.method} ${u.encodedPath.substringAfterLast('/')}${if (api.isNotEmpty()) " ($api)" else ""} :${u.port}"
        }
    }
}
