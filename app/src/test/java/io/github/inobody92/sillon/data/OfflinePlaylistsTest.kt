package io.github.inobody92.sillon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePlaylistsTest {

    private fun song(id: String) = Song(id, "t$id", "a", "al", "a", 1, 1, 100, "mp3")
    private fun col(id: String, type: String, name: String, vararg ids: String) = OfflineCollection(id, type, name, "x", ids.toList())

    @Test
    fun `playlists epinglees reprises avec l'identifiant du NAS, albums et artistes ignores`() {
        val cols = listOf(
            col("playlist:playlist_1", "playlist", "Titres likés"),
            col("album:A|B", "album", "B"),
            col("artist:X", "artist", "X"),
            col("playlist:shared_2", "playlist", "Partagée"),
        )
        val p = offlinePlaylists(cols)
        assertEquals(listOf("playlist_1", "shared_2"), p.map { it.id })
        assertEquals(listOf("Titres likés", "Partagée"), p.map { it.name })
        assertTrue(p[1].isShared)
    }

    @Test
    fun `titres d'une playlist epinglee, ceux deja telecharges dans l'ordre`() {
        val state = OfflineState(
            songs = mapOf("2" to OfflineSong(song("2"), 1), "1" to OfflineSong(song("1"), 1)),
            collections = listOf(col("playlist:p", "playlist", "L", "1", "3", "2")),
        )
        assertEquals(listOf("1", "2"), offlinePlaylistSongs(state, "p").map { it.id }) // « 3 » n'est pas encore arrivé
        assertTrue(offlinePlaylistSongs(state, "autre").isEmpty())
    }
}
