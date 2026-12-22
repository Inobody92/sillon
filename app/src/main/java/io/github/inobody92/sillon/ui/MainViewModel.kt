package io.github.inobody92.sillon.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.inobody92.sillon.data.ApiException
import io.github.inobody92.sillon.data.CertificateInfo
import io.github.inobody92.sillon.data.Backend
import io.github.inobody92.sillon.data.Credentials
import io.github.inobody92.sillon.data.MusicSource
import io.github.inobody92.sillon.data.OfflineStore
import io.github.inobody92.sillon.data.OtpRequiredException
import io.github.inobody92.sillon.data.QuickConnect
import io.github.inobody92.sillon.data.SecureStore
import io.github.inobody92.sillon.data.SessionSnapshot
import io.github.inobody92.sillon.data.SessionHolder
import io.github.inobody92.sillon.data.SubsonicClient
import io.github.inobody92.sillon.data.SubsonicCredentials
import io.github.inobody92.sillon.data.SynoClient
import io.github.inobody92.sillon.data.subsonicErrorMessage
import io.github.inobody92.sillon.data.probeCertificate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import javax.net.ssl.SSLException

/** [previousSha256] : empreinte déjà acceptée pour ce NAS, si elle existe (et qui a donc changé). */
data class CertificateRequest(val info: CertificateInfo, val previousSha256: String?)

sealed interface AuthState {
    data object Loading : AuthState
    data class LoggedOut(
        val error: String? = null,
        val otpRequired: Boolean = false,
        /** Certificat auto-signé à confirmer par l'utilisateur avant de continuer. */
        val certificate: CertificateRequest? = null,
    ) : AuthState

    /** NAS injoignable alors que des titres sont téléchargés : on propose l'écoute hors-ligne. */
    data object Offline : AuthState
    data class LoggedIn(val client: MusicSource) : AuthState
}

private const val WATCH_EVERY_MS = 15_000L

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SecureStore(app)

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    val lastUrl get() = store.lastUrl()
    val lastAccount get() = store.lastAccount()
    val lastInsecure get() = store.lastInsecure()

    /** Serveur de la dernière connexion, et ses dernières valeurs saisies (pour préremplir l'écran de connexion). */
    val lastBackend get() = store.backend()
    val lastSubsonicUrl get() = store.lastSubsonicUrl()
    val lastSubsonicAccount get() = store.lastSubsonicAccount()

    init {
        OfflineStore.init(app)
        val saved = store.load()
        if (store.backend() == Backend.SUBSONIC) {
            val sub = store.loadSubsonic()
            if (sub == null) _state.value = AuthState.LoggedOut() else connectSubsonicFast(sub)
        } else if (saved == null) {
            _state.value = AuthState.LoggedOut()
        } else {
            val snapshot = store.loadSession(sessionOwner(saved))
                ?.takeIf { !(saved.insecure && saved.pinnedSha256 == null) }
            if (snapshot != null) connectFast(saved, snapshot) else connect(saved, otp = null, silent = true)
        }
    }

    private fun sessionOwner(c: Credentials) = c.url + "|" + c.account

    /**
     * Lancement rapide : on rouvre l'application sur la dernière session connue, sans attendre le NAS (trois
     * requêtes à la suite sinon), puis on la revalide en arrière-plan. Si elle a expiré, le premier appel se
     * reconnecte tout seul.
     */
    private fun connectFast(creds: Credentials, snapshot: SessionSnapshot) {
        val live = SynoClient(creds).also { it.adopt(snapshot) }
        SessionHolder.client = live
        _state.value = AuthState.LoggedIn(live)
        viewModelScope.launch {
            try {
                val fresh = establish(creds, null)
                val fresh0 = fresh.snapshot()
                if (fresh.creds.url == live.creds.url && fresh0 != null) {
                    live.adopt(fresh0)
                } else {
                    // QuickConnect : le NAS a changé d'adresse, on bascule sur le nouveau client.
                    SessionHolder.client = fresh
                    _state.value = AuthState.LoggedIn(fresh)
                }
            } catch (_: OtpRequiredException) {
                SessionHolder.client = null
                _state.value = AuthState.LoggedOut(otpRequired = true)
            } catch (e: Exception) {
                val unreachable = e is IOException && e !is SSLException
                io.github.inobody92.sillon.data.AppLog.w("nas", "revalidation de la session au lancement échouée (injoignable=$unreachable) : ${e::class.simpleName}: ${e.message}")
                if (unreachable) {
                    // Pas de réseau : l'écran hors-ligne s'il y a des titres sur le téléphone, sinon on reste là.
                    if (OfflineStore.state.value.songs.isNotEmpty()) _state.value = AuthState.Offline
                } else {
                    SessionHolder.client = null
                    _state.value = AuthState.LoggedOut(error = if (certificateChanged(e)) describe(e) else null)
                }
            }
        }
    }

    /** Connexion complète (découverte, authentification, capacités) ; retrouve l'adresse QuickConnect si elle a changé. */
    private suspend fun establish(initial: Credentials, otp: String?): SynoClient {
        var creds = initial
        var client = SynoClient(creds)
        try {
            client.connect(otp)
        } catch (e: IOException) {
            // QuickConnect : l'adresse du NAS a pu changer (IP, port). On la retrouve une fois, puis on réessaie.
            val id = creds.quickConnectId
            if (id == null || e is SSLException) throw e
            val fresh = QuickConnect.resolve(id)
            if (fresh == null || fresh == creds.url) throw e
            creds = creds.copy(url = fresh)
            client = SynoClient(creds)
            client.connect(otp)
        }
        val saved = creds.copy(deviceId = client.deviceId)
        store.save(saved)
        store.setBackend(Backend.SYNOLOGY)
        client.snapshot()?.let { store.saveSession(sessionOwner(saved), it) }
        return client
    }

    private var pendingCertificate: Triple<Credentials, String?, CertificateRequest>? = null

    /**
     * [url] est une adresse, ou un ID QuickConnect (un mot sans point ni deux-points). Pour un NAS à certificat
     * auto-signé, la connexion attend que l'utilisateur ait confirmé l'empreinte du certificat.
     */
    fun login(url: String, account: String, password: String, insecure: Boolean, otp: String?) {
        val input = url.trim()
        _state.value = AuthState.Loading
        viewModelScope.launch {
            var quickConnectId: String? = null
            val base = if (QuickConnect.looksLikeId(input)) {
                quickConnectId = input
                QuickConnect.resolve(input) ?: run {
                    _state.value = AuthState.LoggedOut(
                        error = "QuickConnect : « $input » est introuvable ou injoignable. Vérifie l'ID, ou utilise l'adresse du NAS.",
                    )
                    return@launch
                }
            } else {
                try {
                    SynoClient.normalizeUrl(input)
                } catch (e: IllegalArgumentException) {
                    _state.value = AuthState.LoggedOut(error = e.message)
                    return@launch
                }
            }
            // On réutilise le device de confiance enregistré pour ce même compte et ce même NAS.
            val previous = store.load()
            val deviceId = previous?.takeIf { it.url == base && it.account == account }?.deviceId
            // QuickConnect fournit un certificat valide : l'option « auto-signé » ne s'applique qu'à une adresse directe.
            val creds = Credentials(base, account, password, insecure && quickConnectId == null, deviceId, null, quickConnectId)
            if (creds.insecure) askToTrustCertificate(creds, otp?.ifBlank { null }) else connect(creds, otp?.ifBlank { null }, silent = false)
        }
    }

    private suspend fun askToTrustCertificate(creds: Credentials, otp: String?) {
        val info = try {
            probeCertificate(creds.url)
        } catch (e: Exception) {
            _state.value = AuthState.LoggedOut(error = "Impossible de lire le certificat du NAS : ${e.message ?: "erreur réseau"}")
            return
        }
        val known = store.load()?.takeIf { it.url == creds.url }?.pinnedSha256
        if (known != null && known.equals(info.sha256, ignoreCase = true)) {
            // Même certificat que celui déjà accepté : inutile de reposer la question.
            connect(creds.copy(pinnedSha256 = known), otp, silent = false)
            return
        }
        val request = CertificateRequest(info, previousSha256 = known)
        pendingCertificate = Triple(creds, otp, request)
        _state.value = AuthState.LoggedOut(certificate = request)
    }

    fun confirmCertificate() {
        val (creds, otp, request) = pendingCertificate ?: return
        pendingCertificate = null
        connect(creds.copy(pinnedSha256 = request.info.sha256), otp, silent = false)
    }

    fun rejectCertificate() {
        pendingCertificate = null
        _state.value = AuthState.LoggedOut()
    }

    /**
     * Surveille le NAS tant que l'application est visible (à appeler depuis un scope lié à l'écran). Réseau trop faible
     * pour qu'il réponde, deux sondes de suite : on passe en mode hors ligne s'il y a des titres sur le téléphone, au
     * lieu de laisser les écrans attendre un NAS qui ne répond pas. Il répond de nouveau de façon stable : on se reconnecte.
     */
    suspend fun watchNas() {
        val dog = io.github.inobody92.sillon.data.NasWatchdog()
        while (true) {
            kotlinx.coroutines.delay(WATCH_EVERY_MS)
            when (val s = _state.value) {
                is AuthState.LoggedIn -> {
                    val ok = s.client.reachable()
                    if (!ok) io.github.inobody92.sillon.data.AppLog.w("nas", "sonde : le NAS ne répond pas (en ligne)")
                    val down = dog.onlineProbe(ok)
                    // L'état a pu changer pendant la sonde (déconnexion, autre bascule).
                    if (down && _state.value === s && OfflineStore.state.value.songs.isNotEmpty()) {
                        io.github.inobody92.sillon.data.AppLog.w("nas", "bascule en mode hors ligne (2 sondes ratées)")
                        _state.value = AuthState.Offline
                    }
                }
                AuthState.Offline -> {
                    val probe = savedClient() ?: continue
                    val ok = probe.reachable()
                    val up = dog.offlineProbe(ok)
                    if (up && _state.value == AuthState.Offline) {
                        io.github.inobody92.sillon.data.AppLog.i("nas", "le NAS répond de nouveau : reconnexion")
                        retryConnection()
                    }
                }
                else -> dog.reset()
            }
        }
    }

    /** Depuis l'écran hors-ligne : retente la connexion avec les identifiants enregistrés. */
    fun retryConnection() {
        if (store.backend() == Backend.SUBSONIC) {
            store.loadSubsonic()?.let { connectSubsonic(it, silent = true) } ?: run { _state.value = AuthState.LoggedOut() }
        } else {
            store.load()?.let { connect(it, otp = null, silent = true) } ?: run { _state.value = AuthState.LoggedOut() }
        }
    }

    /** Un client construit avec les identifiants enregistrés, sans connexion : sert à sonder le serveur. */
    private fun savedClient(): MusicSource? =
        if (store.backend() == Backend.SUBSONIC) {
            store.loadSubsonic()?.let { SubsonicClient(it.url, it.account, it.password) }
        } else {
            store.load()?.let { SynoClient(it) }
        }

    // --- Subsonic (Navidrome…) : pas de session ni d'OTP, un jeton accompagne chaque requête --------------

    /**
     * Rouvre l'application sur les identifiants enregistrés, sans attendre le serveur, puis les revalide en arrière-plan.
     * Seul un refus du serveur ramène à l'écran de connexion : un serveur injoignable laisse l'application ouverte
     * (ou propose l'écoute hors ligne s'il y a des titres sur le téléphone).
     */
    private fun connectSubsonicFast(creds: SubsonicCredentials) {
        val live = SubsonicClient(creds.url, creds.account, creds.password)
        SessionHolder.client = live
        _state.value = AuthState.LoggedIn(live)
        viewModelScope.launch {
            try {
                live.refreshSession()
            } catch (e: Exception) {
                val unreachable = e is IOException && e !is SSLException
                io.github.inobody92.sillon.data.AppLog.w("nas", "revalidation Subsonic au lancement échouée (injoignable=$unreachable) : ${e::class.simpleName}: ${e.message}")
                if (unreachable) {
                    if (OfflineStore.state.value.songs.isNotEmpty()) _state.value = AuthState.Offline
                } else {
                    SessionHolder.client = null
                    _state.value = AuthState.LoggedOut(error = subsonicErrorMessage(e))
                }
            }
        }
    }

    private fun connectSubsonic(creds: SubsonicCredentials, silent: Boolean) {
        _state.value = AuthState.Loading
        viewModelScope.launch {
            try {
                val client = SubsonicClient(creds.url, creds.account, creds.password)
                client.connect()
                store.saveSubsonic(creds)
                store.setBackend(Backend.SUBSONIC)
                SessionHolder.client = client
                io.github.inobody92.sillon.data.AppLog.i("nas", "session Subsonic ouverte (silencieuse=$silent)")
                _state.value = AuthState.LoggedIn(client)
            } catch (e: Exception) {
                val unreachable = e is IOException && e !is SSLException
                io.github.inobody92.sillon.data.AppLog.w("nas", "connexion Subsonic échouée (silencieuse=$silent, injoignable=$unreachable) : ${e::class.simpleName}: ${e.message}")
                _state.value = if (silent && unreachable && OfflineStore.state.value.songs.isNotEmpty()) {
                    AuthState.Offline
                } else {
                    AuthState.LoggedOut(error = subsonicErrorMessage(e))
                }
            }
        }
    }

    fun loginSubsonic(url: String, account: String, password: String) {
        val base = try {
            SubsonicClient.normalizeBaseUrl(url)
        } catch (e: IllegalArgumentException) {
            _state.value = AuthState.LoggedOut(error = e.message)
            return
        }
        connectSubsonic(SubsonicCredentials(base, account.trim(), password), silent = false)
    }

    fun logout() {
        val current = (_state.value as? AuthState.LoggedIn)?.client
        store.forgetPassword()
        SessionHolder.client = null
        _state.value = AuthState.LoggedOut()
        // Subsonic n'a pas de session à fermer : seul Synology a une déconnexion côté serveur.
        if (current is SynoClient) viewModelScope.launch { current.logout() }
    }

    private fun connect(initial: Credentials, otp: String?, silent: Boolean) {
        // Réglage hérité d'une ancienne version (confiance aveugle) : on exige de confirmer le certificat.
        if (initial.insecure && initial.pinnedSha256 == null) {
            _state.value = AuthState.LoggedOut(
                error = "Ce NAS utilise un certificat auto-signé : reconnecte-toi pour en confirmer l'empreinte.",
            )
            return
        }
        _state.value = AuthState.Loading
        viewModelScope.launch {
            try {
                val client = establish(initial, otp)
                SessionHolder.client = client
                io.github.inobody92.sillon.data.AppLog.i("nas", "session ouverte (silencieuse=$silent)")
                _state.value = AuthState.LoggedIn(client)
            } catch (_: OtpRequiredException) {
                _state.value = AuthState.LoggedOut(otpRequired = true)
            } catch (e: Exception) {
                // Reconnexion automatique impossible faute de réseau : si des titres sont sur le téléphone, on les propose.
                val unreachable = e is IOException && e !is SSLException
                io.github.inobody92.sillon.data.AppLog.w("nas", "ouverture de session échouée (silencieuse=$silent, injoignable=$unreachable) : ${e::class.simpleName}: ${e.message}")
                _state.value = if (silent && unreachable && OfflineStore.state.value.songs.isNotEmpty()) {
                    AuthState.Offline
                } else {
                    // Un certificat qui change est un événement de sécurité : on l'annonce même en reconnexion automatique.
                    AuthState.LoggedOut(error = if (silent && !certificateChanged(e)) null else describe(e))
                }
            }
        }
    }

    private fun certificateChanged(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.any { it.message?.contains("a changé") == true }

    private fun describe(e: Exception): String = when (e) {
        is ApiException -> when (e.code) {
            400 -> "Identifiants incorrects"
            401 -> "Ce compte est désactivé"
            402 -> "Permission refusée"
            404 -> "Code OTP incorrect"
            406 -> "L'authentification en deux étapes est obligatoire sur ce compte"
            else -> e.message ?: "Erreur ${e.code}"
        }
        is SSLException ->
            if (certificateChanged(e)) {
                "Le certificat du NAS n'est plus celui que tu avais accepté. Si ce changement est normal, reconnecte-toi pour le confirmer."
            } else {
                "Certificat non reconnu. S'il est auto-signé, active l'option dédiée."
            }
        is IOException -> "Impossible de joindre le NAS : vérifie l'adresse, le port et ta connexion"
        else -> e.message ?: "Erreur inconnue"
    }
}
