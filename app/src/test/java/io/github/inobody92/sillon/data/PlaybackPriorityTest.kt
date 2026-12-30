package io.github.inobody92.sillon.data

import okhttp3.Request
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ce que la priorité à la lecture ne doit jamais retenir : la lecture et la connexion, sur chaque serveur. */
class PlaybackPriorityTest {

    private fun req(url: String) = Request.Builder().url(url).build()

    @Test
    fun `Synology, lecture et authentification passent, le reste attend`() {
        assertTrue(PlaybackPriority.isPlaybackOrAuth(req("https://nas/webapi/AudioStation/stream.cgi?api=SYNO.AudioStation.Stream&method=stream")))
        assertTrue(PlaybackPriority.isPlaybackOrAuth(req("https://nas/webapi/auth.cgi?api=SYNO.API.Auth&method=login")))
        assertFalse(PlaybackPriority.isPlaybackOrAuth(req("https://nas/webapi/AudioStation/cover.cgi?api=SYNO.AudioStation.Cover")))
    }

    @Test
    fun `Subsonic, le flux et le ping passent, pochettes et listes attendent`() {
        assertTrue(PlaybackPriority.isPlaybackOrAuth(req("https://musique.fr/rest/stream?id=1&u=a&t=b&s=c")))
        assertTrue(PlaybackPriority.isPlaybackOrAuth(req("https://musique.fr/rest/stream.view?id=1")))
        assertTrue(PlaybackPriority.isPlaybackOrAuth(req("https://musique.fr/rest/ping?u=a")))
        assertFalse(PlaybackPriority.isPlaybackOrAuth(req("https://musique.fr/rest/getCoverArt?id=al-1")))
        assertFalse(PlaybackPriority.isPlaybackOrAuth(req("https://musique.fr/rest/getAlbumList2?type=newest")))
        assertFalse(PlaybackPriority.isPlaybackOrAuth(req("https://musique.fr/rest/download?id=1"))) // téléchargement : du fond
        assertFalse(PlaybackPriority.isPlaybackOrAuth(req("https://musique.fr/autre/stream"))) // hors de l'API Subsonic
    }
}
