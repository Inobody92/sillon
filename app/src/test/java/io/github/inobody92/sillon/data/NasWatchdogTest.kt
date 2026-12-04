package io.github.inobody92.sillon.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class NasWatchdogTest {

    @Test
    fun `une sonde isolee en echec ne suffit pas, deux de suite font partir`() {
        val dog = NasWatchdog()
        assertFalse(dog.onlineProbe(false))
        assertTrue(dog.onlineProbe(false))
    }

    @Test
    fun `une reussite entre deux echecs remet le compte a zero`() {
        val dog = NasWatchdog()
        assertFalse(dog.onlineProbe(false))
        assertFalse(dog.onlineProbe(true))
        assertFalse(dog.onlineProbe(false))
        assertTrue(dog.onlineProbe(false))
    }

    @Test
    fun `retour en ligne apres deux reussites de suite seulement`() {
        val dog = NasWatchdog()
        assertFalse(dog.offlineProbe(true))
        assertFalse(dog.offlineProbe(false)) // réseau instable : on recommence
        assertFalse(dog.offlineProbe(true))
        assertTrue(dog.offlineProbe(true))
    }

    private fun client(server: MockWebServer) = SynoClient(Credentials(server.url("/").toString().trimEnd('/'), "u", "p", false))

    @Test
    fun `NAS joignable, meme avec une erreur HTTP`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(500))
            val c = client(server)
            assertTrue(c.reachable(2_000))
            assertTrue(c.reachable(2_000))
        }
    }

    @Test
    fun `NAS trop lent ou eteint, injoignable`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{}").setHeadersDelay(2, TimeUnit.SECONDS))
            val c = client(server)
            assertFalse(c.reachable(300))
        }
        val dead = MockWebServer().apply { start() }
        val c = client(dead)
        dead.shutdown()
        assertFalse(c.reachable(1_000))
    }
}
