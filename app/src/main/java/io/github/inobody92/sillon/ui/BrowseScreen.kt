package io.github.inobody92.sillon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.inobody92.sillon.data.Artist
import io.github.inobody92.sillon.data.Genre
import io.github.inobody92.sillon.data.MusicSource
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BrowseState(
    val artists: List<Artist> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

class BrowseViewModel(private val client: MusicSource) : ViewModel() {

    private val _state = MutableStateFlow(BrowseState())
    val state: StateFlow<BrowseState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            _state.value = try {
                // Une seule requête par liste : artistes et genres se comptent en centaines, pas en milliers.
                val (artists, genres) = coroutineScope {
                    val a = async { client.artists(0, -1) }
                    val g = async { client.genres() }
                    a.await() to g.await()
                }
                BrowseState(
                    artists = artists.sortedBy { sortKey(it.name) },
                    genres = genres.sortedBy { sortKey(it.name) },
                    loading = false,
                )
            } catch (e: Exception) {
                _state.value.copy(loading = false, error = e.message ?: "Erreur de chargement")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    vm: BrowseViewModel,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 = artistes, 1 = genres

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = { TopAppBar(title = { Text("Parcourir") }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Artistes") })
                FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Genres") })
            }
            Box(Modifier.fillMaxSize()) {
                when {
                    state.error != null && state.artists.isEmpty() && state.genres.isEmpty() -> Column(
                        Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(state.error!!, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = vm::load) { Text("Réessayer") }
                    }
                    state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    mode == 0 -> {
                        val items = remember(state.artists) { state.artists.map { IndexItem(it.name, it.name) } }
                        IndexedList(items, "Rechercher un artiste…", "Rien à afficher", onClick = { onOpenArtist(it.id) })
                    }
                    else -> {
                        val items = remember(state.genres) { state.genres.map { IndexItem(it.name, it.name) } }
                        IndexedList(items, "Rechercher un genre…", "Rien à afficher", onClick = { onOpenGenre(it.id) })
                    }
                }
            }
        }
    }
}
