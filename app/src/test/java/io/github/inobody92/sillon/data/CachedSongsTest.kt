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
}
