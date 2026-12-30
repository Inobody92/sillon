package io.github.inobody92.sillon.playback

import android.content.Context
import android.util.Log
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastState
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Diffusion vers un Chromecast (SDK Google Cast). Tout est protégé : sans Google Play Services ou si le SDK échoue,
 * [UiState.supported] reste faux et l'application marche exactement comme avant. À utiliser depuis le thread principal.
 *
 * Le bouton de Google (MediaRouteButton) demande un thème AppCompat que l'application n'a pas : le choix de l'appareil est
 * donc fait par un petit sélecteur maison, avec les routes de MediaRouter ; le SDK démarre la session dès qu'une route Cast
 * est sélectionnée.
 */
object CastSupport {
    private const val TAG = "SillonCast"

    data class Device(val id: String, val name: String, val detail: String?, val selected: Boolean)
    data class UiState(
        val supported: Boolean = false,
        val connecting: Boolean = false,
        /** Nom de l'appareil quand la diffusion est en cours. */
        val connectedName: String? = null,
        val devices: List<Device> = emptyList(),
    )

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    @Volatile private var context: CastContext? = null
    private val waiting = CopyOnWriteArrayList<(CastContext) -> Unit>()
    private var started = false
    private var router: MediaRouter? = null
    private var scanning = false

    private val routeCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
    }

    /** Prépare le SDK (une seule fois). Sans effet, sans erreur, si Google Play Services n'est pas là. */
    @Synchronized
    fun init(app: Context) {
        if (started) return
        started = true
        try {
            if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(app) != ConnectionResult.SUCCESS) {
                Log.i(TAG, "Google Play Services absent : diffusion indisponible")
                return
            }
            CastContext.getSharedInstance(app, Executors.newSingleThreadExecutor())
                .addOnSuccessListener { ready(app, it) }
                .addOnFailureListener { Log.w(TAG, "SDK Cast indisponible", it) }
        } catch (t: Throwable) {
            Log.w(TAG, "SDK Cast indisponible", t)
        }
    }

    private fun ready(app: Context, ctx: CastContext) {
        try {
            router = MediaRouter.getInstance(app)
            context = ctx
            ctx.addCastStateListener { publish() }
            publish()
            waiting.forEach { it(ctx) }
            waiting.clear()
        } catch (t: Throwable) {
            context = null
            Log.w(TAG, "SDK Cast indisponible", t)
        }
    }

    /** Exécute [block] dès que le SDK est prêt (tout de suite s'il l'est déjà). Jamais si le SDK est indisponible. */
    fun whenReady(block: (CastContext) -> Unit) {
        val ctx = context
        if (ctx != null) block(ctx) else waiting.add(block)
    }

    private fun publish() {
        val ctx = context ?: return
        val sel = ctx.mergedSelector
        val devices = if (scanning && sel != null) {
            router?.routes.orEmpty().filter { !it.isDefaultOrBluetooth && it.matchesSelector(sel) }
                .map { Device(it.id, it.name, it.description, it.isSelected) }
        } else {
            emptyList()
        }
        val state = ctx.castState
        _ui.value = UiState(
            supported = true,
            connecting = state == CastState.CONNECTING,
            connectedName = if (state == CastState.CONNECTED) ctx.sessionManager.currentCastSession?.castDevice?.friendlyName ?: "Appareil Cast" else null,
            devices = devices,
        )
    }

    /** Cherche activement les appareils (à appeler tant que le sélecteur est ouvert : ça consomme de la batterie). */
    fun startDiscovery() {
        val sel = context?.mergedSelector ?: return
        if (scanning) return
        scanning = true
        router?.addCallback(sel, routeCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        publish()
    }

    fun stopDiscovery() {
        if (!scanning) return
        scanning = false
        router?.removeCallback(routeCallback)
        publish()
    }

    fun select(id: String) {
        val r = router ?: return
        r.routes.firstOrNull { it.id == id }?.let { r.selectRoute(it) }
    }

    /** Arrête la diffusion : la file revient sur le téléphone. */
    fun disconnect() {
        context?.sessionManager?.endCurrentSession(true)
    }
}
