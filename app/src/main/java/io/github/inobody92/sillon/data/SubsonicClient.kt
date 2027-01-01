package io.github.inobody92.sillon.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Serveur de musique à l'API Subsonic (Navidrome, Gonic, Airsonic…) : seconde implémentation de [MusicSource].
 *
 * Ce que Subsonic fait autrement qu'Audio Station, et comment le client s'y prend (vérifié contre Navidrome 0.65) :
 * - pas de session : un jeton MD5(mot de passe + sel) accompagne chaque requête, donc chaque URL de pochette ou de flux ;
 * - les albums et artistes sont désignés par un identifiant, pas par leur nom : [Album.id] le porte, et un album sans
 *   identifiant est d'abord retrouvé par son nom (résultat gardé en mémoire) ;
 * - pas de pagination des artistes, pas de lot pour [songsByIds], un seul genre par tirage aléatoire : le client
 *   reconstitue ces fonctions côté appli ;
 * - pas d'opération « déplacer » dans une playlist : [reorderPlaylist] la réécrit en entier ;
 * - rien pour les fichiers de l'utilisateur : [files] est nul, le profil reste local.
 *
 * Le client n'utilise rien d'Android : il se teste sur le poste de développement.
 */
class SubsonicClient(
    baseUrl: String,
    val account: String,
    password: String,
    override val http: OkHttpClient = buildHttp(),
) : MusicSource {

    /** Adresse du serveur, sans barre finale. */
    val baseUrl: String = normalizeBaseUrl(baseUrl)

    /** Le sel est tiré une fois : les URL de pochettes et de flux restent identiques d'un appel à l'autre (cache d'images). */
    private val salt: String = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val token: String = md5(password + salt)

    override val sourceKey: String get() = "subsonic|$baseUrl|$account"

    override val displayName: String get() = "$account · ${baseUrl.substringAfter("://")}"

    override val canTranscodeMp3: Boolean get() = true

    /** Vérifie l'adresse et les identifiants. Lève [ApiException] si le serveur les refuse. */
    suspend fun connect() {
        call("ping")
    }

    /** Un ping sans authentification, coupé au bout de [timeoutMs] : toute réponse HTTP (même une erreur) prouve que le réseau passe. */
    override suspend fun reachable(timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
        val probe = http.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        try {
            probe.newCall(Request.Builder().url(endpoint("ping").build()).build()).execute().use { true }
        } catch (_: javax.net.ssl.SSLException) {
            true // problème de certificat : le serveur est là, ce n'est pas une panne de réseau
        } catch (_: IOException) {
            false
        }
    }

    override suspend fun refreshSession() {
        // Aucune session à renouveler : on vérifie seulement que le serveur répond et accepte toujours le compte.
        call("ping")
    }

    // --- bibliothèque ----------------------------------------------------------------------

    override suspend fun albums(
        offset: Int,
        limit: Int,
        artist: String?,
        genre: String?,
        filter: String?,
        sortBy: String?,
        sortDirection: String?,
    ): List<Album> {
        if (artist != null) {
            val id = artistId(artist) ?: return emptyList()
            return call("getArtist", "id" to id).obj("artist").arr("album").objects().map { parseAlbum(it) }
                .filter { genre == null || it.second.equals(genre, ignoreCase = true) }
                .map { it.first }
                .page(offset, limit)
        }
        if (!filter.isNullOrBlank()) {
            return call(
                "search3", "query" to filter, "albumCount" to "${offset + limit}", "artistCount" to "0", "songCount" to "0",
            ).obj("searchResult3").arr("album").objects().map { parseAlbum(it) }
                .filter { genre == null || it.second.equals(genre, ignoreCase = true) }
                .map { it.first }
                .page(offset, limit)
        }
        val params = mutableListOf("size" to "$limit", "offset" to "$offset")
        if (genre != null) {
            params += "type" to "byGenre"
            params += "genre" to genre
        } else {
            // Subsonic n'a que quelques tris ; le sens se limite à « les plus récents d'abord ».
            params += "type" to when {
                sortBy == "time" && sortDirection == "desc" -> "newest"
                sortBy == "artist" -> "alphabeticalByArtist"
                else -> "alphabeticalByName"
            }
        }
        return call("getAlbumList2", *params.toTypedArray()).obj("albumList2").arr("album").objects().map { parseAlbum(it) }.map { it.first }
    }

    @Volatile
    private var artistList: Pair<Long, List<Artist>>? = null

    /**
     * Pas de pagination côté serveur : on lit la liste entière puis on la découpe. Elle pèse de l'ordre de 400 octets par
     * artiste, et un écran la demande page après page : elle est gardée [ARTISTS_TTL_MS] pour n'être téléchargée qu'une fois.
     */
    private suspend fun allArtists(): List<Artist> {
        val now = System.nanoTime() / 1_000_000
        artistList?.let { (at, list) -> if (now - at < ARTISTS_TTL_MS) return list }
        val list = call("getArtists").obj("artists").arr("index").objects()
            .flatMap { it.arr("artist").objects() }
            .map { Artist(it.optString("name"), it.optString("id")) }
            .filter { it.name.isNotBlank() }
            .sortedBy { it.name.lowercase() }
        artistList = now to list
        return list
    }

    override suspend fun artists(offset: Int, limit: Int, filter: String?): List<Artist> {
        val all = allArtists()
        val kept = if (filter.isNullOrBlank()) all else all.filter { it.name.contains(filter, ignoreCase = true) }
        return kept.page(offset, limit)
    }

    override suspend fun genres(): List<Genre> =
        call("getGenres").obj("genres").arr("genre").objects()
            .map { Genre(it.optString("value")) }
            .filter { it.name.isNotBlank() }
            .sortedBy { it.name.lowercase() }

    private val totals = ConcurrentHashMap<String, Int>()

    /** Nombre de titres, d'après la liste des genres : un titre sans genre n'est donc pas compté dans le total global. */
    override suspend fun songTotal(genre: String?): Int {
        val key = genre.orEmpty()
        totals[key]?.let { return it }
        val counts = call("getGenres").obj("genres").arr("genre").objects()
        val total = if (genre == null) counts.sumOf { it.optInt("songCount") }
        else counts.firstOrNull { it.optString("value").equals(genre, ignoreCase = true) }?.optInt("songCount") ?: 0
        totals[key] = total
        return total
    }

    override suspend fun freshSongTotal(): Int {
        val count = call("getScanStatus").obj("scanStatus").optInt("count", -1)
        totals.clear()
        artistList = null
        return if (count >= 0) count else songTotal(null)
    }

    override suspend fun libraryPage(offset: Int, limit: Int): List<Song> = songsPage(null, offset, limit)

    override suspend fun libraryRatingsPage(offset: Int, limit: Int): List<Pair<Song, Int>> =
        songObjectsPage(null, offset, limit).map { parseSong(it) to it.optInt("userRating", 0) }

    /** Une page de titres : toute la bibliothèque, ou un genre. Une requête de recherche vide parcourt tout (Navidrome, OpenSubsonic). */
    private suspend fun songObjectsPage(genre: String?, offset: Int, limit: Int): List<JSONObject> =
        if (genre == null) {
            call(
                "search3", "query" to "", "songCount" to "$limit", "songOffset" to "$offset", "artistCount" to "0", "albumCount" to "0",
            ).obj("searchResult3").arr("song").objects()
        } else {
            call("getSongsByGenre", "genre" to genre, "count" to "$limit", "offset" to "$offset").obj("songsByGenre").arr("song").objects()
        }

    private suspend fun songsPage(genre: String?, offset: Int, limit: Int): List<Song> =
        songObjectsPage(genre, offset, limit).map { parseSong(it) }

    /**
     * Même tirage que pour Audio Station : de petites tranches à des positions choisies avec [random], pondérées par la
     * taille de chaque genre. Le résultat reste donc reproductible avec une même graine (ce que le tirage serveur de
     * `getRandomSongs` ne permettrait pas), et plusieurs genres sont possibles là où Subsonic n'en accepte qu'un.
     */
    override suspend fun randomSongs(count: Int, genres: Collection<String>?, random: kotlin.random.Random): List<Song> =
        coroutineScope {
            val sources: List<String?> = if (genres.isNullOrEmpty()) listOf(null) else genres.toList()
            val sized = sources.map { g -> async { g to songTotal(g) } }.map { it.await() }.filter { it.second > 0 }
            if (sized.isEmpty()) return@coroutineScope emptyList()
            val sum = sized.sumOf { it.second }
            val slice = 3
            val requests = List(kotlin.math.ceil(count * 2.0 / slice).toInt()) {
                var pick = random.nextInt(sum)
                val (genre, total) = sized.first { (_, t) -> if (pick < t) true else { pick -= t; false } }
                genre to random.nextInt(maxOf(1, total - slice + 1))
            }
            requests.map { (g, off) -> async { runCatching { songsPage(g, off, slice) }.getOrDefault(emptyList()) } }
                .flatMap { it.await() }
                .distinctBy { it.id }
                .shuffled(random)
        }

    /** Subsonic ne rend qu'un titre par appel : un appel par identifiant, en parallèle, dans l'ordre demandé. */
    override suspend fun songsByIds(ids: List<String>): List<Song> = coroutineScope {
        ids.map { id -> async { runCatching { parseSong(call("getSong", "id" to id).obj("song")) }.getOrNull() } }
            .mapNotNull { it.await() }
    }

    override suspend fun songsByArtist(artist: String): List<Song> = coroutineScope {
        val id = artistId(artist) ?: return@coroutineScope emptyList()
        val albums = call("getArtist", "id" to id).obj("artist").arr("album").objects()
        albums.map { a -> async { call("getAlbum", "id" to a.optString("id")).obj("album").arr("song").objects().map { parseSong(it) } } }
            .flatMap { it.await() }
            .sortedWith(compareBy({ it.album.lowercase() }, { it.disc }, { it.track }))
    }

    override suspend fun songs(album: Album): List<Song> {
        val id = albumId(album) ?: return emptyList()
        return call("getAlbum", "id" to id).obj("album").arr("song").objects().map { parseSong(it) }
            .sortedWith(compareBy({ it.disc }, { it.track }, { it.title }))
    }

    override suspend fun searchSongs(query: String, limit: Int): List<Song> =
        call("search3", "query" to query, "songCount" to "$limit", "artistCount" to "0", "albumCount" to "0")
            .obj("searchResult3").arr("song").objects().map { parseSong(it) }

    // --- notes -----------------------------------------------------------------------------

    override suspend fun rating(songId: String): Int = call("getSong", "id" to songId).obj("song").optInt("userRating", 0)

    override suspend fun setRating(songId: String, rating: Int) {
        call("setRating", "id" to songId, "rating" to "${rating.coerceIn(0, 5)}")
    }

    // --- playlists -------------------------------------------------------------------------

    /**
     * Les playlists du compte. Celles qu'un autre utilisateur a rendues publiques sont laissées de côté : Audio Station
     * les distingue par leur identifiant (« shared »), Subsonic non, et on ne pourrait pas les modifier.
     */
    override suspend fun playlists(): List<Playlist> =
        call("getPlaylists").obj("playlists").arr("playlist").objects()
            .filter { it.optString("owner").let { owner -> owner.isEmpty() || owner.equals(account, ignoreCase = true) } }
            .map { Playlist(it.optString("id"), it.optString("name")) }
            .sortedBy { it.name.lowercase() }

    override suspend fun playlistSongs(id: String): List<Song> =
        call("getPlaylist", "id" to id).obj("playlist").arr("entry").objects().map { parseSong(it) }

    override suspend fun createPlaylist(name: String, songIds: List<String>): String {
        val params = mutableListOf("name" to name)
        songIds.forEach { params += "songId" to it }
        val created = call("createPlaylist", *params.toTypedArray()).optJSONObject("playlist")?.optString("id").orEmpty()
        if (created.isNotEmpty()) return created
        // Anciens serveurs : la réponse est vide, on retrouve la playlist par son nom (la plus récente).
        return call("getPlaylists").obj("playlists").arr("playlist").objects()
            .lastOrNull { it.optString("name") == name }?.optString("id")
            ?: throw ApiException(0, "Playlist créée mais introuvable")
    }

    override suspend fun renamePlaylist(id: String, newName: String) {
        call("updatePlaylist", "playlistId" to id, "name" to newName)
    }

    override suspend fun deletePlaylist(id: String) {
        call("deletePlaylist", "id" to id)
    }

    override suspend fun addToPlaylist(id: String, songIds: List<String>) {
        if (songIds.isEmpty()) return
        call("updatePlaylist", *(listOf("playlistId" to id) + songIds.map { "songIdToAdd" to it }).toTypedArray())
    }

    override suspend fun removeFromPlaylist(id: String, index: Int) {
        call("updatePlaylist", "playlistId" to id, "songIndexToRemove" to "$index")
    }

    /** Subsonic n'a pas d'opération « déplacer » : `createPlaylist` sur une playlist existante remplace tout son contenu. */
    override suspend fun reorderPlaylist(id: String, orderedIds: List<String>) {
        call("createPlaylist", *(listOf("playlistId" to id) + orderedIds.map { "songId" to it }).toTypedArray())
    }

    // --- pochettes et flux -----------------------------------------------------------------

    override fun songCoverUrl(songId: String, withSid: Boolean): String? = coverArtUrl(songId, withSid)

    override fun coverUrl(album: Album, withSid: Boolean): String? {
        val id = album.id.ifEmpty { resolvedAlbumIds[albumKey(album)].orEmpty() }
        return if (id.isEmpty()) null else coverArtUrl("al-$id", withSid)
    }

    /** Taille demandée : les écrans n'ont jamais besoin de la pochette d'origine, souvent de plusieurs Mo. */
    private fun coverArtUrl(id: String, withSid: Boolean): String {
        val builder = endpoint("getCoverArt").addQueryParameter("id", id).addQueryParameter("size", COVER_SIZE.toString())
        // Sans identifiants, l'URL sert de clé de cache d'image : elle ne change pas quand le sel change.
        if (withSid) authParams().forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build().toString()
    }

    override fun streamUrl(songId: String, ext: String, quality: AudioQuality): String? {
        val builder = endpoint("stream").addQueryParameter("id", songId)
        if (quality == AudioQuality.ORIGINAL) {
            builder.addQueryParameter("format", "raw")
        } else {
            builder.addQueryParameter("format", "mp3").addQueryParameter("maxBitRate", (quality.bitrateBps / 1000).toString())
        }
        authParams().forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build().toString()
    }

    // --- identifiants à retrouver par le nom -----------------------------------------------

    private val resolvedArtistIds = ConcurrentHashMap<String, String>()
    private val resolvedAlbumIds = ConcurrentHashMap<String, String>()

    private fun albumKey(a: Album) = "${a.name.lowercase()}|${a.displayArtist.lowercase()}|${a.year}"

    /** Identifiant d'un artiste à partir de son nom exact (sans tenir compte de la casse), ou nul s'il n'existe pas. */
    private suspend fun artistId(name: String): String? {
        val key = name.lowercase()
        resolvedArtistIds[key]?.let { return it }
        val found = call("search3", "query" to name, "artistCount" to "10", "albumCount" to "0", "songCount" to "0")
            .obj("searchResult3").arr("artist").objects()
            .firstOrNull { it.optString("name").equals(name, ignoreCase = true) } ?: return null
        return found.optString("id").also { resolvedArtistIds[key] = it }
    }

    /** Identifiant d'un album : celui qu'il porte, sinon retrouvé par nom, artiste et année (de préférence). */
    private suspend fun albumId(album: Album): String? {
        if (album.id.isNotEmpty()) return album.id
        val key = albumKey(album)
        resolvedAlbumIds[key]?.let { return it }
        val candidates = call("search3", "query" to album.name, "albumCount" to "30", "artistCount" to "0", "songCount" to "0")
            .obj("searchResult3").arr("album").objects()
            .filter { it.optString("name").equals(album.name, ignoreCase = true) }
        val sameArtist = candidates.filter {
            val artists = listOf(it.optString("artist"), it.optString("displayArtist"))
            artists.any { a -> a.equals(album.displayArtist, ignoreCase = true) || a.equals(album.artist, ignoreCase = true) }
        }
        val pick = (sameArtist.ifEmpty { candidates })
            .let { list -> list.firstOrNull { it.optInt("year") == album.year } ?: list.firstOrNull() } ?: return null
        return pick.optString("id").also { resolvedAlbumIds[key] = it }
    }

    // --- interne ---------------------------------------------------------------------------

    /** Paramètres d'authentification, identiques pour toute la durée de vie du client. */
    private fun authParams(): List<Pair<String, String>> =
        listOf("u" to account, "t" to token, "s" to salt, "v" to API_VERSION, "c" to CLIENT_NAME)

    private fun endpoint(name: String): HttpUrl.Builder = "$baseUrl/rest/$name".toHttpUrl().newBuilder()

    /** Appel d'un point d'accès : renvoie le contenu de `subsonic-response`, ou lève [ApiException]. */
    private suspend fun call(name: String, vararg params: Pair<String, String>): JSONObject = withContext(Dispatchers.IO) {
        val builder = endpoint(name)
        authParams().forEach { (k, v) -> builder.addQueryParameter(k, v) }
        builder.addQueryParameter("f", "json")
        params.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        http.newCall(Request.Builder().url(builder.build()).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} pour $name")
            val body = response.body?.string().orEmpty()
            val root = try {
                JSONObject(body).getJSONObject("subsonic-response")
            } catch (e: Exception) {
                throw IOException("Réponse illisible pour $name : ce n'est pas un serveur Subsonic ?")
            }
            if (root.optString("status") != "ok") {
                val error = root.optJSONObject("error")
                throw ApiException(error?.optInt("code") ?: 0, error?.optString("message").orEmpty().ifEmpty { "Erreur $name" })
            }
            root
        }
    }

    /** Un album et son genre (Subsonic le donne avec l'album : sert au filtre par genre quand on cherche par nom). */
    private fun parseAlbum(o: JSONObject): Pair<Album, String> {
        val albumArtist = o.optString("artist")
        return Album(
            name = o.optString("name").ifEmpty { o.optString("title") },
            albumArtist = albumArtist,
            artist = o.optString("displayArtist").ifEmpty { albumArtist },
            year = o.optInt("year"),
            id = o.optString("id"),
        ) to o.optString("genre")
    }

    private fun parseSong(o: JSONObject): Song = Song(
        id = o.getString("id"),
        title = o.optString("title"),
        artist = o.optString("artist"),
        album = o.optString("album"),
        albumArtist = o.optString("albumArtist").ifEmpty { o.optString("displayAlbumArtist") },
        track = o.optInt("track"),
        disc = o.optInt("discNumber", 1),
        durationSec = o.optInt("duration"),
        ext = o.optString("suffix").lowercase(),
        genre = o.optString("genre"),
        year = o.optInt("year"),
        albumId = o.optString("albumId"),
        artistId = o.optString("artistId"),
    )

    private fun JSONObject.obj(name: String): JSONObject = optJSONObject(name) ?: JSONObject()
    private fun JSONObject.arr(name: String): JSONArray = optJSONArray(name) ?: JSONArray()
    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

    companion object {
        const val API_VERSION = "1.16.1"
        const val CLIENT_NAME = "sillon"
        private const val COVER_SIZE = 600
        private const val ARTISTS_TTL_MS = 60_000L

        private fun md5(text: String): String =
            MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

        /**
         * HTTPS obligatoire (le jeton accompagne chaque URL), sauf pour la machine locale : sert aux essais avec un serveur
         * de développement.
         */
        fun normalizeBaseUrl(url: String): String {
            val t = url.trim().trimEnd('/')
            require(t.isNotEmpty()) { "Adresse vide" }
            val withScheme = if ("://" in t) t else "https://$t"
            val host = withScheme.substringAfter("://").substringBefore('/').substringBefore(':')
            val local = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2"
            require(withScheme.startsWith("https://", ignoreCase = true) || local) { "Seul HTTPS est accepté" }
            val scheme = withScheme.substringBefore("://").lowercase()
            return "$scheme://${withScheme.substringAfter("://")}"
        }

        fun buildHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .addInterceptor(PlaybackPriority.interceptor)
            .build()
    }
}

/** Message lisible pour l'écran de connexion. */
fun subsonicErrorMessage(e: Exception): String = when (e) {
    is ApiException -> when (e.code) {
        40, 41 -> "Identifiants incorrects"
        50 -> "Ce compte n'a pas le droit d'utiliser l'application"
        else -> e.message ?: "Erreur ${e.code}"
    }
    is IllegalArgumentException -> e.message ?: "Adresse invalide"
    is javax.net.ssl.SSLException -> "Certificat non reconnu : le serveur doit présenter un certificat HTTPS valide."
    is IOException -> "Impossible de joindre le serveur : vérifie l'adresse, le port et ta connexion"
    else -> e.message ?: "Erreur inconnue"
}

/** Une page d'une liste déjà en mémoire : `limit` négatif = jusqu'à la fin (comme le client Audio Station). */
private fun <T> List<T>.page(offset: Int, limit: Int): List<T> = drop(offset).let { if (limit < 0) it else it.take(limit) }
