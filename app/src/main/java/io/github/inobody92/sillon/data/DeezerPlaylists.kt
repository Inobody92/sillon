package io.github.inobody92.sillon.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Une playlist publique de Deezer. */
data class DzPlaylist(val id: String, val title: String, val trackCount: Int?, val cover: String?, val owner: String?, /** « Titres favoris » d'un compte. */ val loved: Boolean = false)

/** Un titre d'une playlist Deezer ; [id] est celui que le serveur de téléchargement comprend. */
data class DzTrack(val id: String, val title: String, val artist: String, val album: String)

internal fun parseDzPlaylists(json: JSONObject): List<DzPlaylist> {
    val arr = json.optJSONArray("data") ?: return emptyList()
    return (0 until arr.length()).mapNotNull { parseDzPlaylist(arr.optJSONObject(it)) }
}

internal fun parseDzPlaylist(o: JSONObject?): DzPlaylist? {
    if (o == null) return null
    val id = o.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: return null
    val title = o.stringOrNull("title") ?: return null
    val owner = o.optJSONObject("user")?.let { it.stringOrNull("name") } ?: o.optJSONObject("creator")?.let { it.stringOrNull("name") }
    return DzPlaylist(
        id = id,
        title = title,
        trackCount = if (o.has("nb_tracks") && !o.isNull("nb_tracks")) o.optInt("nb_tracks") else null,
        cover = o.stringOrNull("picture_medium"),
        owner = owner,
        loved = o.optBoolean("is_loved_track", false),
    )
}

/** Les titres locaux d'un compte Deezer (identifiant négatif) ne sont pas téléchargeables : ils sont ignorés. */
internal fun parseDzTracks(json: JSONObject): List<DzTrack> {
    val arr = json.optJSONArray("data") ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val id = o.optLong("id")
        if (id <= 0) return@mapNotNull null
        val title = o.stringOrNull("title") ?: return@mapNotNull null
        DzTrack(
            id = id.toString(),
            title = title,
            artist = o.optJSONObject("artist")?.let { it.stringOrNull("name") }.orEmpty(),
            album = o.optJSONObject("album")?.let { it.stringOrNull("title") }.orEmpty(),
        )
    }
}

private val PLAYLIST_LINK = Regex("""(?i)^https?://(?:www\.)?deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?playlist/(\d{1,15})(?:[/?#].*)?$""")

/** L'identifiant d'une playlist dans un lien Deezer collé, ou null. (Les liens courts link.deezer.com ne sont pas résolus.) */
fun deezerPlaylistId(text: String): String? = PLAYLIST_LINK.matchEntire(text.trim())?.groupValues?.get(1)

/** Nombre maximal de titres repris d'une playlist (l'API les rend par pages de 100). */
const val PLAYLIST_MAX_TRACKS = 300

suspend fun DeezerSource.searchPlaylists(query: String, limit: Int = 6): List<DzPlaylist> =
    parseDzPlaylists(get("search/playlist", mapOf("q" to query, "limit" to "$limit")))
        .filter { (it.trackCount ?: 1) > 0 }

suspend fun DeezerSource.playlistInfo(id: String): DzPlaylist? = parseDzPlaylist(get("playlist/$id"))

suspend fun DeezerSource.playlistTracks(id: String, max: Int = PLAYLIST_MAX_TRACKS): List<DzTrack> {
    val all = ArrayList<DzTrack>()
    var index = 0
    while (index < max) {
        val json = get("playlist/$id/tracks", mapOf("index" to "$index", "limit" to "100"))
        val rawCount = json.optJSONArray("data")?.length() ?: 0
        all += parseDzTracks(json)
        if (rawCount < 100) break
        index += 100
    }
    return all.distinctBy { it.id }.take(max)
}

/** Résultat du rapprochement entre une playlist Deezer et la bibliothèque : titres retrouvés (dans l'ordre) et manquants. */
data class PlaylistMatch(val songIds: List<String>, val missing: List<DzTrack>)

fun matchPlaylist(tracks: List<DzTrack>, local: List<Song>): PlaylistMatch = matchPlaylist(tracks, LibraryMatchIndex(local))

/**
 * Bibliothèque indexée une fois pour toutes (titres et albums normalisés) : comparer un compte Deezer entier, c'est des
 * milliers de recherches, qui ne doivent pas renormaliser toute la bibliothèque à chaque fois.
 */
class LibraryMatchIndex(local: List<Song>) {
    private val norm = SearchEngine.Companion::norm
    val byTitle: Map<String, List<Song>> = local.groupBy { norm(it.title) }
    val byBase: Map<String, List<Song>> = local.groupBy { norm(baseTitle(it.title)) }

    /** Titre d'album normalisé → artistes (normalisés) de chacun de ses titres. */
    val albumArtists: Map<String, List<String>> = HashMap<String, MutableList<String>>().also { m ->
        for (s in local) {
            if (s.album.isBlank()) continue
            m.getOrPut(norm(baseTitle(s.album))) { ArrayList() }.add(norm(s.albumArtist.ifBlank { s.artist }))
        }
    }
}

fun matchPlaylist(tracks: List<DzTrack>, index: LibraryMatchIndex): PlaylistMatch {
    val norm = SearchEngine.Companion::norm
    val ids = LinkedHashSet<String>()
    val missing = ArrayList<DzTrack>()
    for (t in tracks) {
        val artist = norm(t.artist)
        fun sameArtist(s: Song): Boolean {
            val a = norm(s.artist)
            return a.contains(artist) || artist.contains(a) || a.isEmpty() || artist.isEmpty()
        }
        val found = index.byTitle[norm(t.title)]?.firstOrNull(::sameArtist)
            ?: index.byBase[norm(baseTitle(t.title))]?.firstOrNull(::sameArtist)
        if (found != null) ids += found.id else missing += t
    }
    return PlaylistMatch(ids.toList(), missing)
}

/**
 * Une importation en attente : on attend que les titres demandés arrivent dans la bibliothèque pour créer la playlist.
 * [taskNumbers] : numéros des tâches du serveur lancées pour cette importation (vide pour une ancienne importation).
 */
data class PendingImport(
    val name: String,
    val tracks: List<DzTrack>,
    val requestedAt: Long,
    val taskNumbers: List<Int> = emptyList(),
    /** [ImportKind.LIKES] : les titres arrivés sont ajoutés aux « Titres likés » au lieu de former une playlist. */
    val kind: ImportKind = ImportKind.PLAYLIST,
)

enum class ImportKind { PLAYLIST, LIKES }

/** Importations en attente, conservées sur l'appareil : elles survivent à la fermeture de l'application. */
interface ImportStore {
    fun all(): List<PendingImport>
    fun add(item: PendingImport)
    fun remove(item: PendingImport)
}

class PlaylistImports(private val prefs: SharedPreferences) : ImportStore {

    constructor(context: Context) : this(context.applicationContext.getSharedPreferences("playlist_imports", Context.MODE_PRIVATE))

    @Synchronized
    override fun all(): List<PendingImport> = try {
        val arr = JSONArray(prefs.getString(KEY, "[]"))
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val tracks = o.optJSONArray("tracks") ?: return@mapNotNull null
            PendingImport(
                name = o.optString("name").ifBlank { return@mapNotNull null },
                tracks = (0 until tracks.length()).mapNotNull { j ->
                    val t = tracks.optJSONObject(j) ?: return@mapNotNull null
                    DzTrack(t.optString("id"), t.optString("title"), t.optString("artist"), t.optString("album"))
                },
                requestedAt = o.optLong("at"),
                taskNumbers = o.optJSONArray("tasks")?.let { a -> (0 until a.length()).map { a.optInt(it) } }.orEmpty(),
                kind = if (o.optString("kind") == "likes") ImportKind.LIKES else ImportKind.PLAYLIST,
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    override fun add(item: PendingImport) = save(all().filterNot { it.sameAs(item) } + item)

    @Synchronized
    override fun remove(item: PendingImport) = save(all().filterNot { it.sameAs(item) })

    private fun PendingImport.sameAs(o: PendingImport) = name == o.name && requestedAt == o.requestedAt && kind == o.kind

    private fun save(items: List<PendingImport>) {
        val arr = JSONArray()
        items.forEach { p ->
            arr.put(
                JSONObject().put("name", p.name).put("at", p.requestedAt).put("kind", if (p.kind == ImportKind.LIKES) "likes" else "playlist").put("tasks", JSONArray(p.taskNumbers)).put(
                    "tracks",
                    JSONArray().also { ta ->
                        p.tracks.forEach { t -> ta.put(JSONObject().put("id", t.id).put("title", t.title).put("artist", t.artist).put("album", t.album)) }
                    },
                ),
            )
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private companion object {
        const val KEY = "pending"
    }
}
