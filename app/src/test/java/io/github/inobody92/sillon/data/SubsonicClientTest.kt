package io.github.inobody92.sillon.data

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/** Client Subsonic contre un serveur simulé : vérifie les appels émis et la lecture des réponses. */
class SubsonicClientTest {

    /** Appels reçus, dans l'ordre : (point d'accès, paramètres). */
    private val appels = mutableListOf<Pair<String, Map<String, List<String>>>>()
    private var reponses: (String, HttpUrl) -> String = { _, _ -> "{}" }

    private val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        val url = chain.request().url
        val nom = url.pathSegments.last()
        synchronized(appels) { appels += nom to url.queryParameterNames.associateWith { url.queryParameterValues(it).filterNotNull() } }
        val extra = reponses(nom, url).trim().let { if (it == "{}" || it.isEmpty()) "" else ",$it" }
        val corps = """{"subsonic-response":{"status":"ok","version":"1.16.1"$extra}}"""
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(corps.toResponseBody("application/json".toMediaType())).build()
    }).build()

    private fun client(url: String = "https://musique.exemple.fr/") = SubsonicClient(url, "lea", "secret", http)

    private fun repondre(f: (String, HttpUrl) -> String) { reponses = f }

    @Test
    fun `adresse, https obligatoire sauf machine locale`() {
        assertEquals("https://musique.exemple.fr", SubsonicClient.normalizeBaseUrl(" musique.exemple.fr/ "))
        assertEquals("http://127.0.0.1:4533", SubsonicClient.normalizeBaseUrl("http://127.0.0.1:4533/"))
        assertEquals("http://localhost:4533", SubsonicClient.normalizeBaseUrl("http://localhost:4533"))
        try { SubsonicClient.normalizeBaseUrl("http://musique.exemple.fr"); fail() } catch (_: IllegalArgumentException) {}
        try { SubsonicClient.normalizeBaseUrl("  "); fail() } catch (_: IllegalArgumentException) {}
    }

    @Test
    fun `chaque appel porte le jeton, jamais le mot de passe`() = runBlocking {
        repondre { _, _ -> "{}" }
        client().refreshSession()
        val (nom, p) = appels.single()
        assertEquals("ping", nom)
        assertEquals(listOf("lea"), p["u"])
        assertEquals(32, p["t"]!!.single().length)
        assertEquals(16, p["s"]!!.single().length)
        assertFalse(p.values.flatten().contains("secret"))
        assertEquals(listOf("json"), p["f"])
    }

    @Test
    fun `une erreur du serveur devient une ApiException avec son code`() = runBlocking {
        reponses = { _, _ -> "" }
        val faux = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"subsonic-response":{"status":"failed","error":{"code":40,"message":"Wrong username or password"}}}"""
                    .toResponseBody("application/json".toMediaType())).build()
        }).build()
        try {
            SubsonicClient("https://x.fr", "lea", "mauvais", faux).connect()
            fail("aurait dû lever")
        } catch (e: ApiException) {
            assertEquals(40, e.code)
            assertTrue(e.message!!.contains("password"))
        }
    }

    @Test
    fun `albums, identifiant, artiste et annee lus, tri par date d ajout`() = runBlocking {
        repondre { _, _ -> """"albumList2":{"album":[{"id":"al1","name":"21","artist":"Adele","year":2011,"genre":"Pop"}]}""" }
        val r = client().albums(0, 15, sortBy = "time", sortDirection = "desc")
        assertEquals(listOf(Album("21", "Adele", "Adele", 2011)), r)
        assertEquals("al1", r.single().id)
        val p = appels.single().second
        assertEquals(listOf("newest"), p["type"])
        assertEquals(listOf("15"), p["size"])
    }

    @Test
    fun `albums d un genre et albums d un artiste`() = runBlocking {
        repondre { nom, _ ->
            when (nom) {
                "search3" -> """"searchResult3":{"artist":[{"id":"ar1","name":"Adele"},{"id":"ar2","name":"Adele Voisine"}]}"""
                "getArtist" -> """"artist":{"id":"ar1","album":[{"id":"a1","name":"19","artist":"Adele","year":2008},{"id":"a2","name":"21","artist":"Adele","year":2011}]}"""
                else -> """"albumList2":{"album":[{"id":"g1","name":"Kind of Blue","artist":"Miles Davis","year":1959}]}"""
            }
        }
        val c = client()
        assertEquals(listOf("19", "21"), c.albums(0, 10, artist = "adele").map { it.name })
        assertEquals(listOf("21"), c.albums(1, 10, artist = "adele").map { it.name })
        assertEquals("Kind of Blue", c.albums(0, 10, genre = "Jazz").single().name)
        val genre = appels.last().second
        assertEquals(listOf("byGenre"), genre["type"])
        assertEquals(listOf("Jazz"), genre["genre"])
        // L'artiste a été retrouvé par son nom exact : « Adele Voisine » n'est pas retenu.
        assertEquals(listOf("ar1"), appels.first { it.first == "getArtist" }.second["id"])
    }

    @Test
    fun `artistes, liste entiere decoupee et filtree cote appli`() = runBlocking {
        repondre { _, _ ->
            """"artists":{"index":[{"name":"A","artist":[{"id":"1","name":"Adele"},{"id":"2","name":"ABBA"}]},{"name":"B","artist":[{"id":"3","name":"Björk"}]}]}"""
        }
        val c = client()
        assertEquals(listOf("ABBA", "Adele", "Björk"), c.artists(0, 10).map { it.name })
        assertEquals(listOf("Adele"), c.artists(1, 1).map { it.name })
        assertEquals(listOf("Adele"), c.artists(0, 10, filter = "del").map { it.name })
        assertEquals("2", c.artists(0, 1).single().id)
        // L'écran Parcourir demande « tout » avec limit = -1 (comme pour Audio Station) : ne doit pas planter.
        assertEquals(listOf("ABBA", "Adele", "Björk"), c.artists(0, -1).map { it.name })
        assertEquals(listOf("Adele", "Björk"), c.artists(1, -1).map { it.name })
        assertEquals(1, appels.count { it.first == "getArtists" }) // liste lue une seule fois, puis découpée
    }

    @Test
    fun `titres d un album sans identifiant, retrouve par nom et artiste, puis memorise`() = runBlocking {
        repondre { nom, _ ->
            when (nom) {
                "search3" -> """"searchResult3":{"album":[
                    {"id":"x","name":"21","artist":"Autre","year":2011},
                    {"id":"al-21","name":"21","artist":"Adele","year":2011}]}"""
                else -> """"album":{"id":"al-21","song":[
                    {"id":"s2","title":"Deuxieme","track":2,"discNumber":1,"duration":200,"suffix":"MP3"},
                    {"id":"s1","title":"Premier","track":1,"discNumber":1,"duration":180,"suffix":"flac","albumId":"al-21"}]}"""
            }
        }
        val c = client()
        val album = Album("21", "Adele", "Adele", 2011)
        val titres = c.songs(album)
        assertEquals(listOf("s1", "s2"), titres.map { it.id })
        assertEquals("flac", titres[0].ext)
        assertEquals("mp3", titres[1].ext)
        assertEquals("al-21", titres[0].albumId)
        assertEquals(listOf("al-21"), appels.last().second["id"])
        c.songs(album)
        assertEquals(1, appels.count { it.first == "search3" }) // la deuxième fois, l'identifiant est connu
        assertNotNull(c.coverUrl(album, withSid = false))
    }

    @Test
    fun `album avec identifiant, un seul appel, pas de recherche`() = runBlocking {
        repondre { _, _ -> """"album":{"id":"a","song":[]}""" }
        client().songs(Album("21", "Adele", "Adele", 2011, id = "a"))
        assertEquals(listOf("getAlbum"), appels.map { it.first })
    }

    @Test
    fun `pochettes, l URL sans session sert de cle de cache, avec session elle porte le jeton`() {
        val c = client()
        val album = Album("21", "Adele", "Adele", 2011, id = "al1")
        val sans = c.coverUrl(album, withSid = false)!!
        val avec = c.coverUrl(album, withSid = true)!!
        assertFalse(sans.contains("t="))
        assertFalse(sans.contains("secret"))
        assertTrue(avec.startsWith(sans))
        assertTrue(avec.contains("&t=") && avec.contains("&s=") && avec.contains("u=lea"))
        assertTrue(sans.contains("id=al-al1") && sans.contains("size=600"))
        assertEquals(c.coverUrl(album, true), c.coverUrl(album, true)) // stable : même sel
        assertNull(c.coverUrl(Album("Inconnu", "X", "X", 0), withSid = true)) // pas d'identifiant, pas encore retrouvé
        assertTrue(c.songCoverUrl("s9", false)!!.contains("id=s9"))
    }

    @Test
    fun `flux, original tel quel, sinon MP3 au debit demande`() {
        val c = client()
        val o = c.streamUrl("s1", "flac", AudioQuality.ORIGINAL)!!
        assertTrue(o.contains("/rest/stream?") && o.contains("id=s1") && o.contains("format=raw") && o.contains("t="))
        val m = c.streamUrl("s1", "flac", AudioQuality.MEDIUM)!!
        assertTrue(m.contains("format=mp3") && m.contains("maxBitRate=192"))
        assertFalse(m.contains("secret"))
    }

    @Test
    fun `genres, totaux et titres sans genre`() = runBlocking {
        repondre { _, _ -> """"genres":{"genre":[{"value":"Rock","songCount":10,"albumCount":2},{"value":"Jazz","songCount":5,"albumCount":1}]}""" }
        val c = client()
        assertEquals(listOf("Jazz", "Rock"), c.genres().map { it.name })
        assertEquals(15, c.songTotal(null))
        assertEquals(5, c.songTotal("jazz"))
        assertEquals(0, c.songTotal("Inconnu"))
        val avant = appels.count { it.first == "getGenres" }
        c.songTotal(null); c.songTotal("jazz")
        assertEquals(avant, appels.count { it.first == "getGenres" }) // totaux mis en cache
    }

    @Test
    fun `bibliotheque paginee par recherche vide, notes lues`() = runBlocking {
        repondre { _, _ -> """"searchResult3":{"song":[{"id":"s1","title":"T","artist":"A","userRating":4},{"id":"s2","title":"U","artist":"A"}]}""" }
        val c = client()
        val page = c.libraryRatingsPage(200, 2)
        assertEquals(listOf(4, 0), page.map { it.second })
        val p = appels.single().second
        assertEquals(listOf(""), p["query"])
        assertEquals(listOf("200"), p["songOffset"])
        assertEquals(listOf("2"), p["songCount"])
    }

    @Test
    fun `tirage au hasard reproductible avec une meme graine`() = runBlocking {
        repondre { nom, url ->
            if (nom == "getGenres") """"genres":{"genre":[{"value":"Rock","songCount":300,"albumCount":1}]}"""
            else {
                val o = url.queryParameter("songOffset") ?: url.queryParameter("offset")
                """"searchResult3":{"song":[{"id":"s$o","title":"t","artist":"a"}]}""".replace("searchResult3", if (nom == "search3") "searchResult3" else "songsByGenre")
            }
        }
        val a = client().randomSongs(6, null, Random(42)).map { it.id }
        val b = client().randomSongs(6, null, Random(42)).map { it.id }
        assertTrue(a.isNotEmpty())
        assertEquals(a, b)
    }

    @Test
    fun `notes`() = runBlocking {
        repondre { _, _ -> """"song":{"id":"s1","userRating":3}""" }
        val c = client()
        assertEquals(3, c.rating("s1"))
        c.setRating("s1", 9)
        val p = appels.last().second
        assertEquals(listOf("5"), p["rating"]) // borne à 5
        assertEquals(listOf("s1"), p["id"])
    }

    @Test
    fun `playlists, celles du compte seulement, operations`() = runBlocking {
        repondre { nom, _ ->
            when (nom) {
                "getPlaylists" -> """"playlists":{"playlist":[
                    {"id":"p2","name":"Zen","owner":"lea"},{"id":"p1","name":"Course","owner":"LEA"},{"id":"p9","name":"Publique","owner":"marc","public":true}]}"""
                "createPlaylist" -> """"playlist":{"id":"pNew","name":"x"}"""
                else -> ""
            }
        }
        val c = client()
        assertEquals(listOf("Course", "Zen"), c.playlists().map { it.name })
        assertEquals("pNew", c.createPlaylist("x", listOf("s1", "s2")))
        assertEquals(listOf("s1", "s2"), appels.last().second["songId"])
        c.addToPlaylist("p1", listOf("s3", "s4"))
        assertEquals(listOf("s3", "s4"), appels.last().second["songIdToAdd"])
        c.removeFromPlaylist("p1", 2)
        assertEquals(listOf("2"), appels.last().second["songIndexToRemove"])
        c.renamePlaylist("p1", "Nouveau")
        assertEquals(listOf("Nouveau"), appels.last().second["name"])
        c.reorderPlaylist("p1", listOf("s2", "s1"))
        val r = appels.last()
        assertEquals("createPlaylist", r.first)
        assertEquals(listOf("p1"), r.second["playlistId"])
        assertEquals(listOf("s2", "s1"), r.second["songId"])
        c.deletePlaylist("p1")
        assertEquals("deletePlaylist", appels.last().first)
    }

    @Test
    fun `identite de la source`() {
        val c = client("https://musique.exemple.fr/")
        assertEquals("subsonic|https://musique.exemple.fr|lea", c.sourceKey)
        assertEquals("lea · musique.exemple.fr", c.displayName)
        assertNull(c.files)
        assertTrue(c.canTranscodeMp3)
    }

    @Test
    fun `cle de cache d une pochette Subsonic, sans jeton ni sel`() {
        val c = client()
        val album = Album("21", "Adele", "Adele", 2011, id = "al1")
        val avec = c.coverUrl(album, withSid = true)!!
        val sans = c.coverUrl(album, withSid = false)!!
        assertEquals(SynoClient.stableKey(sans), SynoClient.stableKey(avec))
        assertFalse(SynoClient.stableKey(avec).contains("t="))
        assertTrue(SynoClient.stableKey(avec).contains("id=al-al1"))
        // Une adresse Synology garde son comportement : seul _sid disparait.
        assertEquals("https://nas/webapi/x.cgi?api=A&id=1", SynoClient.stableKey("https://nas/webapi/x.cgi?api=A&id=1&_sid=abc"))
    }

    @Test
    fun `serveur joignable ou non`() = runBlocking {
        assertTrue(client().reachable(2_000))
        val panne = OkHttpClient.Builder().addInterceptor(Interceptor { throw java.io.IOException("réseau coupé") }).build()
        assertFalse(SubsonicClient("https://x.fr", "lea", "s", panne).reachable(2_000))
        val certificat = OkHttpClient.Builder().addInterceptor(Interceptor { throw javax.net.ssl.SSLException("certificat") }).build()
        assertTrue(SubsonicClient("https://x.fr", "lea", "s", certificat).reachable(2_000))
    }

    @Test
    fun `messages d erreur de connexion`() {
        assertEquals("Identifiants incorrects", subsonicErrorMessage(ApiException(40, "Wrong username or password")))
        assertEquals("Seul HTTPS est accepté", subsonicErrorMessage(IllegalArgumentException("Seul HTTPS est accepté")))
        assertTrue(subsonicErrorMessage(java.io.IOException("x")).startsWith("Impossible de joindre le serveur"))
        assertTrue(subsonicErrorMessage(javax.net.ssl.SSLException("x")).startsWith("Certificat non reconnu"))
    }
}
