package org.iosclone.keyboard.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.iosclone.keyboard.dictionary.AutocorrectResult
import org.iosclone.keyboard.dictionary.DictionaryEngine
import org.iosclone.keyboard.dictionary.SymSpellLexicon
import org.iosclone.keyboard.layout.LanguageLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Autocorrect and next-word prediction with the real bundled dictionaries. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PredictionEngineTest {

    private fun engine(lang: LanguageLayout = LanguageLayout.QWERTY): DictionaryEngine {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val e = DictionaryEngine(ctx)
        e.setLanguage(lang)
        val deadline = System.currentTimeMillis() + 30_000
        while (!e.isReady && System.currentTimeMillis() < deadline) Thread.sleep(50)
        assertTrue("dictionary loaded", e.isReady)
        return e
    }

    private val keys by lazy {
        org.iosclone.keyboard.layout.KeyboardLayoutFactory.createLayout(LanguageLayout.QWERTY, org.iosclone.keyboard.layout.KeyboardMode.LOWERCASE)
            .apply { measure(1179f, 900f, 3f, 60f) }.keyMatrix
    }

    /** What autocorrect does on space, with taps on the centres of the typed keys (as on the keyboard). */
    private fun DictionaryEngine.correct(word: String, prev: List<String> = emptyList()): String? {
        val touches = word.map { c -> keys[c.lowercaseChar()]?.let { org.iosclone.keyboard.dictionary.TouchPoint(c, it.x, it.y) } }
        val tp = if (touches.all { it != null }) touches.filterNotNull() else null
        return getSuggestions(word, prev, true, tp, if (tp != null) keys else null).let { if (it.isAutocorrectCandidate) it.centerCandidate else null }
    }

    private fun AutocorrectResult.slots() = listOf(leftCandidate, centerCandidate, rightCandidate)

    @Test fun fixesCommonTypos() {
        val e = engine()
        val cases = mapOf(
            "helo" to "hello", "teh" to "the", "recieve" to "receive", "becuase" to "because",
            "definately" to "definitely", "wierd" to "weird", "tommorow" to "tomorrow", "freind" to "friend",
            "goverment" to "government", "thsi" to "this", "beautifull" to "beautiful", "probaly" to "probably",
            "realy" to "really", "seperate" to "separate", "untill" to "until", "wich" to "which",
            "knwo" to "know", "abotu" to "about", "pepole" to "people", "tahnks" to "thanks"
        )
        val wrong = cases.filter { (typo, fix) -> e.correct(typo) != fix }.map { (t, f) -> "$t→${e.correct(t)} (want $f)" }
        assertTrue("wrong: $wrong", wrong.isEmpty())
    }

    @Test fun keepsRealWordsAndCase() {
        val e = engine()
        for (w in listOf("the", "their", "there", "kids", "hello", "form", "from", "lead", "quiet", "quite", "android"))
            // A brand may only gain its capitals (android → Android, like iOS), never become another word.
            assertTrue("must not touch $w", e.correct(w).let { it == null || it.equals(w, ignoreCase = true) })
        assertEquals("Android", e.correct("android"))
        assertEquals("Hello", e.correct("Helo"))
        assertEquals("HELLO", e.correct("HELO").let { it ?: "HELLO" }) // acronym-style input may stay
    }

    @Test fun knowsModernAndGenZWords() {
        val e = engine()
        for (w in listOf("ok", "lol", "omg", "tbh", "ngl", "rizz", "slay", "bussin", "lowkey", "delulu", "situationship",
            "yeet", "goated", "sus", "iykyk", "tiktok", "chatgpt", "selfie", "emoji", "gonna", "wanna", "brainrot", "aura"))
            assertTrue("must keep $w", e.correct(w).let { it == null || it.equals(w, ignoreCase = true) })
        assertEquals("TikTok", e.correct("tiktok"))
        assertTrue(e.isKnownWord("situationship"))
        assertEquals("rizz", e.correct("rizzz"))
        assertTrue(e.getSuggestions("lowk").slots().contains("lowkey"))
    }

    @Test fun bigDictionary() {
        val e = engine()
        // rare-but-real words from the AOSP list must not be "corrected"
        for (w in listOf("quixotic", "zeitgeist", "photosynthesis", "cappuccino", "smartwatch", "kombucha"))
            assertTrue("knows $w", e.isKnownWord(w))
    }

    @Test fun contractionsAndI() {
        val e = engine()
        assertEquals("don't", e.correct("dont"))
        assertEquals("I'm", e.correct("im"))
        assertEquals("I", e.correct("i"))
        assertEquals("can't", e.correct("cant"))
    }

    @Test fun nextWordPredictions() {
        val e = engine()
        assertTrue(e.getSuggestions("", listOf("thank")).slots().contains("you"))
        assertTrue(e.getSuggestions("", listOf("how")).slots().any { it in listOf("to", "are", "do", "much", "about") })
        val afterI = e.getSuggestions("", listOf("i")).slots()
        assertTrue(afterI.toString(), afterI.any { it in listOf("have", "am", "was", "think") })
        assertEquals("most likely word sits in the middle", "you", e.getSuggestions("", listOf("thank")).centerCandidate)
        val start = e.getSuggestions("", emptyList()).slots()
        assertTrue("sentence start $start", "I" in start && start.all { it.isEmpty() || it[0].isUpperCase() })
        // Two words of context: "let me" → "know", "thank you" → "for" / "so".
        assertEquals("know", e.getSuggestions("", listOf("let", "me")).centerCandidate)
        assertTrue(e.getSuggestions("", listOf("thank", "you")).slots().any { it in listOf("for", "so", "very") })
        // Nothing offensive or misspelled is ever predicted.
        for (ctx in listOf(listOf("the", "movie"), listOf("i"), listOf("you", "are"), listOf("my")))
            assertTrue(e.getSuggestions("", ctx).slots().none { it in listOf("porn", "dont", "im", "fuck", "shit") })
    }

    @Test fun completionsWhileTyping() {
        val e = engine()
        val r = e.getSuggestions("beau")
        assertFalse(r.isAutocorrectCandidate)
        assertTrue(r.slots().toString(), r.slots().any { it.startsWith("beaut") })
        assertEquals("beau", r.leftCandidate)
    }

    @Test fun contextBreaksTies() {
        val e = engine()
        // "thw" is one edit from both "the" and "thy"/"thaw"; "the" must win after "of".
        assertEquals("the", e.correct("thw", listOf("of")))
    }

    @Test fun learnsNewWords() {
        val e = engine()
        assertTrue(e.correct("zorblax") == null || e.correct("zorblax") != "zorblax")
        // Like iOS: typed once or twice it's still a candidate for correction; the third time it's learned.
        e.onWordCommitted("zorblax"); e.onWordCommitted("zorblax")
        assertTrue(!e.isKnownWord("zorblax"))
        e.onWordCommitted("zorblax")
        assertTrue(e.isKnownWord("zorblax"))
        assertEquals(null, e.correct("zorblax"))
        assertTrue(e.getFuzzySuggestions("zorblx").contains("zorblax"))
    }

    @Test fun otherLanguagesLoad() {
        val es = engine(LanguageLayout.SPANISH)
        assertEquals("gracias", es.correct("grascias"))
        val fr = engine(LanguageLayout.AZERTY)
        assertEquals("bonjour", fr.correct("bonjoru"))
        val de = engine(LanguageLayout.QWERTZ)
        assertTrue(de.isKnownWord("danke"))
    }

    @Test fun fastEnoughForEveryKeystroke() {
        val e = engine()
        val words = listOf("helo", "wrold", "keybaord", "beautifull", "th", "goverment", "x", "programing")
        repeat(3) { words.forEach { e.getSuggestions(it, listOf("the")) } } // warm up
        val t0 = System.nanoTime()
        repeat(20) { words.forEach { e.getSuggestions(it, listOf("the")) } }
        val avgMs = (System.nanoTime() - t0) / 1e6 / (20 * words.size)
        assertTrue("avg $avgMs ms", avgMs < 8.0)
    }

    @Test fun damerauDistance() {
        assertEquals(1, SymSpellLexicon.damerauOsa("teh", "the", 2))
        assertEquals(2, SymSpellLexicon.damerauOsa("hllo", "hello!", 2))
        assertEquals(-1, SymSpellLexicon.damerauOsa("abc", "xyzw", 2))
        val lex = SymSpellLexicon.fromWords(listOf("hello", "help", "world"), listOf(100L, 80L, 50L))
        assertEquals("hello", lex.lookup("helo").first().term)
        assertEquals(listOf("hello", "help"), lex.completions("hel", 3).map { it.term })
    }

    @Test fun germanNounsGetTheirCapital() {
        val de = engine(LanguageLayout.QWERTZ)
        // "-ung", "-heit", "-keit" … are always nouns: completions and the fix on space are capitalised.
        assertEquals("Zeitung", de.preferredFormForTest("zeitung"))
        assertEquals("Gesundheit", de.preferredFormForTest("gesundheit"))
        assertEquals("machen", de.preferredFormForTest("machen"))
        val r = de.getSuggestions("zeitung", listOf("die"), autocorrectEnabled = true)
        assertTrue(r.isAutocorrectCandidate)
        assertEquals("Zeitung", r.centerCandidate)
        // Words the user writes with a capital inside sentences are learned.
        repeat(3) { de.onWordCommitted("Haus", previousWords = listOf("das")) }
        assertEquals("Haus", de.preferredFormForTest("haus"))
        assertEquals("Haus", de.getSuggestions("haus", listOf("das"), autocorrectEnabled = true).centerCandidate)
        de.forgetEverythingLearned()
    }

    @Test fun ownPhrasesArePerKeyboard() {
        val de = engine(LanguageLayout.QWERTZ)
        de.resetPersonalForTest()
        repeat(6) { de.onWordCommitted("baustelle", previousWords = listOf("zur")) }
        val slots = de.getSuggestions("", listOf("zur")).slots()
        assertTrue("learned phrase predicted: $slots", "Baustelle" in slots || "baustelle" in slots)
        de.forgetEverythingLearned()
    }

    @Test fun nextWordBarIsNeverEmptyMidSentence() {
        val e = engine()
        val slots = e.getSuggestions("", listOf("xqzvbnmw")).slots().filter { it.isNotEmpty() }
        assertTrue("three predictions: $slots", slots.size >= 2)
    }

    @Test fun englishSentenceOnGermanKeyboard_predictsEnglish() {
        val de = engine(LanguageLayout.QWERTZ)
        de.setSecondaryLanguages(listOf(LanguageLayout.QWERTY))
        var t = System.currentTimeMillis() + 15_000
        while (LanguageLayout.QWERTY !in de.secondaryLanguagesForTest() && System.currentTimeMillis() < t) Thread.sleep(50)
        // "you", "like" are in the German word list too, but far more common in English.
        val words = listOf("i", "would", "like", "to")
        assertEquals(LanguageLayout.QWERTY, de.sentenceLanguageForTest(words))
        assertEquals(null, de.sentenceLanguageForTest(listOf("ich", "bin", "heute", "nicht")))
        t = System.currentTimeMillis() + 30_000
        while (!de.sentenceDataReadyForTest(LanguageLayout.QWERTY) && System.currentTimeMillis() < t) Thread.sleep(50)
        val r = de.getSuggestions("", words)
        val shown = r.slots() + r.extraCandidates
        assertTrue("English next words: $shown", shown.any { it in listOf("go", "see", "have", "be", "know", "learn", "do", "get") })
    }

    @Test fun moreWordsForAWiderBar() {
        val e = engine()
        assertTrue(e.getSuggestions("", listOf("i", "would", "like", "to")).extraCandidates.size == 2)
        assertTrue(e.getSuggestions("th", listOf("i", "think")).extraCandidates.isNotEmpty())
    }

    @Test fun wordInTheMiddleOfATextGetsAlternatives() {
        val e = engine()
        // A typo: its fixes.
        assertTrue(e.alternativesInContext("hause", listOf("i", "like", "this"), "very").take(3).contains("house"))
        // A real word that doesn't fit the sentence: the one that does comes first-ish.
        assertTrue(e.alternativesInContext("by", listOf("i", "want", "to"), "a").take(3).contains("buy"))
        // Never the word itself.
        assertFalse(e.alternativesInContext("house", listOf("my"), "is").contains("house"))
    }

    @Test fun unfinishedWordIsCompletedFirst() {
        val de = engine(LanguageLayout.QWERTZ)
        val r = de.getSuggestions("verk", listOf("der"))
        assertTrue("completion in the middle: ${r.slots()}", r.centerCandidate.lowercase().startsWith("verk") && r.centerCandidate.length > 4)
        val en = engine()
        val t = en.getSuggestions("tomor", listOf("see", "you"))
        assertEquals("tomorrow", t.centerCandidate.lowercase())
    }
}
