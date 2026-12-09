package com.letvtor

import com.letvtor.core.FuzzySearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzySearchTest {
    private val title = "L'amour est dans le pré"

    @Test
    fun `missing apostrophe and accents still match`() {
        assertTrue(FuzzySearch.score("lamour", title) > 0)
        assertTrue(FuzzySearch.score("lamour est dans le pre", title) > 0)
        assertTrue(FuzzySearch.score("amour pre", title) > 0)
    }

    @Test
    fun `small typos still match`() {
        assertTrue(FuzzySearch.score("capitl", "Capital") > 0)
        assertTrue(FuzzySearch.score("capitaine marlo", "Capitaine Marleau") > 0)
        assertTrue(FuzzySearch.score("top cheff", "Top chef") > 0)
    }

    @Test
    fun `unrelated titles do not match`() {
        assertEquals(0, FuzzySearch.score("lamour", "Capital"))
        assertEquals(0, FuzzySearch.score("ncis", "Top chef"))
    }

    @Test
    fun `closer matches rank higher`() {
        assertTrue(FuzzySearch.score("capital", "Capital") > FuzzySearch.score("capital", "Capitalisme américain"))
        assertTrue(FuzzySearch.score("capital", "Capitalisme américain") > FuzzySearch.score("capital", "Paris, capitale ferroviaire"))
    }
}
