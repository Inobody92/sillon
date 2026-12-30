package io.github.inobody92.sillon.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlphabetTest {

    @Test fun `la lettre ignore accents, casse et ponctuation de tete, le reste va dans diese`() {
        assertEquals("E", letterOf("Élodie"))
        assertEquals("Z", letterOf("zaz"))
        assertEquals("#", letterOf("2Pac"))
        assertEquals("S", letterOf("(Sandy) Alex G"))
        assertEquals("#", letterOf("!!!"))
        assertEquals("#", letterOf(""))
        assertEquals("N", letterOf("Ñandú"))
    }

    @Test fun `le tri range les accentues avec leur lettre`() {
        val sorted = listOf("Zaz", "Édith Piaf", "abba", "Eddy", "2Pac").sortedBy { sortKey(it) }
        assertEquals(listOf("2Pac", "abba", "Eddy", "Édith Piaf", "Zaz"), sorted)
    }

    @Test fun `une lettre absente mene a la suivante, sinon a la derniere`() {
        val present = setOf("A", "E", "Z")
        assertEquals("E", targetLetter(present, "E"))
        assertEquals("E", targetLetter(present, "B"))
        assertEquals("Z", targetLetter(present, "Y"))
        assertEquals("B", targetLetter(setOf("A", "B"), "Z"))
        assertEquals("A", targetLetter(setOf("A"), "#"))
        assertNull(targetLetter(emptySet(), "A"))
    }

    @Test fun `la position du doigt donne la lettre, bornee aux extremites`() {
        // 27 lettres sur 270 px : 10 px par lettre
        assertEquals(0, letterIndexAt(0f, 270f))
        assertEquals(0, letterIndexAt(9.9f, 270f))
        assertEquals(1, letterIndexAt(10f, 270f))
        assertEquals(26, letterIndexAt(269f, 270f))
        assertEquals(26, letterIndexAt(900f, 270f))
        assertEquals(0, letterIndexAt(-40f, 270f))
        assertEquals(0, letterIndexAt(5f, 0f))
    }

    @Test fun `les en-tetes de lettre ne sont ajoutes qu'au changement de lettre`() {
        val items = listOf("abba", "Adele", "Bashung", "Édith", "Zaz").map { IndexItem(it, it) }
        val rows = buildRows(items)
        assertEquals(listOf("A", "B", "E", "Z"), rows.filterIsInstance<IndexRow.Header>().map { it.letter })
        assertEquals(5, rows.filterIsInstance<IndexRow.Entry>().size)
        assertEquals("h/A", rows.first().key)
    }
}
