package io.github.inobody92.sillon.data

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarTest {

    private fun song(id: String, artist: String = "A$id", genre: String = "", year: Int = 0) =
        Song(id, "t$id", artist, "al$id", artist, 1, 1, 200, "m4a", genre, year)

    private val seed = song("0", artist = "Queen", genre = "Rock", year = 1980)

    @Test
    fun `meme genre et meme epoque plus proche que genre et epoque differents`() {
        val proche = similarity(seed, song("1", genre = "Rock", year = 1982))
        val loin = similarity(seed, song("2", genre = "Rap", year = 2020))
        assertTrue(proche > loin)
    }

    @Test
    fun `genre partiel entre les deux, entre l'identique et rien`() {
        val identique = similarity(seed, song("1", genre = "Rock", year = 1980))
        val partiel = similarity(seed, song("2", genre = "Rock/Pop", year = 1980))
        val mot = similarity(seed, song("3", genre = "Hard Rock", year = 1980))
        val rien = similarity(seed, song("4", genre = "Jazz", year = 1980))
        assertTrue(identique > partiel && partiel > mot && mot > rien)
    }

    @Test
    fun `l'ecart d'annees fait decroitre le score`() {
        val a = similarity(seed, song("1", genre = "Rock", year = 1981))
        val b = similarity(seed, song("2", genre = "Rock", year = 1995))
        val c = similarity(seed, song("3", genre = "Rock", year = 2020))
        assertTrue(a > b && b > c)
    }

    @Test
    fun `annee inconnue ne disqualifie pas`() {
        val inconnue = similarity(seed, song("1", genre = "Rock"))
        val tresLoin = similarity(seed, song("2", genre = "Rock", year = 2024))
        assertTrue(inconnue > tresLoin) // 0,3 pour l'inconnue contre ~0 pour 44 ans d'écart
    }

    @Test
    fun `meme artiste et titres enchaines a l'ecoute comptent`() {
        val base = similarity(seed, song("1", artist = "Autre", genre = "Rock", year = 1980))
        val memeArtiste = similarity(seed, song("2", artist = "queen", genre = "Rock", year = 1980))
        val voisin = similarity(seed, song("3", artist = "Autre", genre = "Rock", year = 1980), neighbors = setOf("3"))
        assertTrue(memeArtiste > base)
        assertTrue(voisin > base)
    }

    @Test
    fun `voisins dans l'historique, juste avant et juste apres`() {
        val histo = listOf("a", "b", "c", "d")
        assertEquals(setOf("a", "c"), neighborsInHistory(histo, "b"))
        assertEquals(setOf("b"), neighborsInHistory(histo, "a"))
        assertEquals(emptySet<String>(), neighborsInHistory(histo, "z"))
    }

    @Test
    fun `la serie exclut le titre de depart et limite les titres d'un meme artiste`() {
        val candidats = listOf(seed) + (1..10).map { song("q$it", artist = "Queen", genre = "Rock", year = 1980) } +
            (1..10).map { song("o$it", genre = "Rock", year = 1981) }
        val serie = similarSongs(seed, candidats, count = 12, random = Random(1))
        assertFalse(serie.any { it.id == seed.id })
        assertTrue(serie.count { artistKey(it) == "queen" } <= SimilarTuning.MAX_PER_ARTIST)
        assertEquals(serie.map { it.id }.toSet().size, serie.size)
    }

    @Test
    fun `la serie reste proche, un genre eloigne n'arrive pas avant les proches`() {
        val proches = (1..40).map { song("p$it", genre = "Rock", year = 1978 + it % 6) }
        val loin = (1..40).map { song("l$it", genre = "Rap", year = 2022) }
        val serie = similarSongs(seed, proches + loin, count = 20, random = Random(7))
        assertTrue(serie.count { it.id.startsWith("p") } > serie.count { it.id.startsWith("l") })
    }

    @Test
    fun `sans candidat, serie vide`() {
        assertEquals(emptyList<Song>(), similarSongs(seed, listOf(seed)))
    }

    @Test
    fun `le gout pese dans le tirage`() {
        val bons = (1..30).map { song("b$it", genre = "Rock", year = 1980) }
        val mauvais = (1..30).map { song("m$it", genre = "Rock", year = 1980) }
        val serie = similarSongs(seed, bons + mauvais, count = 15, random = Random(3), taste = { if (it.id.startsWith("b")) 5.0 else 0.05 })
        assertTrue(serie.count { it.id.startsWith("b") } > serie.count { it.id.startsWith("m") })
    }
}
