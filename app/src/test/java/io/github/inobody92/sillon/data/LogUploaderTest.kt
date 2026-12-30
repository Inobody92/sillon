package io.github.inobody92.sillon.data

import io.github.inobody92.sillon.data.LogUploader.Sig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogUploaderTest {

    @Test
    fun `tout part au premier envoi, plus rien quand rien n'a change`() {
        val files = mapOf("sillon.log" to Sig(100, 10), "sillon.1.log" to Sig(1_000_000, 5))
        assertEquals(setOf("sillon.log", "sillon.1.log"), LogUploader.pending(files, emptyMap()).toSet())
        assertTrue(LogUploader.pending(files, files).isEmpty())
    }

    @Test
    fun `seuls les fichiers changes repartent, taille ou date`() {
        val sent = mapOf("sillon.log" to Sig(100, 10), "sillon.1.log" to Sig(1_000_000, 5), "sillon.2.log" to Sig(7, 1))
        val now = mapOf("sillon.log" to Sig(250, 20), "sillon.1.log" to Sig(1_000_000, 5), "sillon.2.log" to Sig(7, 2))
        assertEquals(setOf("sillon.log", "sillon.2.log"), LogUploader.pending(now, sent).toSet())
    }

    @Test
    fun `le dossier du NAS ne garde que des caracteres sans risque`() {
        assertEquals("/home/.sillon/logs/Pixel_8_Pro", LogUploader.remoteDir("Pixel 8 Pro"))
        assertEquals("/home/.sillon/logs/SM-S918B", LogUploader.remoteDir("SM-S918B"))
        assertEquals("/home/.sillon/logs/a_b", LogUploader.remoteDir("../a/b/"))
        assertEquals("/home/.sillon/logs/telephone", LogUploader.remoteDir(null))
        assertEquals("/home/.sillon/logs/telephone", LogUploader.remoteDir("???"))
    }

    @Test
    fun `les signatures survivent a l'ecriture dans les preferences, une ligne abimee est ignoree`() {
        val sent = mapOf("sillon.log" to Sig(250, 20), "sillon.1.log" to Sig(9, 8))
        assertEquals(sent, LogUploader.decodeSent(LogUploader.encodeSent(sent)))
        assertEquals(mapOf("ok" to Sig(1, 2)), LogUploader.decodeSent("ok|1|2\nabime\nx|a|b\n"))
        assertTrue(LogUploader.decodeSent(null).isEmpty())
    }
}
