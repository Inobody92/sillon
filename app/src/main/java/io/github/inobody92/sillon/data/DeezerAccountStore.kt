package io.github.inobody92.sillon.data

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Le compte Deezer déjà lu : ses favoris, playlists et albums, gardés sur le téléphone pour ne pas relire Deezer (des
 * dizaines de requêtes) à chaque import. Seul le bouton « Actualiser » relit. Ce qui est déjà dans la bibliothèque est
 * recalculé à chaque ouverture : il change à mesure que les titres arrivent.
 */
data class SavedAccount(
    val userId: String,
    val name: String,
    val readAt: Long,
    /** Playlists dont la lecture avait échoué (privées ou supprimées). */
    val skipped: Int,
    val data: AccountData,
)

private fun DzTrack.toJson() = JSONArray().put(id).put(title).put(artist).put(album)
private fun dzTrackFromJson(a: JSONArray) = DzTrack(a.getString(0), a.getString(1), a.getString(2), a.getString(3))

private fun DzPlaylist.toJson() = JSONObject().put("id", id).put("title", title).put("loved", loved)
    .put("count", trackCount ?: JSONObject.NULL).put("cover", cover ?: JSONObject.NULL).put("owner", owner ?: JSONObject.NULL)

private fun dzPlaylistFromJson(o: JSONObject) = DzPlaylist(
    o.getString("id"), o.getString("title"),
    if (o.isNull("count")) null else o.getInt("count"),
    if (o.isNull("cover")) null else o.getString("cover"),
    if (o.isNull("owner")) null else o.getString("owner"),
    o.optBoolean("loved"),
)

private fun DzFavAlbum.toJson() = JSONObject().put("id", id).put("title", title).put("artist", artist)
    .put("tracks", tracks ?: JSONObject.NULL).put("cover", cover ?: JSONObject.NULL)

private fun dzAlbumFromJson(o: JSONObject) = DzFavAlbum(
    o.getString("id"), o.getString("title"), o.getString("artist"),
    if (o.isNull("tracks")) null else o.getInt("tracks"),
    if (o.isNull("cover")) null else o.getString("cover"),
)

internal fun savedAccountToJson(s: SavedAccount): String = JSONObject()
    .put("userId", s.userId).put("name", s.name).put("readAt", s.readAt).put("skipped", s.skipped)
    .put("loved", JSONArray(s.data.loved.map { it.toJson() }))
    .put(
        "playlists",
        JSONArray(s.data.playlists.map { (info, tracks) -> JSONObject().put("info", info.toJson()).put("tracks", JSONArray(tracks.map { it.toJson() })) }),
    )
    .put("albums", JSONArray(s.data.albums.map { it.toJson() }))
    .toString()

internal fun savedAccountFromJson(text: String): SavedAccount? = try {
    val o = JSONObject(text)
    fun <T> list(key: String, f: (JSONArray, Int) -> T) = o.getJSONArray(key).let { a -> List(a.length()) { f(a, it) } }
    SavedAccount(
        o.getString("userId"), o.getString("name"), o.getLong("readAt"), o.optInt("skipped"),
        AccountData(
            loved = list("loved") { a, i -> dzTrackFromJson(a.getJSONArray(i)) },
            playlists = list("playlists") { a, i ->
                val p = a.getJSONObject(i)
                dzPlaylistFromJson(p.getJSONObject("info")) to p.getJSONArray("tracks").let { t -> List(t.length()) { dzTrackFromJson(t.getJSONArray(it)) } }
            },
            albums = list("albums") { a, i -> dzAlbumFromJson(a.getJSONObject(i)) },
        ),
    )
} catch (_: Exception) {
    null
}

/** « à l'instant », « il y a 5 min », « il y a 3 h », « il y a 2 j » : l'âge d'une analyse. */
fun ageLabel(readAt: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = ((now - readAt) / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> "à l'instant"
        minutes < 60 -> "il y a $minutes min"
        minutes < 24 * 60 -> "il y a ${minutes / 60} h"
        else -> "il y a ${minutes / (24 * 60)} j"
    }
}

/** Où garder le compte lu ; le téléphone utilise [DeezerAccountStore], les tests une mémoire. */
interface AccountCache {
    fun load(): SavedAccount?
    fun save(account: SavedAccount)
    fun clear()
}

class FileAccountCache(private val context: Context) : AccountCache {
    override fun load() = DeezerAccountStore.load(context)
    override fun save(account: SavedAccount) = DeezerAccountStore.save(context, account)
    override fun clear() = DeezerAccountStore.clear(context)
}

object DeezerAccountStore {
    private const val FILE = "deezer_account.json"

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    fun load(context: Context): SavedAccount? = runCatching { savedAccountFromJson(file(context).readText()) }.getOrNull()

    fun save(context: Context, account: SavedAccount) {
        runCatching { file(context).writeText(savedAccountToJson(account)) }
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
