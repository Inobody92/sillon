package io.github.inobody92.sillon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeezerAccountStoreTest {

    private val account = SavedAccount(
        userId = "123", name = "Maxime", readAt = 1_700_000_000_000L, skipped = 2,
        data = AccountData(
            loved = listOf(DzTrack("1", "Titre", "Artiste", "Album"), DzTrack("2", "Autre", "Art", "")),
            playlists = listOf(
                DzPlaylist("p1", "Ma playlist", 2, "http://c", "Moi", false) to listOf(DzTrack("3", "T3", "A3", "Al3")),
                DzPlaylist("p2", "Sans détails", null, null, null, true) to emptyList(),
            ),
            albums = listOf(DzFavAlbum("a1", "Album", "Artiste", 12, "http://cover"), DzFavAlbum("a2", "Autre", "", null, null)),
        ),
    )

    @Test
    fun `compte relu a l'identique`() {
        assertEquals(account, savedAccountFromJson(savedAccountToJson(account)))
    }

    @Test
    fun `fichier illisible ou incomplet, pas de compte`() {
        assertNull(savedAccountFromJson("pas du json"))
        assertNull(savedAccountFromJson("""{"userId":"1"}"""))
    }

    @Test
    fun `age d'une analyse`() {
        val t = 1_700_000_000_000L
        assertEquals("à l'instant", ageLabel(t, t + 30_000))
        assertEquals("il y a 5 min", ageLabel(t, t + 5 * 60_000))
        assertEquals("il y a 3 h", ageLabel(t, t + 3 * 3_600_000))
        assertEquals("il y a 2 j", ageLabel(t, t + 2 * 86_400_000))
        assertEquals("à l'instant", ageLabel(t, t - 1_000)) // horloge en retard : jamais négatif
    }
}
