package dev.rommcart.core

import dev.rommcart.core.util.TextUtils
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextUtilsTest {
    @Test
    fun normalizeStripsPunctuationAndAccents() {
        assertEquals("pokemon red", TextUtils.normalizeSearch("Pokémon: Red!"))
        assertEquals("legend of zelda", TextUtils.normalizeSearch("Legend of Zelda"))
    }

    @Test
    fun sortTitleDropsLeadingArticles() {
        assertEquals("legend of zelda", TextUtils.sortTitle("The Legend of Zelda"))
        assertEquals("witcher 3", TextUtils.sortTitle("A Witcher 3"))
    }

    @Test
    fun extractYearFindsFourDigitYear() {
        assertEquals(1998, TextUtils.extractYear("1998-11-21"))
        assertEquals(2004, TextUtils.extractYear("2004"))
        assertNull(TextUtils.extractYear(null))
        assertNull(TextUtils.extractYear("no date"))
    }
}
