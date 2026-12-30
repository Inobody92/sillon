package io.github.inobody92.sillon.dream

import android.content.Context
import android.graphics.Bitmap
import android.service.dreams.DreamService
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil3.ImageLoader
import io.github.inobody92.sillon.data.AppSettings
import io.github.inobody92.sillon.playback.PlayerController
import io.github.inobody92.sillon.ui.SillonTheme
import io.github.inobody92.sillon.ui.Turntable
import io.github.inobody92.sillon.widget.WidgetStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Écran de veille (Réglages › Affichage › Économiseur d'écran) : pendant la charge ou sur un dock, la platine vinyle tourne
 * en plein écran, sur fond noir. Il lit le même service de lecture que l'application ; aucun contrôle (un toucher réveille
 * le téléphone), c'est un cadre, pas un lecteur. Le contenu se déplace lentement pour ne pas marquer un écran OLED.
 */
class SillonDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {

    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    private var player: PlayerController? = null

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedState.performAttach()
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false   // un toucher quitte l'écran de veille
        isFullscreen = true
        AppSettings.init(applicationContext)
        WidgetStore.ensureLoaded(applicationContext)
        val controller = PlayerController(applicationContext).also { player = it }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@SillonDream)
            setViewTreeSavedStateRegistryOwner(this@SillonDream)
            setContent {
                val dynamic by AppSettings.dynamicColors.collectAsStateWithLifecycle()
                val accent by AppSettings.accent.collectAsStateWithLifecycle()
                // Toujours sombre : fond noir, c'est un écran qui reste allumé.
                SillonTheme(dark = true, dynamicColors = dynamic, accent = accent) { DreamContent(controller) }
            }
        }
        setContentView(view)
        registry.currentState = Lifecycle.State.RESUMED
    }

    override fun onDetachedFromWindow() {
        registry.currentState = Lifecycle.State.DESTROYED
        player?.release()
        player = null
        super.onDetachedFromWindow()
    }
}

@Composable
private fun DreamContent(player: PlayerController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ui by player.ui.collectAsStateWithLifecycle()
    val cover by WidgetStore.cover.collectAsStateWithLifecycle()
    val imageLoader = remember { ImageLoader.Builder(context).build() }
    val artwork by produceState<String?>(null, cover) { value = cover?.let { withContext(Dispatchers.IO) { coverFile(context, it) } } }

    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(ui.isPlaying, ui.mediaId) {
        position = player.positionMs()
        while (ui.isPlaying) {
            delay(1000)
            position = player.positionMs()
        }
    }

    // Décalage très lent (quelques dizaines de dp sur plusieurs minutes) : ni visible ni gênant, mais les pixels ne restent pas fixes.
    val drift = rememberInfiniteTransition(label = "dérive")
    val dx by drift.animateFloat(-1f, 1f, infiniteRepeatable(tween(170_000, easing = LinearEasing), RepeatMode.Reverse), label = "x")
    val dy by drift.animateFloat(-1f, 1f, infiniteRepeatable(tween(230_000, easing = LinearEasing), RepeatMode.Reverse), label = "y")

    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(32.dp).offset(x = (dx * 24).dp, y = (dy * 24).dp)) {
            val wide = maxWidth > maxHeight
            val disc = if (wide) minOf(maxHeight, maxWidth * 0.55f) else minOf(maxWidth, maxHeight * 0.6f)
            val label: @Composable () -> Unit = {
                Column(
                    Modifier.widthIn(max = 520.dp),
                    horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        if (ui.hasItem) ui.title else "Rien en lecture",
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White.copy(alpha = if (ui.hasItem) 0.95f else 0.5f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = if (wide) TextAlign.Start else TextAlign.Center,
                    )
                    if (ui.hasItem && ui.artist.isNotBlank()) {
                        Text(
                            ui.artist,
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            val turntable: @Composable () -> Unit = {
                Box(Modifier.size(disc)) {
                    Turntable(
                        artwork = if (ui.hasItem) artwork else null,
                        imageLoader = imageLoader,
                        playing = ui.isPlaying,
                        positionMs = position,
                        durationMs = ui.durationMs,
                        onSeek = {},
                        onTogglePlay = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(48.dp, Alignment.CenterHorizontally)) {
                    turntable()
                    Box(Modifier.weight(1f, fill = false)) { label() }
                }
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically)) {
                    turntable()
                    label()
                }
            }
        }
    }
}

/**
 * Écrit la pochette dans un fichier propre à ce bitmap et renvoie son adresse : le chargeur d'images met les pochettes en
 * cache par adresse, un nom fixe afficherait toujours la première. On ne garde que le dernier fichier.
 */
private fun coverFile(context: Context, bitmap: Bitmap): String {
    val dir = File(context.cacheDir, "dream").also { it.mkdirs() }
    val file = File(dir, "cover-${System.identityHashCode(bitmap)}.png")
    if (!file.exists()) {
        dir.listFiles()?.forEach { it.delete() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    return file.toUri().toString()
}
