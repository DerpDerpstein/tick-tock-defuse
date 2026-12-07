package com.ticktockpasscode

import com.ticktockpasscode.model.FuzzyMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyMatcherTest {

    @Test
    fun normalizeStripsPunctuationCaseAndLeadingArticles() {
        assertEquals("eiffel tower", FuzzyMatcher.normalize("The Eiffel Tower!"))
        assertEquals("apple pie", FuzzyMatcher.normalize("An Apple Pie..."))
        assertEquals("piece of cake", FuzzyMatcher.normalize("a piece of cake"))
        assertEquals("peanut butter", FuzzyMatcher.normalize("  PEANUT, BUTTER? "))
    }

    @Test
    fun levenshteinWithinTwoMatches() {
        assertTrue(FuzzyMatcher.isMatch("CHOCOLATE CHIP COOKIE", "chocolate chip cookies"))
        assertTrue(FuzzyMatcher.isMatch("STATUE OF LIBERTY", "The Statue of Libery"))
        assertTrue(FuzzyMatcher.isMatch("PEANUT BUTTER", "penut buter"))
    }

    @Test
    fun wrongAndEmptyGuessesDoNotMatch() {
        assertFalse(FuzzyMatcher.isMatch("PEANUT BUTTER", ""))
        assertFalse(FuzzyMatcher.isMatch("PEANUT BUTTER", "   "))
        assertFalse(FuzzyMatcher.isMatch("PEANUT BUTTER", "grilled cheese"))
        assertFalse(FuzzyMatcher.isMatch("APPLE PIE", "banana split"))
    }
}
