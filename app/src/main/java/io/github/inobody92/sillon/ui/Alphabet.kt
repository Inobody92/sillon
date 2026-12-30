package io.github.inobody92.sillon.ui

import io.github.inobody92.sillon.data.SearchEngine

/** Index alphabétique des listes (artistes, albums, genres) : « # » puis A à Z. Fonctions pures, testées sur ordinateur. */
val ALPHABET: List<String> = listOf("#") + ('A'..'Z').map { it.toString() }

/** Lettre d'index d'un nom : A à Z sans accent ni ponctuation de tête, « # » pour les chiffres, symboles et noms vides. */
fun letterOf(name: String): String {
    val first = SearchEngine.norm(name).firstOrNull()?.uppercaseChar()
    return if (first != null && first in 'A'..'Z') first.toString() else "#"
}

/** Clé de tri : « Élodie » se range avec les E, « (Sandy) Alex G » avec les S. */
fun sortKey(name: String): String = SearchEngine.norm(name)

/** Lettre vers laquelle mener le doigt : la même si elle existe, sinon la suivante qui existe, sinon la dernière. */
fun targetLetter(present: Collection<String>, wanted: String): String? {
    if (present.isEmpty()) return null
    if (wanted in present) return wanted
    val order = ALPHABET.indexOf(wanted)
    return ALPHABET.firstOrNull { it in present && ALPHABET.indexOf(it) > order } ?: ALPHABET.last { it in present }
}

/** Indice de la lettre sous le doigt, pour une colonne de [height] pixels (hors de la colonne : première ou dernière lettre). */
fun letterIndexAt(y: Float, height: Float, count: Int = ALPHABET.size): Int =
    if (height <= 0f || count <= 0) 0 else ((y / height) * count).toInt().coerceIn(0, count - 1)
