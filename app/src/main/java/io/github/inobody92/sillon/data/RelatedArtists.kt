package io.github.inobody92.sillon.data

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Artistes proches d'un artiste selon Deezer (API publique, sans clé) : ce que les auditeurs de l'un écoutent aussi.
 * Deezer reçoit le nom de l'artiste du titre lancé, rien d'autre.
 */
private val NOT_ALNUM_OR_SPACE = Regex("[^a-z0-9 ]")
private val SPACES = Regex("\\s+")

fun artistNameKey(name: String): String =
    normalizeKey(name).replace(NOT_ALNUM_OR_SPACE, " ").replace(SPACES, " ").trim()

/**
 * Bonus de proximité des titres de la bibliothèque dont l'artiste figure parmi les [related] (du plus proche au moins
 * proche, comme Deezer les classe) : de [SimilarTuning.RELATED_ARTIST] pour le premier à 40 % de ce bonus pour le dernier.
 */
fun relatedBoost(candidates: Collection<Song>, related: List<String>): Map<String, Double> {
    if (related.isEmpty()) return emptyMap()
    val last = (related.size - 1).coerceAtLeast(1)
    val rank = HashMap<String, Double>()
    related.forEachIndexed { i, name -> rank.putIfAbsent(artistNameKey(name), 1.0 - 0.6 * i / last) }
    val out = HashMap<String, Double>()
    for (s in candidates) {
        val share = rank[artistNameKey(artistName(s))] ?: continue
        out[s.id] = SimilarTuning.RELATED_ARTIST * share
    }
    return out
}

/**
 * Artistes que Deezer juge proches de [artist], du plus proche au moins proche. Vide si Deezer ne connaît pas l'artiste,
 * ne répond pas en 5 s, ou sans réseau. Les réponses sont gardées 30 jours.
 */
suspend fun relatedArtistNames(context: Context, artist: String, limit: Int = 25): List<String> {
    val key = artistNameKey(artist)
    if (key.isEmpty()) return emptyList()
    RelatedCache.get(context, key)?.let { return it }
    val fetched = kotlinx.coroutines.withTimeoutOrNull(5_000) {
        runCatching {
            val source = DeezerSource()
            val found = source.findArtist(artist)
            if (found == null) emptyList() else source.related(found.id, limit).map { it.name }
        }.getOrNull()
    }
    return fetched?.also { RelatedCache.put(context, key, it) } ?: emptyList()
}

internal fun namesToJson(names: List<String>): String = JSONArray(names).toString()

internal fun namesFromJson(json: String): List<String> = try {
    val arr = JSONArray(json)
    List(arr.length()) { arr.getString(it) }
} catch (_: Exception) {
    emptyList()
}

/** Mémoire des réponses : un artiste n'est redemandé qu'au bout de [TTL_DAYS] jours (« aucun artiste proche » compris). */
object RelatedCache {
    private const val FILE = "related_artists.json"
    private const val TTL_DAYS = 30L
    private val lock = Any()
    private var memory: JSONObject? = null

    private fun load(context: Context): JSONObject = memory ?: run {
        val f = File(context.applicationContext.filesDir, FILE)
        (runCatching { JSONObject(f.readText()) }.getOrNull() ?: JSONObject()).also { memory = it }
    }

    fun get(context: Context, key: String, now: Long = System.currentTimeMillis()): List<String>? = synchronized(lock) {
        val o = load(context).optJSONObject(key) ?: return null
        if (now - o.optLong("t") > TTL_DAYS * 24 * 3600_000L) null else namesFromJson(o.optString("v"))
    }

    fun put(context: Context, key: String, names: List<String>, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        val m = load(context)
        m.put(key, JSONObject().put("t", now).put("v", namesToJson(names)))
        runCatching { File(context.applicationContext.filesDir, FILE).writeText(m.toString()) }
    }
}
