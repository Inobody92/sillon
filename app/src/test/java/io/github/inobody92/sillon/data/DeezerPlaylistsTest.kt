package io.github.inobody92.sillon.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeezerPlaylistsTest {

    private fun local(id: String, title: String, artist: String) = Song(id, title, artist, "Album", artist, 1, 1, 200, "m4a")
    private fun track(id: String, title: String, artist: String) = DzTrack(id, title, artist, "Album")

    @Test
    fun `lien de playlist Deezer reconnu, avec ou sans langue et parametres`() {
        assertEquals("123456", deezerPlaylistId("https://www.deezer.com/fr/playlist/123456"))
        assertEquals("123456", deezerPlaylistId("https://deezer.com/playlist/123456?utm_source=x"))
        assertEquals("42", deezerPlaylistId(" https://www.deezer.com/en/playlist/42/ "))
        assertNull(deezerPlaylistId("https://www.deezer.com/fr/album/123"))
        assertNull(deezerPlaylistId("https://youtube.com/playlist?list=PL1"))
        assertNull(deezerPlaylistId("rock 90"))
    }

    @Test
    fun `playlists lues, champs null ignores`() {
        val json = JSONObject(
            """{"data":[
              {"id":1,"title":"Rock 90","nb_tracks":50,"picture_medium":"http://x/p.jpg","user":{"name":"Léa"}},
              {"id":2,"title":"Vide","nb_tracks":null,"picture_medium":null,"user":null},
              {"id":3,"title":null}
            ]}""",
        )
        val p = parseDzPlaylists(json)
        assertEquals(listOf("1", "2"), p.map { it.id })
        assertEquals("Léa", p[0].owner)
        assertNull(p[1].trackCount)
        assertNull(p[1].cover)
        assertNull(p[1].owner)
    }

    @Test
    fun `titres lus, titres locaux d'un compte (id negatif) ignores`() {
        val json = JSONObject(
            """{"data":[
              {"id":10,"title":"Wonderwall","artist":{"name":"Oasis"},"album":{"title":"Morning Glory"}},
              {"id":-5,"title":"Fichier perso","artist":{"name":"Moi"}},
              {"id":11,"title":"Sans artiste"}
            ]}""",
        )
        val t = parseDzTracks(json)
        assertEquals(listOf("10", "11"), t.map { it.id })
        assertEquals("", t[1].artist)
    }

    @Test
    fun `rapprochement, accents, casse, feat et versions ignores, ordre de la playlist conserve`() {
        val tracks = listOf(
            track("1", "Désenchantée", "Mylène Farmer"),
            track("2", "Libertine", "Mylène Farmer"),
            track("3", "Hello (Remastered 2015)", "Adele"),
            track("4", "Hello", "Lionel Richie"),
        )
        val library = listOf(
            local("b", "Hello", "Adele"),
            local("a", "desenchantee", "MYLENE FARMER feat. Quelqu'un"),
        )
        val m = matchPlaylist(tracks, library)
        assertEquals(listOf("a", "b"), m.songIds)
        assertEquals(listOf("2", "4"), m.missing.map { it.id })
    }

    @Test
    fun `un meme titre local n'est pas ajoute deux fois`() {
        val tracks = listOf(track("1", "Intro", "X"), track("2", "Intro", "X"))
        val m = matchPlaylist(tracks, listOf(local("a", "Intro", "X")))
        assertEquals(listOf("a"), m.songIds)
        assertTrue(m.missing.isEmpty())
    }
}
