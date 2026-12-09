package io.github.inobody92.sillon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomRadiosTest {

    private fun song(id: String, genre: String = "Rock", year: Int = 1980, artist: String = "A") =
        Song(id, "t$id", artist, "al", artist, 1, 1, 200, "m4a", genre, year)

    @Test
    fun `genres et periode filtrent, sans critere tout passe`() {
        val songs = listOf(song("1", "Rock", 1975), song("2", "Pop", 1985), song("3", "Rock", 1995), song("4", "Rock", 0))
        assertEquals(listOf("1", "3", "4"), filterForRadio(songs, RadioSpec(genres = setOf("rock"))).map { it.id })
        assertEquals(listOf("1", "2"), filterForRadio(songs, RadioSpec(yearFrom = 1970, yearTo = 1989)).map { it.id })
        assertEquals(listOf("1"), filterForRadio(songs, RadioSpec(setOf("Rock"), 1970, 1989)).map { it.id })
        assertEquals(4, filterForRadio(songs, RadioSpec()).size)
    }

    @Test
    fun `borne ouverte, une seule date`() {
        val songs = listOf(song("1", year = 1975), song("2", year = 1995))
        assertEquals(listOf("2"), filterForRadio(songs, RadioSpec(yearFrom = 1990)).map { it.id })
        assertEquals(listOf("1"), filterForRadio(songs, RadioSpec(yearTo = 1980)).map { it.id })
    }

    @Test
    fun `genres les plus presents`() {
        val songs = listOf(song("1", "Rock"), song("2", "Rock"), song("3", "Pop"), song("4", ""), song("5", "Jazz"), song("6", "Pop"))
        assertEquals(setOf("Rock", "Pop"), topGenres(songs, 2))
    }

    @Test
    fun `resume lisible`() {
        assertEquals("Toute la bibliothèque", CustomRadio("1", "R", RadioSpec()).summary())
        assertEquals("Pop, Rock · 1970–1989", CustomRadio("1", "R", RadioSpec(setOf("Rock", "Pop"), 1970, 1989)).summary())
        assertEquals("Queen", CustomRadio("1", "R", RadioSpec(artists = setOf("Queen"))).summary())
        assertEquals("Jazz, Pop… · …–1999 · 2 artistes", CustomRadio("1", "R", RadioSpec(setOf("Rock", "Pop", "Jazz"), null, 1999, setOf("A", "B"))).summary())
    }

    @Test
    fun `radios relues a l'identique, entree cassee ignoree`() {
        val radios = listOf(
            CustomRadio("a1", "Soirée", RadioSpec(setOf("Rock"), 1970, 1989, setOf("Queen"))),
            CustomRadio("b2", "Calme", RadioSpec()),
        )
        assertEquals(radios, customRadiosFromJson(customRadiosToJson(radios)))
        assertEquals(emptyList<CustomRadio>(), customRadiosFromJson("pas du json"))
        assertNull(customRadioFromJson(org.json.JSONObject("{\"name\":\"sans id\"}")))
    }
}
