package io.github.inobody92.sillon.playback

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CastItemDataTest {
    private val item = CastItemData(
        id = "music_42", uri = "sillon://song/music_42.flac?id=music_42", mime = "audio/flac",
        title = "Les Sillons", artist = "Vinyle Club", album = "Platine", albumArtist = "Vinyle Club",
        track = 3, durationMs = 215_000, artwork = "https://nas/cover?_sid=abc", parent = "album:Platine", radio = "chill",
    )

    @Test fun `un titre fait l'aller-retour par le JSON sans rien perdre`() {
        assertEquals(item, CastItemData.fromJson(JSONObject(item.toJson().toString())))
    }

    @Test fun `les champs facultatifs absents restent absents`() {
        val bare = item.copy(mime = null, artwork = null, parent = null, radio = null, track = 0, durationMs = 0)
        assertEquals(bare, CastItemData.fromJson(JSONObject(bare.toJson().toString())))
    }

    @Test fun `l'extension se lit dans l'adresse interne, avec ou sans parametres`() {
        assertEquals("flac", item.ext)
        assertEquals("m4a", item.copy(uri = "sillon://song/x.m4a").ext)
        assertEquals("", item.copy(uri = "sillon://song/x").ext)
    }

    @Test fun `un JSON venu d'ailleurs ou incomplet n'est pas pris pour un titre de Sillon`() {
        assertNull(CastItemData.fromJson(null))
        assertNull(CastItemData.fromJson(JSONObject("{\"foo\":1}")))
        assertNull(CastItemData.fromJson(JSONObject("{\"id\":\"x\"}")))
    }
}
