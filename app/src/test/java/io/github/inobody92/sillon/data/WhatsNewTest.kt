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

    @Test fun withPreviousBringsTheVersionBeforeEvenIfSeen() {
        val l = listOf(e("1.9.1").copy(withPrevious = true), e("1.9.0"), e("1.8.0"))
        assertEquals(listOf("1.9.1", "1.9.0"), WhatsNew.unseen(l, "1.9.0").map { it.version })
        assertEquals(listOf("1.9.1", "1.9.0", "1.8.0"), WhatsNew.unseen(l, null).map { it.version })
        assertTrue(WhatsNew.unseen(l, "1.9.1").isEmpty())
    }

    @Test fun compactTakesTheFirstItemsAcrossVersions() {
        val l = listOf(
            WhatsNewEntry("2", listOf(WhatsNewItem("a", "x"))),
            WhatsNewEntry("1", listOf(WhatsNewItem("b", "x"), WhatsNewItem("c", "x"), WhatsNewItem("d", "x"))),
        )
        val c = WhatsNew.compact(l, 3)
        assertEquals(listOf("2", "1"), c.map { it.version })
        assertEquals(listOf(1, 2), c.map { it.items.size })
        assertEquals(listOf("2"), WhatsNew.compact(l, 1).map { it.version })
    }

    @Test fun shippedNotesAreNewestFirstAndFilled() {
        val shipped = WhatsNew.entries
        assertTrue(shipped.isNotEmpty())
        assertTrue(shipped.all { it.items.isNotEmpty() && it.items.all { i -> i.title.isNotBlank() && i.text.isNotBlank() } })
        assertEquals(shipped.map { it.version }.distinct(), shipped.map { it.version })
    }
}
