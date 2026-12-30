package io.github.inobody92.sillon.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Identifiants que le serveur donne aux albums, artistes et titres (Subsonic) : portés par le modèle, jamais dans l'égalité. */
class ServerIdsTest {

    private val avecIds = Song("s1", "Titre", "Artiste", "Album", "Artiste", 1, 1, 100, "mp3", "Rock", 2020, albumId = "al-9", artistId = "ar-4")
    private val sansIds = avecIds.copy(albumId = "", artistId = "")

    @Test
    fun `un album se reconnait sans son identifiant serveur`() {
        val a = Album("Discovery", "Daft Punk", "Daft Punk", 2001, id = "al-1")
        val b = Album("Discovery", "Daft Punk", "Daft Punk", 2001)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertEquals(1, setOf(a, b).size)
        assertFalse(a == Album("Discovery", "Daft Punk", "Daft Punk", 2002, id = "al-1"))
    }

    @Test
    fun `un artiste se reconnait a son nom`() {
        assertEquals(Artist("Adele", id = "ar-1"), Artist("Adele"))
        assertFalse(Artist("Adele") == Artist("Adèle"))
    }

    @Test
    fun `json d un titre, les identifiants font l aller-retour`() {
        assertEquals(avecIds, songFromJson(avecIds.toJson()))
        assertEquals("al-9", songFromJson(avecIds.toJson()).albumId)
        assertEquals("ar-4", songFromJson(avecIds.toJson()).artistId)
    }

    @Test
    fun `json d un titre sans identifiant, rien n est ajoute et les anciens fichiers se relisent`() {
        val json = sansIds.toJson()
        assertFalse(json.has("albumId"))
        assertFalse(json.has("artistId"))
        val ancien = JSONObject(json.toString())
        assertEquals(sansIds, songFromJson(ancien))
        assertEquals("", songFromJson(ancien).albumId)
    }

    @Test
    fun `cache de titres, identifiants conserves et ancien format lu`() {
        assertEquals(listOf(avecIds), songsFromJson(songsToJson(listOf(avecIds))))
        // Ancien format : 11 colonnes, sans identifiants.
        val ancien = """[["s1","Titre","Artiste","Album","Artiste",1,1,100,"mp3","Rock",2020]]"""
        val lu = songsFromJson(ancien).single()
        assertEquals(sansIds, lu)
        assertTrue(lu.albumId.isEmpty() && lu.artistId.isEmpty())
    }
}
