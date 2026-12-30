package io.github.inobody92.sillon.ui

import io.github.inobody92.sillon.data.Artist
import io.github.inobody92.sillon.data.RemoteAlbum
import io.github.inobody92.sillon.data.RemoteArtist
import io.github.inobody92.sillon.data.RemoteSong
import io.github.inobody92.sillon.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteDownloadsTest {

    private fun local(title: String, artist: String) =
        Song("1", title, artist, "Album", artist, 1, 1, 200, "m4a")

    private fun remote(id: String, title: String, artist: String) =
        RemoteSong(id, title, artist, "Album", null, 200, null)

    private fun remoteArtist(id: String, name: String) = RemoteArtist(id, name, null, true, null, null, null, null)

    @Test
    fun `une chanson deja presente n'est pas proposee, accents et casse ignores`() {
        val (songs, _, _) = missingFromLibrary(
            listOf(remote("a", "Désenchantée", "Mylène Farmer"), remote("b", "Libertine", "Mylène Farmer")),
            emptyList(),
            listOf(local("desenchantee", "MYLENE FARMER")),
            emptyList(),
        )
        assertEquals(listOf("b"), songs.map { it.id })
    }

    @Test
    fun `meme titre chez un autre artiste reste propose`() {
        val (songs, _, _) = missingFromLibrary(
            listOf(remote("a", "Hello", "Lionel Richie")),
            emptyList(),
            listOf(local("Hello", "Adele")),
            emptyList(),
        )
        assertEquals(1, songs.size)
    }

    @Test
    fun `l'artiste de la bibliotheque peut etre un sur-ensemble (featuring)`() {
        val (songs, _, _) = missingFromLibrary(
            listOf(remote("a", "Baby Boy", "Beyoncé")),
            emptyList(),
            listOf(local("Baby Boy", "Beyoncé feat. Sean Paul")),
            emptyList(),
        )
        assertTrue(songs.isEmpty())
    }

    @Test
    fun `un artiste deja present n'est pas propose`() {
        val (_, artists, _) = missingFromLibrary(
            emptyList(),
            listOf(remoteArtist("1", "Indochine"), remoteArtist("2", "Muse")),
            emptyList(),
            listOf(Artist("indochine")),
        )
        assertEquals(listOf("2"), artists.map { it.id })
    }

    @Test
    fun `un album deja present n'est pas propose`() {
        val local = listOf(io.github.inobody92.sillon.data.Album("Discovery", "Daft Punk", "Daft Punk", 2001))
        val (_, _, albums) = missingFromLibrary(
            emptyList(), emptyList(), emptyList(), emptyList(),
            listOf(
                RemoteAlbum("1", "Discovery", "Daft Punk", null, 14, "2001"),
                RemoteAlbum("2", "Homework", "Daft Punk", null, 16, "1997"),
                RemoteAlbum("3", "Discovery", "Data Punk", null, 16, null),
            ),
            local,
        )
        assertEquals(listOf("2", "3"), albums.map { it.id })
    }

    @Test
    fun `reconnaissance d'un lien`() {
        assertTrue(looksLikeLink("https://www.youtube.com/watch?v=abc"))
        assertTrue(looksLikeLink("  http://youtu.be/abc "))
        assertFalse(looksLikeLink("https://exemple.fr avec du texte"))
        assertFalse(looksLikeLink("indochine"))
    }
}
