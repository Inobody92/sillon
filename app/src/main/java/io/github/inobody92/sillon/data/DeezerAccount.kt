package io.github.inobody92.sillon.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Import d'un compte Deezer entier : titres favoris, playlists et albums favoris. Seul un profil public est lisible
 * (l'API de Deezer sans connexion). Port de la PWA (accountImport.ts, accountImportRun.ts).
 */

/** Plafond de titres lus par playlist lors de l'import d'un compte entier. */
const val ACCOUNT_MAX_TRACKS = 2000

const val LOVED_NAME = "Favoris Deezer"

/** Album des favoris d'un compte ; [id] est celui que le serveur de téléchargement comprend. */
data class DzFavAlbum(val id: String, val title: String, val artist: String, val tracks: Int?, val cover: String?)

data class DzUser(val id: String, val name: String)

internal fun parseDzFavAlbum(o: JSONObject?): DzFavAlbum? {
    if (o == null) return null
    val id = o.optLong("id").takeIf { it > 0 }?.toString() ?: return null
    val title = o.stringOrNull("title") ?: return null
    return DzFavAlbum(
        id = id,
        title = title,
        artist = o.optJSONObject("artist")?.stringOrNull("name").orEmpty(),
        tracks = if (o.has("nb_tracks") && !o.isNull("nb_tracks")) o.optInt("nb_tracks") else null,
        cover = o.stringOrNull("cover_medium"),
    )
}

private val PROFILE_LINK = Regex("""(?i)^https?://(?:www\.)?deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?profile/(\d{1,15})(?:[/?#].*)?$""")

/** L'identifiant d'un compte : un lien de profil Deezer collé, ou le nombre seul. */
fun deezerUserId(text: String): String? {
    val t = text.trim()
    return if (t.matches(Regex("""\d{1,15}"""))) t else PROFILE_LINK.matchEntire(t)?.groupValues?.get(1)
}

/** Une erreur de Deezer, avec son code (800 : introuvable). */
class DeezerAccountException(message: String) : java.io.IOException(message)

/** Toutes les pages d'une liste (100 par page), jusqu'à [max] éléments. */
private suspend fun DeezerSource.pages(path: String, max: Int): List<JSONObject> {
    val out = ArrayList<JSONObject>()
    var index = 0
    while (index < max) {
        val arr = get(path, mapOf("index" to "$index", "limit" to "100")).optJSONArray("data") ?: JSONArray()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(out::add)
        if (arr.length() < 100) break
        index += 100
    }
    return out.take(max)
}

/** Le compte, ou une erreur claire s'il n'existe pas. */
suspend fun DeezerSource.user(id: String): DzUser {
    val j = get("user/$id")
    val name = j.stringOrNull("name")
    if (!j.has("id") || name == null) throw DeezerAccountException("Compte Deezer introuvable")
    return DzUser(j.opt("id").toString(), name)
}

/** Playlists créées ou suivies, plus « Titres favoris » (loved) quand Deezer l'expose. */
suspend fun DeezerSource.userPlaylists(id: String): List<DzPlaylist> =
    pages("user/$id/playlists", 500).mapNotNull(::parseDzPlaylist)

/** Titres favoris, quand ils ne sont pas dans la liste des playlists. */
suspend fun DeezerSource.userLovedTracks(id: String, max: Int = ACCOUNT_MAX_TRACKS): List<DzTrack> =
    parseDzTracks(JSONObject().put("data", JSONArray(pages("user/$id/tracks", max)))).distinctBy { it.id }

suspend fun DeezerSource.userAlbums(id: String): List<DzFavAlbum> =
    pages("user/$id/albums", 1000).mapNotNull(::parseDzFavAlbum)

// ── Plan d'import (pur : rien n'est envoyé) ──────────────────────────────────────────────────────────────────

/** Ce qu'on a lu d'un compte. [loved] : titres favoris. */
data class AccountData(
    val loved: List<DzTrack>,
    val playlists: List<Pair<DzPlaylist, List<DzTrack>>>,
    val albums: List<DzFavAlbum>,
)

/** [kind] LIKES : ajoutés aux « Titres likés » du compte ; PLAYLIST : une playlist du même nom. */
data class PlaylistPlan(
    val key: String,
    val name: String,
    val tracks: List<DzTrack>,
    val present: Int,
    val missing: List<DzTrack>,
    val loved: Boolean,
    val owner: String?,
    val kind: ImportKind,
)

data class AlbumPlan(val album: DzFavAlbum, val present: Boolean)
data class AccountPlan(val playlists: List<PlaylistPlan>, val albums: List<AlbumPlan>)

private fun norm(s: String) = SearchEngine.norm(s)

/** Un album est « présent » si la bibliothèque en contient l'essentiel (60 % des titres si le nombre est connu, sinon un titre). */
fun albumPresent(a: DzFavAlbum, library: List<Song>): Boolean = albumPresent(a, LibraryMatchIndex(library))

fun albumPresent(a: DzFavAlbum, index: LibraryMatchIndex): Boolean {
    val artist = norm(a.artist)
    val have = index.albumArtists[norm(baseTitle(a.title))].orEmpty().count { who ->
        artist.isEmpty() || who.isEmpty() || who.contains(artist) || artist.contains(who)
    }
    val needed = a.tracks?.takeIf { it > 0 }?.let { maxOf(1, Math.ceil(it * 0.6).toInt()) } ?: 1
    return have >= needed
}

fun planAccount(data: AccountData, library: List<Song>): AccountPlan {
    val index = LibraryMatchIndex(library)
    val playlists = ArrayList<PlaylistPlan>()
    if (data.loved.isNotEmpty()) {
        playlists += plan("loved", Likes.NAME, data.loved, index, true, null, ImportKind.LIKES)
        playlists += plan("loved-playlist", LOVED_NAME, data.loved, index, true, null, ImportKind.PLAYLIST)
    }
    for ((info, tracks) in data.playlists) {
        if (info.loved) continue // déjà couverte par `loved`
        if (tracks.isNotEmpty()) playlists += plan("pl-${info.id}", info.title, tracks, index, false, info.owner, ImportKind.PLAYLIST)
    }
    return AccountPlan(playlists, data.albums.map { AlbumPlan(it, albumPresent(it, index)) })
}

private fun plan(key: String, name: String, tracks: List<DzTrack>, index: LibraryMatchIndex, loved: Boolean, owner: String?, kind: ImportKind): PlaylistPlan {
    val m = matchPlaylist(tracks, index)
    return PlaylistPlan(key, name, tracks, m.songIds.size, m.missing, loved, owner, kind)
}

/** Titres à demander au serveur : chaque titre manquant une seule fois, même présent dans plusieurs playlists choisies. */
fun tracksToRequest(plans: List<PlaylistPlan>): List<DzTrack> = plans.flatMap { it.missing }.distinctBy { it.id }

/** Ce qui est coché au départ : les favoris vers les titres likés, et les playlists dont le nom n'existe pas déjà. */
fun defaultPlaylistPicks(plan: AccountPlan, existingNames: Set<String>): Set<String> =
    plan.playlists
        .filter { it.kind == ImportKind.LIKES || (it.key != "loved-playlist" && it.name.lowercase() !in existingNames) }
        .map { it.key }
        .toSet()

fun defaultAlbumPicks(plan: AccountPlan): Set<String> = plan.albums.filter { !it.present }.map { it.album.id }.toSet()

// ── Envoi au serveur ─────────────────────────────────────────────────────────────────────────────────────────

data class AccountRunProgress(val done: Int, val total: Int, val label: String)

data class AccountRunSummary(
    val albums: Int = 0,
    val songs: Int = 0,
    val refused: Int = 0,
    val playlists: Int = 0,
    val stopped: Boolean = false,
    val error: String? = null,
)

/** Ce dont l'envoi a besoin du serveur de téléchargement (permet de le remplacer dans les tests). */
interface DownloadSender {
    suspend fun song(id: String): QueuedTask
    suspend fun album(id: String): QueuedTask
}

private fun albumKey(title: String) = norm(baseTitle(title))
private fun sameArtist(a: String, b: String): Boolean {
    val x = norm(a)
    val y = norm(b)
    return x.isEmpty() || y.isEmpty() || x.contains(y) || y.contains(x)
}

/**
 * Envoie au serveur ce qui manque : d'abord les albums choisis, puis les titres des playlists, chaque titre une seule fois
 * (un titre d'un album déjà demandé n'est pas redemandé). Chaque importation est enregistrée juste avant l'envoi de ses
 * titres : elle sera créée à leur arrivée, même si l'application se ferme. « Déjà demandé » ou titre introuvable est
 * simplement compté ; une erreur de réseau ou de jeton arrête tout.
 */
suspend fun runAccountImport(
    playlists: List<PlaylistPlan>,
    albums: List<DzFavAlbum>,
    sender: DownloadSender,
    store: ImportStore?,
    now: () -> Long = System::currentTimeMillis,
    delayMs: Long = 150,
    shouldStop: () -> Boolean = { false },
    onSent: (number: Int, name: String, request: DownloadRequest) -> Unit = { _, _, _ -> },
    onProgress: (AccountRunProgress) -> Unit = {},
): AccountRunSummary {
    val total = albums.size + tracksToRequest(playlists).size
    var done = 0
    var s = AccountRunSummary()
    fun step(label: String) { done++; onProgress(AccountRunProgress(done, total, label)) }
    suspend fun pause() { if (delayMs > 0) kotlinx.coroutines.delay(delayMs) }

    val albumTask = HashMap<String, Pair<Int, String>>()
    val songTask = HashMap<String, Int>()
    try {
        for (a in albums) {
            if (shouldStop()) return s.copy(stopped = true)
            onProgress(AccountRunProgress(done, total, a.title))
            try {
                val t = sender.album(a.id)
                onSent(t.number, t.name, DownloadRequest.Album(a.id))
                albumTask[albumKey(a.title)] = t.number to a.artist
                s = s.copy(albums = s.albums + 1)
            } catch (e: DownloadServerException) {
                if (e.kind == DownloadServerException.Kind.SERVER) s = s.copy(refused = s.refused + 1) else throw e
            }
            step(a.title)
            pause()
        }
        for (p in playlists) {
            if (shouldStop()) return s.copy(stopped = true)
            var pending = PendingImport(p.name, p.tracks, now(), emptyList(), p.kind)
            store?.add(pending)
            s = s.copy(playlists = s.playlists + 1)
            fun link(n: Int) {
                if (n !in pending.taskNumbers) {
                    pending = pending.copy(taskNumbers = pending.taskNumbers + n)
                    store?.add(pending)
                }
            }
            for (t in p.missing) {
                if (shouldStop()) return s.copy(stopped = true)
                val viaAlbum = albumTask[albumKey(t.album)]
                if (viaAlbum != null && sameArtist(viaAlbum.second, t.artist)) { link(viaAlbum.first); continue }
                val known = songTask[t.id]
                if (known != null) { link(known); continue }
                onProgress(AccountRunProgress(done, total, t.title))
                try {
                    val task = sender.song(t.id)
                    onSent(task.number, task.name, DownloadRequest.Song(t.id))
                    songTask[t.id] = task.number
                    link(task.number)
                    s = s.copy(songs = s.songs + 1)
                } catch (e: DownloadServerException) {
                    if (e.kind == DownloadServerException.Kind.SERVER) s = s.copy(refused = s.refused + 1) else throw e
                }
                step(t.title)
                pause()
            }
        }
    } catch (e: DownloadServerException) {
        s = s.copy(error = e.message ?: "Erreur du serveur")
    }
    return s
}
