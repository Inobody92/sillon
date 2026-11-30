package io.github.inobody92.sillon.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Recherche demandée par un texte partagé vers l'application (Shazam…) ; consommée une fois par l'interface connectée. */
object SharedTextRequest {
    private val _query = MutableStateFlow<String?>(null)
    val query: StateFlow<String?> = _query.asStateFlow()

    fun request(query: String) { _query.value = query }
    fun clear() { _query.value = null }
}
