package io.github.inobody92.sillon.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Essai contre un vrai serveur Subsonic (Navidrome). Ignoré tant que SUBSONIC_LIVE_URL n'est pas définie.
 * Ce test MODIFIE les notes et crée puis supprime une playlist : à ne lancer que sur un serveur de test local.
 *   SUBSONIC_LIVE_URL=http://127.0.0.1:4533 SUBSONIC_LIVE_USER=admin SUBSONIC_LIVE_PWD=… ./gradlew :app:testDebugUnitTest --tests '*SubsonicLiveTest'
 */
class SubsonicLiveTest {

    private val url = System.getenv("SUBSONIC_LIVE_URL")
    private val http = OkHttpClient()

    private fun client(): SubsonicClient {
        assumeTrue("SUBSONIC_LIVE_URL absente : essai contre un vrai serveur ignoré", !url.isNullOrBlank())
        assumeTrue("Serveur de test local uniquement", url!!.contains("127.0.0.1") || url.contains("localhost"))
        return SubsonicClient(url, System.getenv("SUBSONIC_LIVE_USER") ?: "admin", System.getenv("SUBSONIC_LIVE_PWD") ?: "", http)
    }

    @Test
    fun `parcours complet contre un vrai serveur`() = runBlocking {
        val c = client()
        c.connect()
        val total = c.freshSongTotal()
        assertTrue("bibliothèque vide", total > 0)
        val page = c.libraryPage(0, 50)
        assertTrue(page.isNotEmpty())
        val song = page.first()
        assertTrue("identifiant d'album absent", song.albumId.isNotEmpty())
        // Albums et titres, par identifiant puis par nom seul
        val album = c.albums(0, 50).first { it.id == song.albumId }
        assertTrue(c.songs(album).any { it.id == song.id })
        assertTrue(c.songs(album.copy(id = "")).any { it.id == song.id })
        assertTrue(c.albums(0, 10, artist = album.albumArtist).isNotEmpty())
        assertTrue(c.songsByArtist(song.artist).any { it.id == song.id })
        assertTrue(c.artists(0, 500).any { it.name == song.artist })
        assertTrue(c.genres().isNotEmpty())
        assertEquals(song.id, c.songsByIds(listOf(song.id)).single().id)
        assertTrue(c.searchSongs(song.title.take(4)).isNotEmpty())
        assertTrue(c.randomSongs(5, null, Random(1)).isNotEmpty())
        // Notes
        val avant = c.rating(song.id)
        c.setRating(song.id, 4)
        assertEquals(4, c.rating(song.id))
        c.setRating(song.id, avant)
        // Playlists
        val ids = page.take(3).map { it.id }
        val pid = c.createPlaylist("sillon-essai", ids)
        try {
            assertTrue(c.playlists().any { it.id == pid })
            assertEquals(ids, c.playlistSongs(pid).map { it.id })
            c.reorderPlaylist(pid, ids.reversed())
            assertEquals(ids.reversed(), c.playlistSongs(pid).map { it.id })
            assertTrue("le nom doit survivre à la réécriture", c.playlists().any { it.id == pid && it.name == "sillon-essai" })
            c.removeFromPlaylist(pid, 0)
            assertEquals(ids.reversed().drop(1), c.playlistSongs(pid).map { it.id })
            c.addToPlaylist(pid, listOf(ids[0]))
            assertEquals(3, c.playlistSongs(pid).size)
            c.renamePlaylist(pid, "sillon-essai-2")
            assertTrue(c.playlists().any { it.name == "sillon-essai-2" })
        } finally {
            c.deletePlaylist(pid)
        }
        assertTrue(c.playlists().none { it.id == pid })
        // Pochettes et flux : de vraies requêtes HTTP
        fun status(u: String?): Pair<Int, String?> =
            http.newCall(Request.Builder().url(u!!).build()).execute().use { it.code to it.header("Content-Type") }
        val flux = status(c.streamUrl(song.id, song.ext, AudioQuality.ORIGINAL))
        assertEquals(200, flux.first)
        assertTrue(flux.second!!.startsWith("audio/"))
        assertEquals(200, status(c.streamUrl(song.id, song.ext, AudioQuality.LOW)).first)
        println("cover titre: " + status(c.songCoverUrl(song.id, true)))
        println("cover album: " + status(c.coverUrl(album, true)))
    }
}
