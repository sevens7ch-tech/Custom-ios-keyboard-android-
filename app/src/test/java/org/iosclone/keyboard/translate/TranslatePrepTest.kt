package org.iosclone.keyboard.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslatePrepTest {
    private val nouns = mapOf("haus" to "Haus", "wetter" to "Wetter")
    private val casing: (String) -> String = { nouns[it] ?: it }

    @Test fun phoneTextIsTidiedForTheModel() {
        val (t, added) = TranslatePrep.prepare("das wetter ist schön heute", "de", casing)
        assertEquals("Das Wetter ist schön heute.", t)
        assertTrue(added)
    }

    @Test fun sentenceStartsAndExistingPunctuationAreKept() {
        val (t, added) = TranslatePrep.prepare("hi! how are you? fine", "en", null)
        assertEquals("Hi! How are you? Fine.", t)
        assertTrue(added)
        assertFalse(TranslatePrep.prepare("Done.", "en", null).second)
        assertFalse("one word: no stop", TranslatePrep.prepare("hallo", "de", casing).second)
    }

    @Test fun addedStopIsTakenOffTheResult() {
        assertEquals("The weather is nice today", TranslatePrep.finish("The weather is nice today.", true))
        assertEquals("Is it nice?", TranslatePrep.finish("Is it nice?", true))
        assertEquals("Kept.", TranslatePrep.finish("Kept.", false))
    }

    @Test fun onlyGermanGetsNounCapitals() {
        assertEquals("Haus und wetter.", TranslatePrep.prepare("haus und wetter", "en", casing).first)
        assertEquals("Mein Haus.", TranslatePrep.prepare("mein haus", "de", casing).first)
    }
}
