package io.github.inobody92.sillon.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceIdMigrationTest {

    // Chiffrement factice et réversible : le vrai passe par le Keystore Android, absent des tests JVM.
    private val encrypt = { plain: String -> "enc:$plain" }
    private val decrypt = { enc: String -> enc.removePrefix("enc:").also { require(enc.startsWith("enc:")) } }

    @Test
    fun `l'ancien device en clair est chiffré puis effacé`() {
        val prefs = FakePrefs(mutableMapOf("device_id" to "did-123"))

        assertEquals("did-123", loadDeviceId(prefs, encrypt, decrypt))
        assertEquals("enc:did-123", prefs.values["device_id_enc"])
        assertFalse(prefs.values.containsKey("device_id"))

        // Lecture suivante : la valeur chiffrée suffit.
        assertEquals("did-123", loadDeviceId(prefs, encrypt, decrypt))
    }

    @Test
    fun `la valeur chiffrée passe avant une ancienne valeur en clair`() {
        val prefs = FakePrefs(mutableMapOf("device_id_enc" to "enc:nouveau", "device_id" to "ancien"))
        assertEquals("nouveau", loadDeviceId(prefs, encrypt, decrypt))
    }

    @Test
    fun `aucun device enregistré`() {
        assertNull(loadDeviceId(FakePrefs(mutableMapOf()), encrypt, decrypt))
    }

    @Test
    fun `une valeur chiffrée illisible donne null`() {
        // Clé du Keystore perdue (restauration, réinitialisation) : on redemandera un code, sans planter.
        val prefs = FakePrefs(mutableMapOf("device_id_enc" to "illisible"))
        assertNull(loadDeviceId(prefs, encrypt, decrypt))
    }
}

/** [SharedPreferences] en mémoire, limité aux chaînes. */
private class FakePrefs(val values: MutableMap<String, Any?>) : SharedPreferences {
    override fun getString(key: String?, defValue: String?): String? = values[key] as String? ?: defValue
    override fun contains(key: String?): Boolean = values.containsKey(key)
    override fun getAll(): MutableMap<String, *> = values
    override fun edit(): SharedPreferences.Editor = Editor()

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = throw NotImplementedError()
    override fun getInt(key: String?, defValue: Int): Int = throw NotImplementedError()
    override fun getLong(key: String?, defValue: Long): Long = throw NotImplementedError()
    override fun getFloat(key: String?, defValue: Float): Float = throw NotImplementedError()
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = throw NotImplementedError()
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val puts = mutableMapOf<String, Any?>()
        private val removes = mutableSetOf<String>()

        override fun putString(key: String, value: String?) = apply { puts[key] = value }
        override fun remove(key: String) = apply { removes += key }
        override fun apply() {
            removes.forEach(values::remove)
            values.putAll(puts)
        }
        override fun commit(): Boolean = true.also { apply() }

        override fun putStringSet(key: String?, values: MutableSet<String>?) = throw NotImplementedError()
        override fun putInt(key: String?, value: Int) = throw NotImplementedError()
        override fun putLong(key: String?, value: Long) = throw NotImplementedError()
        override fun putFloat(key: String?, value: Float) = throw NotImplementedError()
        override fun putBoolean(key: String?, value: Boolean) = throw NotImplementedError()
        override fun clear() = throw NotImplementedError()
    }
}
