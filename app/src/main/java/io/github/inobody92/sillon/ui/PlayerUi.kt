package io.github.inobody92.sillon.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.foundation.background
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.Player
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import io.github.inobody92.sillon.playback.MediaItems
import io.github.inobody92.sillon.playback.PlayerController
import io.github.inobody92.sillon.playback.PlayerUi
import io.github.inobody92.sillon.playback.SleepState
import io.github.inobody92.sillon.data.AppSettings
import io.github.inobody92.sillon.data.PlayerVisual
import io.github.inobody92.sillon.data.Album
import io.github.inobody92.sillon.data.Hidden
import io.github.inobody92.sillon.data.MusicSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Position de lecture rafraîchie deux fois par seconde tant qu'on affiche le lecteur. */
@Composable
private fun rememberPosition(player: PlayerController, active: Boolean): Long {
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) {
        while (active) {
            position = player.positionMs()
            delay(500)
        }
    }
    return position
}

/**
 * Le mini-lecteur qui se déplie quand une lecture démarre et se replie en douceur quand elle s'arrête (balayage compris).
 * Il garde le dernier titre affiché le temps de l'animation de sortie.
 */
@Composable
fun AnimatedMiniPlayer(
    ui: PlayerUi,
    player: PlayerController,
    imageLoader: ImageLoader,
    onOpen: () -> Unit,
) {
    var last by remember { mutableStateOf(ui) }
    if (ui.hasItem) last = ui
    AnimatedVisibility(
        visible = ui.hasItem,
        enter = expandVertically(tween(220)) + fadeIn(tween(220)),
        exit = shrinkVertically(tween(220)) + fadeOut(tween(160)),
    ) {
        MiniPlayer(last, player, imageLoader, onOpen)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiniPlayer(
    ui: PlayerUi,
    player: PlayerController,
    imageLoader: ImageLoader,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val position = rememberPosition(player, active = ui.isPlaying)
    // Balayage vers la droite : ferme le lecteur (arrête la lecture et vide la file), comme YouTube mobile.
    val dismiss = rememberSwipeToDismissBoxState(
        positionalThreshold = { width -> width * 0.35f },   // un balayage franc suffit, pas besoin d'aller à mi-écran
        confirmValueChange = { target ->
            if (target == SwipeToDismissBoxValue.StartToEnd) {
                player.stopAndClear()
                true
            } else {
                false
            }
        },
    )
    SwipeToDismissBox(
        state = dismiss,
        modifier = modifier,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {},
    ) {
    // Sans fond propre : il glisse sur la même surface que la barre de navigation, sans bande de couleur différente, et
    // s'estompe en avançant.
    // L'estompage suit le décalage réel (`progress` vaut 1 au repos : la barre resterait fantôme).
    var barWidth by remember { mutableFloatStateOf(1f) }
    Column(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { barWidth = it.width.toFloat().coerceAtLeast(1f) }
            .graphicsLayer {
                val offset = runCatching { dismiss.requireOffset() }.getOrDefault(0f)
                alpha = 1f - 0.85f * (offset / barWidth).coerceIn(0f, 1f)
            }
            .clickable(onClick = onOpen),
    ) {
        LinearProgressIndicator(
            progress = { if (ui.durationMs > 0) (position.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth().height(2.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(
                url = ui.artwork,
                imageLoader = imageLoader,
                contentDescription = null,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
            )
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(ui.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    ui.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = player::togglePlay) {
                Icon(
                    if (ui.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (ui.isPlaying) "Pause" else "Lecture",
                )
            }
            IconButton(onClick = player::next, enabled = ui.hasNext) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Suivant")
            }
        }
    }
    }
}

@Composable
fun NowPlayingScreen(
    ui: PlayerUi,
    player: PlayerController,
    imageLoader: ImageLoader,
    client: MusicSource?,
    sleep: SleepState,
    onSetSleep: (mode: String, minutes: Int) -> Unit,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddToPlaylist: ((mediaId: String) -> Unit)?,
    onOpenEqualizer: () -> Unit,
    /** Ouvre l'album du titre en cours (toucher la pochette ou le nom de l'album). Null : pas de navigation. */
    onOpenAlbum: ((Album) -> Unit)? = null,
    /** Ouvre la discographie de l'artiste du titre en cours (toucher son nom). */
    onOpenArtist: ((String) -> Unit)? = null,
) {
    val openAlbum: (() -> Unit)? = onOpenAlbum?.takeIf { ui.album.isNotBlank() }?.let { open ->
        { open(Album(ui.album, ui.albumArtist, ui.artist, 0, ui.albumId)) }
    }
    val artistName = ui.artist.ifBlank { ui.albumArtist }
    val openArtist: (() -> Unit)? = onOpenArtist?.takeIf { artistName.isNotBlank() }?.let { open -> { open(artistName) } }
    var showSleepDialog by remember { mutableStateOf(false) }
    val position = rememberPosition(player, active = true)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    val landscape = rememberWindowShape().sideBySide
    val visual by AppSettings.playerVisual.collectAsStateWithLifecycle()

    // Les morceaux de l'écran sont définis une fois et assemblés en portrait (une colonne) ou en paysage (deux colonnes).
    val topBar: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Réduire")
            }
            // Affiche l'icône du mode suivant : platine, égaliseur, pochette, puis retour à la platine.
            val next = PlayerVisual.entries[(visual.ordinal + 1) % PlayerVisual.entries.size]
            Row {
                CastButton()
                IconButton(onClick = onOpenEqualizer) {
                    Icon(Icons.Filled.Tune, contentDescription = "Égaliseur et préréglages")
                }
                IconButton(onClick = { AppSettings.setPlayerVisual(next) }) {
                    Icon(
                        when (next) {
                            PlayerVisual.TURNTABLE -> Icons.Filled.Album
                            PlayerVisual.EQUALIZER -> Icons.Filled.GraphicEq
                            PlayerVisual.COVER -> Icons.Filled.Image
                        },
                        contentDescription = "Affichage : ${next.label}",
                    )
                }
            }
        }
    }

    val visualBlock: @Composable (Modifier) -> Unit = { modifier ->
        if (visual == PlayerVisual.EQUALIZER) {
            EqualizerView(playing = ui.isPlaying, onTogglePlay = player::togglePlay, modifier = modifier)
        } else if (visual == PlayerVisual.TURNTABLE) {
            Turntable(
                artwork = ui.artwork,
                imageLoader = imageLoader,
                playing = ui.isPlaying,
                positionMs = position,
                durationMs = ui.durationMs,
                onSeek = player::seekTo,
                onTogglePlay = player::togglePlay,
                onCoverClick = openAlbum,
                modifier = modifier,
                onSwipeDown = onClose,
            )
        } else {
            CoverImage(
                url = ui.artwork,
                imageLoader = imageLoader,
                contentDescription = ui.album,
                modifier = modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                    .then(if (openAlbum != null) Modifier.clickable(onClick = openAlbum) else Modifier),
            )
        }
    }

    val titleBlock: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    ui.title,
                    style = if (landscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                    maxLines = if (landscape) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    ui.artist,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (openArtist != null) Modifier.clickable(onClick = openArtist) else Modifier,
                )
            }
            if (ui.mediaId.isNotBlank()) LikeButton(ui.mediaId, client)
            if (ui.mediaId.isNotBlank() && client != null) {
                val hidden = rememberIsHidden(ui.mediaId)
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(
                            Icons.Filled.VisibilityOff,
                            contentDescription = "Masquer : ne plus jamais l'écouter",
                            tint = if (hidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HideRulesMenu(
                        expanded = menu,
                        onDismiss = { menu = false },
                        album = Album(ui.album, ui.albumArtist, ui.artist, 0, ui.albumId),
                        artistName = ui.albumArtist.ifBlank { ui.artist },
                        extraItems = {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(if (hidden) "Ne plus masquer ce titre" else "Masquer ce titre") },
                                onClick = {
                                    menu = false
                                    Hidden.toggle(client, ui.mediaId)
                                    if (!hidden) player.removeCurrent() // on passe au titre suivant tout de suite
                                },
                            )
                        },
                        onHidden = { player.removeCurrent() },
                    )
                }
            }
        }
        if (client != null && ui.mediaId.isNotBlank()) {
            RatingRow(client, ui.mediaId)
        }
    }

    val seekBlock: @Composable () -> Unit = {
        val duration = ui.durationMs.coerceAtLeast(1L)
        Slider(
            value = if (dragging) dragValue else position.coerceAtMost(duration).toFloat(),
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                player.seekTo(dragValue.toLong())
                dragging = false
            },
            valueRange = 0f..duration.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = if (dragging) dragValue.toLong() else position
            Text(formatTime(shown), style = MaterialTheme.typography.bodySmall)
            Text(formatTime(ui.durationMs), style = MaterialTheme.typography.bodySmall)
        }
    }

    val transportBlock: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            IconButton(onClick = player::previous, enabled = ui.hasPrevious, modifier = Modifier.size(64.dp)) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Précédent", modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.width(16.dp))
            IconButton(onClick = player::togglePlay, modifier = Modifier.size(if (landscape) 68.dp else 80.dp)) {
                Icon(
                    if (ui.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (ui.isPlaying) "Pause" else "Lecture",
                    modifier = Modifier.size(if (landscape) 48.dp else 56.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            IconButton(onClick = player::next, enabled = ui.hasNext, modifier = Modifier.size(64.dp)) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Suivant", modifier = Modifier.size(36.dp))
            }
        }
    }

    val optionsBlock: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconButton(onClick = player::toggleShuffle) {
                Icon(
                    Icons.Filled.Shuffle,
                    contentDescription = if (ui.shuffle) "Aléatoire activé" else "Aléatoire désactivé",
                    tint = if (ui.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = player::cycleRepeat) {
                val active = ui.repeatMode != Player.REPEAT_MODE_OFF
                Icon(
                    if (ui.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = "Répéter",
                    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onOpenQueue) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "File d'attente")
            }
            IconButton(onClick = { showSleepDialog = true }) {
                Icon(
                    Icons.Filled.Bedtime,
                    contentDescription = "Minuteur de sommeil",
                    tint = if (sleep.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onAddToPlaylist != null) {
                IconButton(onClick = { onAddToPlaylist(ui.mediaId) }) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Ajouter à une playlist")
                }
            }
        }
        if (sleep.active) {
            SleepStatus(sleep)
        }
    }

    // Glisser vers le bas n'importe où (le vinyle gère le sien) réduit l'écran, comme la flèche en haut.
    Surface(
        Modifier.fillMaxSize().pointerInput(Unit) {
            var total = 0f
            detectVerticalDragGestures(
                onDragStart = { total = 0f },
                onVerticalDrag = { _, dy -> total += dy },
                onDragEnd = { if (total > 96.dp.toPx()) onClose() },
            )
        },
    ) {
        if (landscape) {
            // Côte à côte : le visuel carré à gauche (la plus grande taille qui tient dans sa moitié), les commandes à droite.
            Row(
                Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(minOf(maxWidth, maxHeight)), contentAlignment = Alignment.Center) {
                        visualBlock(Modifier.fillMaxSize())
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    topBar()
                    Column { titleBlock() }
                    Column { seekBlock() }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { transportBlock() }
                    Column { optionsBlock() }
                }
            }
        } else {
            // Empilé : les commandes gardent toujours leur taille (même avec un titre sur 2 lignes ou une fenêtre peu haute) ;
            // le visuel prend ce qu'il reste, en carré. La colonne est centrée et plafonnée en largeur sur les fenêtres larges.
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.fillMaxHeight().widthIn(max = 560.dp).padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    topBar()
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(minOf(maxWidth, maxHeight)), contentAlignment = Alignment.Center) {
                            visualBlock(Modifier.fillMaxSize())
                        }
                    }
                    titleBlock()
                    Spacer(Modifier.height(12.dp))
                    seekBlock()
                    Spacer(Modifier.height(8.dp))
                    transportBlock()
                    Spacer(Modifier.height(8.dp))
                    optionsBlock()
                }
            }
        }
    }

    if (showSleepDialog) {
        SleepTimerDialog(
            current = sleep,
            onDismiss = { showSleepDialog = false },
            onSelect = { mode, minutes ->
                showSleepDialog = false
                onSetSleep(mode, minutes)
            },
        )
    }
}

/** Cinq étoiles pour noter le titre en cours ; toucher l'étoile déjà active retire la note. */
@Composable
private fun RatingRow(client: MusicSource, mediaId: String) {
    var rating by remember(mediaId) { mutableIntStateOf(0) }
    var known by remember(mediaId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(mediaId) {
        runCatching { client.rating(mediaId) }.onSuccess { rating = it; known = true }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (star in 1..5) {
            IconButton(
                enabled = known,
                onClick = {
                    val previous = rating
                    val next = if (previous == star) 0 else star
                    rating = next
                    scope.launch {
                        // En cas d'échec, on remet l'ancienne valeur plutôt que d'afficher une note fausse.
                        runCatching { client.setRating(mediaId, next) }
                            .onSuccess { io.github.inobody92.sillon.data.TasteStore.onRated(null, mediaId, next) }
                            .onFailure { rating = previous }
                    }
                },
            ) {
                Icon(
                    if (star <= rating) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = "$star étoile${if (star > 1) "s" else ""}",
                    tint = if (star <= rating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Ce que fera le minuteur : compte à rebours, ou arrêt à la fin du titre / de la file. */
@Composable
private fun SleepStatus(sleep: SleepState) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sleep) {
        while (sleep.mode == MediaItems.SLEEP_TIME) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val text = when (sleep.mode) {
        MediaItems.SLEEP_TIME -> "Arrêt dans " + formatTime((sleep.endAtMs - now).coerceAtLeast(0))
        MediaItems.SLEEP_TRACK -> "Arrêt à la fin du titre"
        else -> "Arrêt à la fin de la file"
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun SleepTimerDialog(current: SleepState, onDismiss: () -> Unit, onSelect: (String, Int) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    if (custom) {
        var minutes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Autre durée") },
            text = {
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { minutes = it.filter(Char::isDigit).take(3) },
                    label = { Text("Minutes (1 à 600)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                val value = minutes.toIntOrNull()
                TextButton(
                    enabled = value != null && value in 1..600,
                    onClick = { onSelect(MediaItems.SLEEP_TIME, value ?: 0) },
                ) { Text("Démarrer") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Minuteur de sommeil") },
        text = {
            Column {
                listOf(15, 30, 45, 60, 90).forEach { m ->
                    SleepOption("Dans $m minutes") { onSelect(MediaItems.SLEEP_TIME, m) }
                }
                SleepOption("Autre durée…") { custom = true }
                SleepOption("À la fin du titre") { onSelect(MediaItems.SLEEP_TRACK, 0) }
                SleepOption("À la fin de la file") { onSelect(MediaItems.SLEEP_QUEUE, 0) }
                if (current.active) {
                    SleepOption("Annuler le minuteur") { onSelect(MediaItems.SLEEP_OFF, 0) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}

@Composable
private fun SleepOption(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
    )
}
