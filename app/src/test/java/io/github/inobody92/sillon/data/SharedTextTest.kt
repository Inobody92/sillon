package io.github.inobody92.sillon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedTextTest {

    @Test
    fun `partage Shazam en anglais`() {
        assertEquals(
            "Heat Waves Glass Animals",
            searchQueryFromShare("I used Shazam to discover Heat Waves by Glass Animals. https://shz.am/t123456"),
        )
    }

    @Test
    fun `partage Shazam en francais`() {
        assertEquals(
            "Les voisines Renan Luce",
            searchQueryFromShare("J'ai découvert Les voisines de Renan Luce avec Shazam. https://www.shazam.com/track/1/x"),
        )
    }

    @Test
    fun `titre tiret artiste avec guillemets`() {
        assertEquals("Mr. Sandman The Chordettes", searchQueryFromShare("« Mr. Sandman » - The Chordettes"))
    }

    @Test
    fun `un de dans le titre est conserve, seul le dernier separateur saute`() {
        assertEquals(
            "Au Téléphone Avec Maman Renan Luce",
            searchQueryFromShare("Au Téléphone Avec Maman de Renan Luce"),
        )
    }

    @Test
    fun `un lien seul ne donne rien`() {
        assertNull(searchQueryFromShare("https://open.spotify.com/track/abc?si=x"))
        assertNull(searchQueryFromShare("   "))
        assertNull(searchQueryFromShare(null))
    }

    @Test
    fun `texte long tronque`() {
        assertEquals(SHARED_QUERY_MAX, searchQueryFromShare("a".repeat(500) + " b")!!.length)
    }
}
