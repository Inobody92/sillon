package io.github.inobody92.sillon.data

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelatedArtistsTest {

    private fun song(id: String, artist: String, genre: String = "Rock", year: Int = 1980) =
        Song(id, "t$id", artist, "al", artist, 1, 1, 200, "m4a", genre, year)

    @Test
    fun `nom d'artiste compare sans accents, casse ni ponctuation`() {
        assertEquals("mylene farmer", artistNameKey("Mylène  FARMER"))
        assertEquals("ac dc", artistNameKey("AC/DC"))
        assertEquals("bigflo oli", artistNameKey("Bigflo & Oli"))
    }

    @Test
    fun `le bonus decroit avec le rang, de 100 a 40 pour cent`() {
        val cands = listOf(song("1", "A"), song("2", "B"), song("3", "C"), song("4", "Inconnu"))
        val boost = relatedBoost(cands, listOf("a", "B", "C"))
        assertEquals(SimilarTuning.RELATED_ARTIST * 1.0, boost.getValue("1"), 1e-9)
        assertEquals(SimilarTuning.RELATED_ARTIST * 0.7, boost.getValue("2"), 1e-9)
        assertEquals(SimilarTuning.RELATED_ARTIST * 0.4, boost.getValue("3"), 1e-9)
        assertTrue("4" !in boost)
    }

    @Test
    fun `un seul artiste proche, bonus plein, et sans liste, rien`() {
        assertEquals(SimilarTuning.RELATED_ARTIST, relatedBoost(listOf(song("1", "A")), listOf("A")).getValue("1"), 1e-9)
        assertEquals(emptyMap<String, Double>(), relatedBoost(listOf(song("1", "A")), emptyList()))
    }

    @Test
    fun `noms relus a l'identique, entree illisible vide`() {
        val noms = listOf("Mylène Farmer", "Téléphone")
        assertEquals(noms, namesFromJson(namesToJson(noms)))
        assertEquals(emptyList<String>(), namesFromJson("pas du json"))
    }

    @Test
    fun `le bonus fait apparaitre les artistes proches dans la serie`() {
        val seed = song("0", "Queen")
        val autres = (1..40).map { song("o$it", "Artiste$it") }   // même genre, même époque
        val voulu = autres[7]
        fun apparitions(boost: Map<String, Double>) = (1..300).count { n ->
            similarSongs(seed, autres, count = 5, random = Random(n), boost = boost).any { it.id == voulu.id }
        }
        val sans = apparitions(emptyMap())
        val avec = apparitions(relatedBoost(autres, listOf("Artiste8")))
        assertTrue("avec=$avec sans=$sans", avec > sans * 1.5)
    }
}
