package io.github.inobody92.sillon.data

import android.content.Context
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ce qu'une radio puise dans la bibliothèque : des genres (aucun = tous), une période, et des artistes de départ (la
 * radio prend alors ces artistes et ceux que Deezer juge proches, au lieu de tirer au hasard dans les genres).
 */
data class RadioSpec(
    val genres: Set<String> = emptySet(),
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val artists: Set<String> = emptySet(),
)

/** Une radio créée par l'utilisateur. */
data class CustomRadio(val id: String, val name: String, val spec: RadioSpec) {
    /** Résumé affiché sous le nom : « Rock, Pop · 1970–1989 · 2 artistes ». */
    fun summary(): String {
        val parts = mutableListOf<String>()
        if (spec.genres.isNotEmpty()) parts += spec.genres.sorted().take(2).joinToString(", ") + if (spec.genres.size > 2) "…" else ""
        val from = spec.yearFrom
        val to = spec.yearTo
        if (from != null || to != null) parts += "${from ?: "…"}–${to ?: "…"}"
        if (spec.artists.isNotEmpty()) parts += if (spec.artists.size == 1) spec.artists.first() else "${spec.artists.size} artistes"
        return parts.ifEmpty { listOf("Toute la bibliothèque") }.joinToString(" · ")
    }
}

/** Titres qui respectent les genres et la période de [spec] (les artistes sont traités à part, par la radio). */
fun filterForRadio(songs: Collection<Song>, spec: RadioSpec): List<Song> {
    val wanted = spec.genres.map(::normalizeKey).toSet()
    return songs.filter { s ->
        (wanted.isEmpty() || normalizeKey(s.genre) in wanted) &&
            ((spec.yearFrom == null && spec.yearTo == null) || (s.year > 0 &&
                (spec.yearFrom == null || s.year >= spec.yearFrom) && (spec.yearTo == null || s.year <= spec.yearTo)))
    }
}

/** Les [n] genres les plus présents parmi [songs] (pour élargir une radio d'artiste qui a peu de titres). */
fun topGenres(songs: Collection<Song>, n: Int): Set<String> =
    songs.map { it.genre.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
        .entries.sortedByDescending { it.value }.take(n).map { it.key }.toSet()

internal fun CustomRadio.toJson(): JSONObject = JSONObject()
    .put("id", id).put("name", name)
    .put("genres", JSONArray(spec.genres.toList()))
    .put("yearFrom", spec.yearFrom ?: JSONObject.NULL).put("yearTo", spec.yearTo ?: JSONObject.NULL)
    .put("artists", JSONArray(spec.artists.toList()))

internal fun customRadioFromJson(o: JSONObject): CustomRadio? = try {
    fun strings(key: String) = o.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty().toSet()
    CustomRadio(
        o.getString("id"), o.getString("name"),
        RadioSpec(
            strings("genres"),
            if (o.isNull("yearFrom")) null else o.getInt("yearFrom"),
            if (o.isNull("yearTo")) null else o.getInt("yearTo"),
            strings("artists"),
        ),
    )
} catch (_: Exception) {
    null
}

internal fun customRadiosToJson(radios: List<CustomRadio>): String = JSONArray(radios.map { it.toJson() }).toString()

internal fun customRadiosFromJson(text: String): List<CustomRadio> = try {
    val arr = JSONArray(text)
    List(arr.length()) { customRadioFromJson(arr.getJSONObject(it)) }.filterNotNull()
} catch (_: Exception) {
    emptyList()
}

/** Radios de l'utilisateur, gardées sur le téléphone. */
object CustomRadios {
    private const val PREFS = "sillon_custom_radios"
    private const val KEY = "radios"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(context: Context): List<CustomRadio> = customRadiosFromJson(prefs(context).getString(KEY, "").orEmpty())

    fun find(context: Context, id: String): CustomRadio? = list(context).firstOrNull { it.id == id }

    /** Ajoute la radio, ou remplace celle qui a le même identifiant. */
    fun save(context: Context, radio: CustomRadio) {
        val all = list(context)
        val next = if (all.any { it.id == radio.id }) all.map { if (it.id == radio.id) radio else it } else all + radio
        prefs(context).edit().putString(KEY, customRadiosToJson(next)).apply()
    }

    fun delete(context: Context, id: String) {
        prefs(context).edit().putString(KEY, customRadiosToJson(list(context).filterNot { it.id == id })).apply()
    }

    fun newId(): String = UUID.randomUUID().toString().take(8)
}
