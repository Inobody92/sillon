package io.github.inobody92.sillon.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.inobody92.sillon.data.SearchEngine
import kotlinx.coroutines.launch

/** Une ligne d'une liste indexée. [id] identifie l'élément au clic ; [cover] (fichier local) remplace l'initiale si elle existe. */
data class IndexItem(val id: String, val title: String, val subtitle: String? = null, val cover: Uri? = null)

/** Champ de recherche des listes : filtre au fil de la frappe, croix pour effacer. */
@Composable
fun SearchField(query: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Close, contentDescription = "Effacer") }
        },
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/**
 * Liste alphabétique avec recherche en haut, en-têtes de lettres et ascenseur de lettres à droite. Sert aux artistes, genres
 * et albums, en ligne comme hors ligne. [items] doit être trié par [sortKey] du titre ; la recherche ignore accents et casse
 * et porte sur le titre et le sous-titre.
 */
@Composable
fun IndexedList(
    items: List<IndexItem>,
    searchHint: String,
    emptyText: String,
    onClick: (IndexItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(items, query) {
        val q = SearchEngine.norm(query)
        if (q.isEmpty()) items else items.filter { SearchEngine.norm(it.title).contains(q) || SearchEngine.norm(it.subtitle.orEmpty()).contains(q) }
    }
    val rows = remember(shown) { buildRows(shown) }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxSize()) {
        SearchField(query, { query = it }, searchHint)
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (query.isNotEmpty()) "Rien pour « $query »" else emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f).fillMaxSize(), state = state) {
                    items(rows, key = { it.key }) { row ->
                        when (row) {
                            is IndexRow.Header -> Text(
                                row.letter,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                            )
                            is IndexRow.Entry -> Row(
                                Modifier.fillMaxWidth().clickable { onClick(row.item) }.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Leading(row.item)
                                Column(Modifier.weight(1f)) {
                                    Text(row.item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    row.item.subtitle?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
                AlphabetRail(
                    present = remember(rows) { rows.filterIsInstance<IndexRow.Header>().map { it.letter }.toSet() },
                    onLetter = { letter ->
                        val at = rows.indexOfFirst { it is IndexRow.Header && it.letter == letter }
                        if (at >= 0) scope.launch { state.scrollToItem(at) }
                    },
                )
            }
        }
    }
}

@Composable
private fun Leading(item: IndexItem) {
    if (item.cover != null) {
        AsyncImage(
            model = item.cover, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    item.title.firstOrNull()?.uppercase().orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

internal sealed interface IndexRow {
    val key: String

    data class Header(val letter: String) : IndexRow {
        override val key get() = "h/$letter"
    }

    data class Entry(val item: IndexItem, val index: Int) : IndexRow {
        override val key get() = "i/$index/${item.id}"
    }
}

/** En-tête par lettre, devant chaque série d'éléments (la liste doit être triée par [sortKey]). */
internal fun buildRows(items: List<IndexItem>): List<IndexRow> {
    val rows = mutableListOf<IndexRow>()
    var last = ""
    items.forEachIndexed { index, item ->
        val letter = letterOf(item.title)
        if (letter != last) {
            rows += IndexRow.Header(letter)
            last = letter
        }
        rows += IndexRow.Entry(item, index)
    }
    return rows
}
