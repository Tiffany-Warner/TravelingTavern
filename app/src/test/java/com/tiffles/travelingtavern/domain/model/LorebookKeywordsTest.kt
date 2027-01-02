package com.tiffles.travelingtavern.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Expected values are what SillyTavern 1.19.1's own keyword field gives (spec Notes). */
class LorebookKeywordsTest {

    @Test
    fun `finished keywords are split at the commas, and the text after the last comma stays in the field`() {
        assertEquals(LorebookKeywords.Tokens(listOf("a", "b"), " c"), LorebookKeywords.takeFinished("a, b, c"))
        assertEquals(listOf("a", "b", "c"), LorebookKeywords.split("a, b, c"))
    }

    @Test
    fun `without a comma everything stays in the field`() {
        assertEquals(LorebookKeywords.Tokens(emptyList(), "fore"), LorebookKeywords.takeFinished("fore"))
    }

    @Test
    fun `empty keywords are skipped`() {
        assertEquals(listOf("wood", "forest"), LorebookKeywords.split("wood, forest , "))
        assertEquals(listOf("a", "b"), LorebookKeywords.split("a, , b"))
        assertEquals(emptyList<String>(), LorebookKeywords.split(" , ,"))
    }

    @Test
    fun `a doubled comma never leaves a keyword starting with a comma`() {
        // SillyTavern's paste path gives "a", ",b" here (it skips a character after each token).
        assertEquals(listOf("a", "b"), LorebookKeywords.split("a,,b"))
    }

    @Test
    fun `a comma inside a regex doesn't split it`() {
        assertEquals(listOf("/a,b/i", "c"), LorebookKeywords.split("/a,b/i, c"))
        assertEquals(listOf("x", "/a,b/i", "c"), LorebookKeywords.split("x, /a,b/i, c"))
        assertEquals(LorebookKeywords.Tokens(listOf("/a,b/i"), " c"), LorebookKeywords.takeFinished("/a,b/i, c"))
    }

    @Test
    fun `a regex still being typed isn't cut at its comma`() {
        assertEquals(LorebookKeywords.Tokens(emptyList(), "/a,b"), LorebookKeywords.takeFinished("/a,b"))
        assertEquals(listOf("/a,b, c"), LorebookKeywords.split("/a,b, c"))
    }

    @Test
    fun `a closed token that isn't a valid regex is split on its commas`() {
        assertEquals(listOf("/a", "b/x", "c"), LorebookKeywords.split("/a,b/x, c"))
        assertEquals(listOf("/[a", "b/", "c"), LorebookKeywords.split("/[a,b/, c"))
        assertEquals(listOf("/a", "b/ii", "c"), LorebookKeywords.split("/a,b/ii, c"))
        assertEquals(listOf("/a,b/gi", "c"), LorebookKeywords.split("/a,b/gi, c"))
    }

    @Test
    fun `a slash inside a word also holds commas, as on the desktop`() {
        assertEquals(listOf("and/or, b"), LorebookKeywords.split("and/or, b"))
    }

    @Test
    fun `an escaped slash doesn't open or close a regex`() {
        assertEquals(listOf("/a\\/b,c/", "d"), LorebookKeywords.split("/a\\/b,c/, d"))
    }

    @Test
    fun `a capitalised regex flag is lowercased`() {
        assertEquals(listOf("/abc/i", "x"), LorebookKeywords.split("/abc/I, x"))
        assertEquals(listOf("/a,b/gi"), LorebookKeywords.split("/a,b/GI"))
        assertEquals(LorebookKeywords.Tokens(listOf("/abc/i"), " x"), LorebookKeywords.takeFinished("/abc/I, x"))
    }

    @Test
    fun `a token that isn't a regex keeps its capitals`() {
        assertEquals(listOf("Old Bridge", "/Abc/X", "Y"), LorebookKeywords.split("Old Bridge, /Abc/X, Y"))
        assertEquals(listOf("/Path/To", "B"), LorebookKeywords.split("/Path/To, B"))
    }

    @Test
    fun `regex keywords are recognised like SillyTavern does`() {
        assertTrue(LorebookKeywords.isRegex("/a,b/i"))
        assertTrue(LorebookKeywords.isRegex("/the (old )?bridge/"))
        assertTrue(LorebookKeywords.isRegex("/a\\/b/"))
        assertFalse(LorebookKeywords.isRegex("/a/b/"))
        assertFalse(LorebookKeywords.isRegex("/a,b/x"))
        assertFalse(LorebookKeywords.isRegex("/a/ii"))
        assertFalse(LorebookKeywords.isRegex("/[a/"))
        assertFalse(LorebookKeywords.isRegex("//"))
        assertFalse(LorebookKeywords.isRegex("wood"))
    }

    @Test
    fun `merge skips empty keywords and duplicates, case ignored`() {
        assertEquals(
            listOf("Wood", "forest", "glade"),
            LorebookKeywords.merge(listOf("Wood", "forest"), listOf("wood", " ", "glade", "GLADE", "Forest"))
        )
    }

    @Test
    fun `merge trims what it adds`() {
        assertEquals(listOf("a", "b"), LorebookKeywords.merge(listOf("a"), listOf("  b ")))
    }

    @Test
    fun `join puts the keywords on one line, comma and space between`() {
        assertEquals("a, b, c", LorebookKeywords.join(listOf("a", "b", "c")))
        assertEquals("", LorebookKeywords.join(emptyList()))
    }

    @Test
    fun `split gives a joined list back`() {
        val lists = listOf(
            listOf("lantern", "night market", "old bridge"),
            listOf("tide", "/a,b/", "bells"),
            listOf("/the (old )?bridge/i", "/x, y/gi", "smugglers"),
            listOf("/a,b/i")
        )
        lists.forEach { assertEquals(it, LorebookKeywords.split(LorebookKeywords.join(it))) }
    }
}
