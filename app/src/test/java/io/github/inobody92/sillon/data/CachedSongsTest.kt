package io.github.inobody92.sillon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CachedSongsTest {

    private fun song(id: String) = Song(id, "t$id", "a", "al", "a", 1, 1, 100, "mp3")

    @Test
    fun `cle du cache lue, identifiant et qualite`() {
        assertEquals("12" to "ORIGINAL", parseCacheKey("sillon://song/12.mp3?id=12#ORIGINAL"))
        assertEquals("a_b-3" to "HIGH", parseCacheKey("sillon://song/x.flac?foo=1&id=a_b-3#HIGH"))
    }

    @Test
    fun `cles etrangeres ou incompletes ignorees`() {
        assertNull(parseCacheKey("https://nas/stream?id=12#ORIGINAL"))
        assertNull(parseCacheKey("sillon://song/12.mp3?id=12")) // pas de qualité
        assertNull(parseCacheKey("sillon://song/12.mp3#ORIGINAL")) // pas d'identifiant
        assertNull(parseCacheKey("sillon://song/12.mp3?id=#ORIGINAL"))
    }

    @Test
    fun `titres hors ligne, telechargés d'abord et sans doublon avec le cache`() {
        val all = offlineSongs(listOf(song("1"), song("2")), listOf(song("2"), song("3"), song("3")))
        assertEquals(listOf("1", "2", "3"), all.map { it.id })
    }

    @Test
    fun `numero de piste lu dans un tag`() {
        assertEquals(3, leadingInt("3/12"))
        assertEquals(7, leadingInt(" 7 "))
        assertEquals(0, leadingInt(""))
        assertEquals(0, leadingInt("abc"))
    }

    @Test
    fun `fiches gardees dans le fichier, aller-retour`() {
        val songs = listOf(Song("music_1", "Titre", "Art", "Alb", "AA", 3, 2, 215, "m4a", "Rock", 1999), song("2"))
        assertEquals(songs, songsFromJson(songsToJson(songs)))
        assertEquals(emptyList<Song>(), songsFromJson("pas du json"))
    }

    @Test
    fun `titre sans tag reste visible`() {
        assertEquals("Titre inconnu", song("9").copy(title = "").withFallbacks().title)
    }
}
