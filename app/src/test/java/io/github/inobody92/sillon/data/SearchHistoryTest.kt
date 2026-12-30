package io.github.inobody92.sillon.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {
    @Test fun newestFirst() {
        assertEquals(listOf("cabrel", "brassens"), SearchHistory.push(listOf("brassens"), "cabrel"))
    }

    @Test fun repeatedSearchMovesToFrontWithoutDuplicate() {
        assertEquals(listOf("Brassens", "cabrel"), SearchHistory.push(listOf("cabrel", "brassens"), "  Brassens "))
    }

    @Test fun capsAtFive() {
        var list = emptyList<String>()
        for (q in listOf("un", "deux", "trois", "quatre", "cinq", "six", "sept")) list = SearchHistory.push(list, q)
        assertEquals(listOf("sept", "six", "cinq", "quatre", "trois"), list)
    }

    @Test fun ignoresBlankAndTooShortQueries() {
        val list = listOf("abba")
        assertEquals(list, SearchHistory.push(list, ""))
        assertEquals(list, SearchHistory.push(list, "   "))
        assertEquals(list, SearchHistory.push(list, "a"))
    }

    @Test fun collapsesInnerWhitespace() {
        assertEquals(listOf("les sillons"), SearchHistory.push(emptyList(), "les   sillons"))
    }

    @Test fun roundTripThroughStorage() {
        val list = listOf("daft punk", "mylène", "ac/dc")
        assertEquals(list, SearchHistory.decode(SearchHistory.encode(list)))
    }

    @Test fun decodeToleratesGarbage() {
        assertEquals(emptyList<String>(), SearchHistory.decode(null))
        assertEquals(listOf("a b", "c d"), SearchHistory.decode("\n a b \n\nA B\nc d\n"))
    }
}
