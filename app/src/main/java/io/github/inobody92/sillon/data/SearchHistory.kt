package io.github.inobody92.sillon.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Dernières recherches, affichées quand on touche le champ de recherche. Stockées sur le téléphone seulement (jamais envoyées
 * au NAS ni ailleurs). Une recherche compte quand elle est validée au clavier ou qu'on ouvre un de ses résultats : pas à chaque
 * lettre tapée, sinon « be », « bea », « beat » rempliraient la liste.
 */
object SearchHistory {
    const val MAX = 5
    private const val MIN_CHARS = 2
    private const val KEY = "searches"

    private var prefs: SharedPreferences? = null
    private val _items = MutableStateFlow<List<String>>(emptyList())
    val items: StateFlow<List<String>> = _items.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("sillon_search_history", Context.MODE_PRIVATE)
        prefs = p
        _items.value = decode(p.getString(KEY, null))
    }

    /** Ajoute [query] en tête (sans doublon, sans tenir compte de la casse), dans la limite de [MAX]. */
    fun record(query: String) = update { push(it, query) }

    fun remove(query: String) = update { list -> list.filterNot { it.equals(query, ignoreCase = true) } }

    fun clear() = update { emptyList() }

    private fun update(change: (List<String>) -> List<String>) {
        val next = change(_items.value)
        if (next == _items.value) return
        _items.value = next
        prefs?.edit()?.putString(KEY, encode(next))?.apply()
    }

    /** La liste après ajout de [query] : en tête, doublon retiré, [max] au plus. Les requêtes trop courtes sont ignorées. */
    fun push(list: List<String>, query: String, max: Int = MAX): List<String> {
        val q = query.trim().replace(Regex("\\s+"), " ")
        if (q.length < MIN_CHARS) return list
        return (listOf(q) + list.filterNot { it.equals(q, ignoreCase = true) }).take(max)
    }

    // Une recherche tient sur une ligne (le champ est sur une seule ligne) : un retour à la ligne sépare les entrées.
    fun encode(list: List<String>): String = list.joinToString("\n")

    fun decode(raw: String?): List<String> =
        raw.orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX)
}
