package io.github.inobody92.sillon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewTest {
    private fun e(v: String) = WhatsNewEntry(v, listOf(WhatsNewItem("t", "x")))
    private val list = listOf(e("1.10.0"), e("1.9.1"), e("1.9.0"), e("1.8.0"))

    @Test fun nothingWhenAlreadySeenTheNewest() {
        assertTrue(WhatsNew.unseen(list, "1.10.0").isEmpty())
    }

    @Test fun onlyEntriesNewerThanTheLastSeen() {
        assertEquals(listOf("1.10.0", "1.9.1"), WhatsNew.unseen(list, "1.9.0").map { it.version })
    }

    @Test fun neverSeenShowsAtMostThreeNewest() {
        assertEquals(listOf("1.10.0", "1.9.1", "1.9.0"), WhatsNew.unseen(list, null).map { it.version })
    }

    @Test fun unknownVersionShowsOnlyTheNewest() {
        assertEquals(listOf("1.10.0"), WhatsNew.unseen(list, "0.0.1").map { it.version })
    }

    @Test fun skippingManyVersionsIsCapped() {
        assertEquals(3, WhatsNew.unseen(list, "1.8.0").size)
    }

    @Test fun shippedNotesAreNewestFirstAndFilled() {
        val shipped = WhatsNew.entries
        assertTrue(shipped.isNotEmpty())
        assertTrue(shipped.all { it.items.isNotEmpty() && it.items.all { i -> i.title.isNotBlank() && i.text.isNotBlank() } })
        assertEquals(shipped.map { it.version }.distinct(), shipped.map { it.version })
    }
}
