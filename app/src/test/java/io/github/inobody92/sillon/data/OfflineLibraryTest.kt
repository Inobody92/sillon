package io.github.inobody92.sillon.data

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineLibraryTest {
    private fun song(id: String, title: String, artist: String, album: String, track: Int = 1, albumArtist: String = "", disc: Int = 1) =
        Song(id, title, artist, album, albumArtist, track, disc, 200, "mp3")

    private val songs = listOf(
        song("1", "Marée 2", "Les Sillons", "Face A", track = 2),
        song("2", "Marée 1", "Les Sillons", "Face A", track = 1),
        song("3", "Duo", "Invitée", "Face A", track = 3, albumArtist = "Les Sillons"),
        song("4", "Cendre", "Vinyle Club", "Platine"),
        song("5", "Seul", "Vinyle Club", ""),
        song("6", "Même nom", "Autre", "Platine"),
    )

    @Test fun `les titres sont groupes par album, dans l'ordre de l'album`() {
        val albums = offlineAlbums(songs)
        val faceA = albums.single { it.name == "Face A" }
        assertEquals("Les Sillons", faceA.artist)
        assertEquals(listOf("Marée 1", "Marée 2", "Duo"), faceA.songs.map { it.title })
    }

    @Test fun `l'artiste de l'album prime sur celui du titre, un invite n'eparpille pas l'artiste`() {
        val artists = offlineArtists(offlineAlbums(songs)).map { it.first }
        assertEquals(listOf("Autre", "Les Sillons", "Vinyle Club"), artists)
    }

    @Test fun `deux albums de meme nom d'artistes differents restent distincts, un titre sans album est range a part`() {
        val albums = offlineAlbums(songs)
        assertEquals(2, albums.count { it.name == "Platine" })
        assertEquals(1, albums.count { it.name == "Sans album" })
        assertEquals(albums.map { it.id }.toSet().size, albums.size) // identifiants uniques
    }

    @Test fun `les albums sont tries sans tenir compte des accents`() {
        val names = offlineAlbums(listOf(song("a", "x", "A", "Éclat"), song("b", "y", "B", "Abri"), song("c", "z", "C", "Zèbre"))).map { it.name }
        assertEquals(listOf("Abri", "Éclat", "Zèbre"), names)
    }

    @Test fun `rien de telecharge donne des listes vides`() {
        assertEquals(emptyList<OfflineAlbum>(), offlineAlbums(emptyList()))
        assertEquals(emptyList<Pair<String, List<OfflineAlbum>>>(), offlineArtists(emptyList()))
    }
}
