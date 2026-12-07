package org.iosclone.keyboard

import org.iosclone.keyboard.dictation.DictationCommandProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationCommandProcessorTest {
    private val p = DictationCommandProcessor()

    @Test fun punctuationAttachesAndCapitalizes() {
        val out = p.process("hello comma how are you question mark", "")
        assertEquals("Hello, how are you?", out.text)
    }

    @Test fun allPunctuationCommands() {
        val out = p.process("price dollar sign five open parenthesis note close parenthesis colon a semicolon b hashtag fun exclamation point", "x")
        assertEquals(" price \$five (note): a; b #fun!", out.text)
    }

    @Test fun quotes() {
        assertText(" she said \"hi\"", p.process("she said quote hi end quote", "ok"))
    }

    @Test fun periodStartsNewSentence() {
        assertEquals("One. Two", p.process("one period two", "").text)
    }

    @Test fun newLineAndParagraph() {
        assertEquals("A\nB\n\nC", p.process("a new line b new paragraph c", "").text)
    }

    @Test fun capAndCapsOnOff() {
        assertEquals(" New York and Long Beach city", p.process("cap new cap york and caps on long beach caps off city", "in").text)
    }

    @Test fun allCaps() {
        assertEquals(" NASA rocks", p.process("all caps nasa rocks", "the").text)
        assertEquals(" BIG LOUD quiet", p.process("all caps on big loud all caps off quiet", "so").text)
    }

    @Test fun noCaps() {
        assertText("iphone ipad Next", p.process("no caps on iPhone iPad no caps off Next", "x "))
    }

    @Test fun noSpace() {
        assertText(" foobar baz", p.process("foo no space bar baz", "a"))
        assertText(" helloworldagain now", DictationCommandProcessor().process("hello no space on world again no space off now", "a"))
    }

    @Test fun stopDictation() {
        val out = p.process("thanks stop dictation more words", "")
        assertEquals("Thanks", out.text)
        assertTrue(out.stop)
    }

    @Test fun continuesWithSpaceAfterExistingText() {
        assertEquals(" world", p.process("world", "Hello").text)
        assertEquals("world", p.process("world", "Hello ").text)
    }

    @Test fun noAutoCapitalizeWhenDisabled() {
        assertEquals("hello", p.process("hello", "", autoCapitalize = false).text)
    }

    @Test fun sentenceStartDetection() {
        assertTrue(DictationCommandProcessor.sentenceStart(""))
        assertTrue(DictationCommandProcessor.sentenceStart("Done. "))
        assertTrue(DictationCommandProcessor.sentenceStart("Line\n"))
        assertTrue(!DictationCommandProcessor.sentenceStart("word "))
    }

    @Test fun germanCommands() {
        val p = DictationCommandProcessor()
        assertEquals("Hallo, wie geht es dir?", p.process("hallo komma wie geht es dir fragezeichen", "").text)
        assertEquals(" Er sagte „ja“.", p.process("er sagte anführungszeichen ja anführungszeichen zu punkt", "Gut.").text)
        assertEquals("\n\nNeu", p.process("neuer absatz neu", "Text").text.let { it })
        assertEquals("Ende", p.process("ende diktat beenden", "").text)
        assertTrue(p.process("diktat beenden", "").stop)
    }
}

private fun assertText(expected: String, out: DictationCommandProcessor.Output) = assertEquals(expected, out.text)
