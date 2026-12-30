package io.github.inobody92.sillon.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnknownSongTest {
    private fun song(id: String = "music_1", title: String = "T", ext: String = "m4a") =
        Song(id, title, "A", "Al", "A", 1, 1, 200, ext)

    @Test
    fun `titre normal connu`() = assertFalse(song().isUnknown())

    @Test
    fun `identifiant vide, inconnu`() = assertTrue(song(id = "").isUnknown())

    @Test
    fun `ni titre ni fichier, inconnu`() = assertTrue(song(title = "", ext = "").isUnknown())

    @Test
    fun `sans titre mais avec fichier, connu`() = assertFalse(song(title = "").isUnknown())
}
