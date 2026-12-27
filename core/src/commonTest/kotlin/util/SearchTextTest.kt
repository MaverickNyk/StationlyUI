package com.stationly.core.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchTextTest {
    @Test
    fun punctuationAndCaseAreIgnored() {
        assertEquals("st pauls", SearchText.of("St. Paul's"))
        assertEquals("earls court", SearchText.of("Earl\u2019s  Court"))
        assertEquals("elephant and castle", SearchText.of("Elephant & Castle"))
        assertEquals("shepherds bush central", SearchText.of("Shepherd's Bush (Central)"))
        assertEquals("cafe", SearchText.of("Café"))
    }

    @Test
    fun namesOnTheMapAreFoundWithoutTheirPunctuation() {
        assertTrue(SearchText.matches("St. James's Park", "st jamess"))
        assertTrue(SearchText.matches("St. James's Park", "St. James's"))
        assertTrue(SearchText.matches("Earl's Court", "earls"))
        assertTrue(SearchText.matches("Elephant & Castle", "elephant and"))
        assertTrue(SearchText.matches("Richmond", "Rich"))
        assertFalse(SearchText.matches("Richmond", "'"), "only punctuation finds nothing")
        assertFalse(SearchText.matches("Richmond", ""))
        assertFalse(SearchText.matches("Kew Gardens", "rich"))
    }
}
