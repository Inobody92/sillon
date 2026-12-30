package io.github.inobody92.sillon.data

import okhttp3.OkHttpClient

/** Lecture et écriture de petits fichiers dans l'espace de l'utilisateur sur le serveur. */
interface UserFiles {
    /** Écrit [data] dans [name], dans le dossier [dir] (créé au besoin), en remplaçant le fichier existant. */
    suspend fun nasFileWrite(dir: String, name: String, data: ByteArray)

    /** Contenu du fichier, ou nul s'il n'existe pas. */
    suspend fun nasFileRead(path: String): ByteArray?
}

/**
 * Tout ce que Sillon demande à un serveur de musique : bibliothèque, playlists, notes, pochettes et flux.
 *
 * Les écrans, le lecteur et les tâches de fond ne dépendent que de cette interface, jamais d'un serveur précis.
 * [SynoClient] (Audio Station de Synology) en est l'implémentation actuelle ; un autre serveur (par exemple un
 * serveur à l'API Subsonic) s'ajoute en l'implémentant, sans toucher au reste de l'application.
 *
 * Les valeurs par défaut des paramètres vivent ici : une implémentation ne peut pas les redéfinir.
 */
interface MusicSource {

    // --- identité de la source -------------------------------------------------------------

    /** Identifie le serveur et le compte (clés de cache, propriétaire du mix du jour). Stable d'un lancement à l'autre. */
    val sourceKey: String

    /** Libellé lisible du compte et du serveur, affiché dans les réglages. */
    val displayName: String

    /** Client HTTP déjà configuré (certificat, session) pour charger pochettes et flux depuis ce serveur. */
    val http: OkHttpClient

    /** Vrai si le serveur sait convertir à la volée en MP3 ; sinon on lit toujours l'original. */
    val canTranscodeMp3: Boolean

    /**
     * Petits fichiers de l'utilisateur rangés sur le serveur (profil Sillon, journaux). Tous les serveurs n'en offrent
     * pas : nul si ce n'est pas possible, et l'appelant garde alors ces données en local seulement.
     */
    val files: UserFiles? get() = null

    /**
     * Le serveur répond-il, et vite ? Une requête minuscule, coupée au bout de [timeoutMs] : sert à repérer un réseau trop
     * faible pour qu'on attende le serveur. Toute réponse HTTP compte (même une erreur) ; seule une panne de réseau est fausse.
     */
    suspend fun reachable(timeoutMs: Long = 12_000): Boolean

    /** Renouvelle la session quand elle a expiré. Lève une exception si le serveur refuse ou n'est pas joignable. */
    suspend fun refreshSession()

    // --- bibliothèque ----------------------------------------------------------------------

    suspend fun albums(
        offset: Int,
        limit: Int,
        artist: String? = null,
        genre: String? = null,
        filter: String? = null,
        sortBy: String? = null,
        sortDirection: String? = null,
    ): List<Album>

    suspend fun artists(offset: Int, limit: Int, filter: String? = null): List<Artist>
    suspend fun genres(): List<Genre>

    /** Nombre de titres, dans un genre ou (si [genre] est nul) dans toute la bibliothèque. */
    suspend fun songTotal(genre: String?): Int

    /** Nombre de titres sans tenir compte d'un éventuel cache : sert à repérer les nouveautés. */
    suspend fun freshSongTotal(): Int

    /** Une page de la bibliothèque entière. */
    suspend fun libraryPage(offset: Int, limit: Int): List<Song>

    /** Une page de la bibliothèque avec la note (0 à 5) de chaque titre. */
    suspend fun libraryRatingsPage(offset: Int, limit: Int): List<Pair<Song, Int>>

    /** Tire [count] titres au hasard dans les [genres] donnés (toute la bibliothèque si vide ou nul). */
    suspend fun randomSongs(count: Int, genres: Collection<String>?, random: kotlin.random.Random): List<Song>

    suspend fun songsByIds(ids: List<String>): List<Song>
    suspend fun songsByArtist(artist: String): List<Song>
    suspend fun songs(album: Album): List<Song>

    /** Titres dont le titre contient [query]. */
    suspend fun searchSongs(query: String, limit: Int = 50): List<Song>

    // --- notes -----------------------------------------------------------------------------

    suspend fun rating(songId: String): Int
    suspend fun setRating(songId: String, rating: Int)

    // --- playlists -------------------------------------------------------------------------

    suspend fun playlists(): List<Playlist>
    suspend fun playlistSongs(id: String): List<Song>

    /** Crée une playlist personnelle, éventuellement pré-remplie. Renvoie son identifiant. */
    suspend fun createPlaylist(name: String, songIds: List<String>): String
    suspend fun renamePlaylist(id: String, newName: String)
    suspend fun deletePlaylist(id: String)

    /** Ajoute des morceaux en fin de playlist. */
    suspend fun addToPlaylist(id: String, songIds: List<String>)

    /** Retire le morceau à la position [index]. */
    suspend fun removeFromPlaylist(id: String, index: Int)

    /** Réécrit toute la playlist dans l'ordre donné. */
    suspend fun reorderPlaylist(id: String, orderedIds: List<String>)

    // --- pochettes et flux -----------------------------------------------------------------

    /** URL de la pochette d'un titre, ou nul si le serveur n'en fournit pas. [withSid] : y joindre l'identifiant de session. */
    fun songCoverUrl(songId: String, withSid: Boolean): String?

    /** URL de la pochette d'un album. Le sid est ajouté à part pour ne pas polluer la clé de cache d'image. */
    fun coverUrl(album: Album, withSid: Boolean): String?

    /** URL de lecture d'un titre, à la qualité demandée (l'original si le serveur ne sait pas convertir). */
    fun streamUrl(songId: String, ext: String, quality: AudioQuality = AudioQuality.ORIGINAL): String?
}
