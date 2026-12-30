package io.github.inobody92.sillon.data

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeezerAccountTest {

    private fun local(id: String, title: String, artist: String, album: String = "Album") = Song(id, title, artist, album, artist, 1, 1, 200, "m4a")
    private fun track(id: String, title: String, artist: String, album: String = "Album") = DzTrack(id, title, artist, album)
    private fun fav(id: String, title: String, artist: String, tracks: Int? = 10) = DzFavAlbum(id, title, artist, tracks, null)

    @Test
    fun `identifiant de compte lu depuis un lien de profil ou un numero`() {
        assertEquals("123456", deezerUserId("https://www.deezer.com/fr/profile/123456"))
        assertEquals("42", deezerUserId(" https://deezer.com/profile/42?utm=x "))
        assertEquals("789", deezerUserId("789"))
        assertNull(deezerUserId("https://www.deezer.com/fr/playlist/123"))
        assertNull(deezerUserId("mon profil"))
    }

    @Test
    fun `albums favoris lus, identifiants invalides ignores`() {
        val a = parseDzFavAlbum(JSONObject("""{"id":5,"title":"Nevermind","nb_tracks":13,"cover_medium":"http://x/c.jpg","artist":{"name":"Nirvana"}}"""))!!
        assertEquals(DzFavAlbum("5", "Nevermind", "Nirvana", 13, "http://x/c.jpg"), a)
        assertNull(parseDzFavAlbum(JSONObject("""{"id":-3,"title":"Local"}""")))
        assertNull(parseDzFavAlbum(JSONObject("""{"id":9,"title":null}""")))
        assertNull(parseDzFavAlbum(null))
    }

    @Test
    fun `playlist des titres favoris reconnue`() {
        assertTrue(parseDzPlaylist(JSONObject("""{"id":1,"title":"Titres favoris","is_loved_track":true}"""))!!.loved)
        assertFalse(parseDzPlaylist(JSONObject("""{"id":2,"title":"Rock"}"""))!!.loved)
    }

    @Test
    fun `album present si 60 pourcent des titres sont la, ou un seul titre si le nombre est inconnu`() {
        val songs = listOf(local("1", "a", "Nirvana", "Nevermind"), local("2", "b", "Nirvana", "Nevermind"))
        assertFalse(albumPresent(fav("5", "Nevermind", "Nirvana", 13), songs)) // 2 sur 13
        assertTrue(albumPresent(fav("5", "Nevermind (Deluxe)", "Nirvana", 3), songs)) // 2 sur 3 : 60 % = 2
        assertTrue(albumPresent(fav("5", "Nevermind", "Nirvana", null), songs))
        assertFalse(albumPresent(fav("6", "Nevermind", "Autre", 3), songs + local("3", "c", "Autre2", "Nevermind").copy(albumArtist = "Zzz")))
    }

    @Test
    fun `plan du compte, favoris vers les titres likes et en playlist, playlist des favoris non doublonnee`() {
        val loved = listOf(track("1", "Hello", "Adele"), track("2", "Libertine", "Mylène Farmer"))
        val rock = DzPlaylist("10", "Rock", 1, null, "Léa") to listOf(track("3", "Wonderwall", "Oasis"))
        val lovedList = DzPlaylist("11", "Titres favoris", 2, null, null, loved = true) to loved
        val plan = planAccount(AccountData(loved, listOf(lovedList, rock), listOf(fav("5", "Nevermind", "Nirvana"))), listOf(local("a", "Hello", "Adele")))
        assertEquals(listOf("loved", "loved-playlist", "pl-10"), plan.playlists.map { it.key })
        assertEquals(listOf(ImportKind.LIKES, ImportKind.PLAYLIST, ImportKind.PLAYLIST), plan.playlists.map { it.kind })
        assertEquals(Likes.NAME, plan.playlists[0].name)
        assertEquals(1, plan.playlists[0].present)
        assertEquals(listOf("2"), plan.playlists[0].missing.map { it.id })
        assertEquals(listOf(false), plan.albums.map { it.present })
    }

    @Test
    fun `selection de depart, favoris likes et playlists nouvelles seulement`() {
        val loved = listOf(track("1", "Hello", "Adele"))
        val plan = planAccount(
            AccountData(loved, listOf(DzPlaylist("10", "Rock", 1, null, null) to listOf(track("3", "W", "O")), DzPlaylist("12", "Jazz", 1, null, null) to listOf(track("4", "X", "Y"))), listOf(fav("5", "N", "A"))),
            emptyList(),
        )
        assertEquals(setOf("loved", "pl-12"), defaultPlaylistPicks(plan, setOf("rock")))
        assertEquals(setOf("5"), defaultAlbumPicks(plan))
    }

    @Test
    fun `chaque titre manquant n'est demande qu'une fois`() {
        val t = track("1", "Hello", "Adele")
        val a = PlaylistPlan("a", "A", listOf(t), 0, listOf(t), false, null, ImportKind.PLAYLIST)
        val b = PlaylistPlan("b", "B", listOf(t, track("2", "X", "Y")), 0, listOf(t, track("2", "X", "Y")), false, null, ImportKind.LIKES)
        assertEquals(listOf("1", "2"), tracksToRequest(listOf(a, b)).map { it.id })
    }

    // ── envoi ──────────────────────────────────────────────────────────────────────────────────────────────

    private class FakeSender(val refuse: Set<String> = emptySet(), val failAt: String? = null) : DownloadSender {
        val songs = mutableListOf<String>()
        val albums = mutableListOf<String>()
        private var n = 0
        override suspend fun song(id: String): QueuedTask {
            if (id == failAt) throw DownloadServerException("réseau", DownloadServerException.Kind.NETWORK)
            if (id in refuse) throw DownloadServerException("déjà demandé", DownloadServerException.Kind.SERVER)
            songs += id
            return QueuedTask(++n, "t$id", 0)
        }
        override suspend fun album(id: String): QueuedTask {
            albums += id
            return QueuedTask(++n, "a$id", 0)
        }
    }

    private class MemoryStore : ImportStore {
        private val items = mutableListOf<PendingImport>()
        private fun PendingImport.same(o: PendingImport) = name == o.name && requestedAt == o.requestedAt && kind == o.kind
        override fun all(): List<PendingImport> = items.toList()
        override fun add(item: PendingImport) { items.removeAll { it.same(item) }; items += item }
        override fun remove(item: PendingImport) { items.removeAll { it.same(item) } }
    }

    private fun plan(key: String, name: String, vararg missing: DzTrack, kind: ImportKind = ImportKind.PLAYLIST) =
        PlaylistPlan(key, name, missing.toList(), 0, missing.toList(), false, null, kind)

    @Test
    fun `envoi, un titre commun a deux playlists est demande une fois et lie aux deux`() = runBlocking {
        val sender = FakeSender()
        val store = MemoryStore()
        val shared = track("1", "Hello", "Adele")
        val s = runAccountImport(
            listOf(plan("a", "A", shared, track("2", "X", "Y")), plan("b", "B", shared)),
            emptyList(), sender, store, delayMs = 0,
        )
        assertEquals(listOf("1", "2"), sender.songs)
        assertEquals(2, s.songs)
        assertEquals(2, s.playlists)
        val items = store.all().associateBy { it.name }
        assertEquals(listOf(1, 2), items.getValue("A").taskNumbers)
        assertEquals(listOf(1), items.getValue("B").taskNumbers)
    }

    @Test
    fun `envoi, un titre d'un album deja demande n'est pas redemande`() = runBlocking {
        val sender = FakeSender()
        val store = MemoryStore()
        val s = runAccountImport(
            listOf(plan("a", "A", track("1", "Smells Like", "Nirvana", "Nevermind"), track("2", "Autre", "Moi", "Disque"))),
            listOf(fav("5", "Nevermind (Deluxe)", "Nirvana")), sender, store, delayMs = 0,
        )
        assertEquals(listOf("5"), sender.albums)
        assertEquals(listOf("2"), sender.songs)
        assertEquals(1, s.albums)
        assertEquals(listOf(1, 2), store.all().single().taskNumbers) // l'album (1) puis le titre (2)
    }

    @Test
    fun `envoi, un refus du serveur est compte et on continue, une erreur reseau arrete tout`() = runBlocking {
        val refused = runAccountImport(listOf(plan("a", "A", track("1", "x", "y"), track("2", "z", "y"))), emptyList(), FakeSender(refuse = setOf("1")), MemoryStore(), delayMs = 0)
        assertEquals(1, refused.refused)
        assertEquals(1, refused.songs)
        assertNull(refused.error)

        val sender = FakeSender(failAt = "2")
        val store = MemoryStore()
        val broken = runAccountImport(listOf(plan("a", "A", track("1", "x", "y"), track("2", "z", "y"), track("3", "w", "y"))), emptyList(), sender, store, delayMs = 0)
        assertEquals("réseau", broken.error)
        assertEquals(listOf("1"), sender.songs)
        assertEquals(1, store.all().size) // l'importation déjà enregistrée reste : elle sera finalisée avec ce qui est arrivé
    }

    @Test
    fun `envoi, l'arret demande est respecte et le type d'importation est conserve`() = runBlocking {
        var stop = false
        val sender = FakeSender()
        val store = MemoryStore()
        val s = runAccountImport(
            listOf(plan("loved", "Titres likés", track("1", "x", "y"), kind = ImportKind.LIKES), plan("b", "B", track("2", "z", "y"))),
            emptyList(), sender, store, delayMs = 0, shouldStop = { stop }, onProgress = { stop = true },
        )
        assertTrue(s.stopped)
        assertEquals(listOf("1"), sender.songs)
        assertEquals(ImportKind.LIKES, store.all().single().kind)
    }
}
