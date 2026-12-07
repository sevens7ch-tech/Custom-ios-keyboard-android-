package org.iosclone.keyboard.dictation

/**
 * Turns recognised speech into text the way iOS Dictation does: spoken punctuation
 * ("comma", "question mark", "open parenthesis"...), formatting commands ("cap",
 * "all caps on", "no space", "new paragraph"...) and "stop dictation".
 *
 * Pure Kotlin and stateful across utterances (caps / no-space modes carry over),
 * so it is fully unit-tested without a device.
 */
class DictationCommandProcessor {

    enum class Caps { NONE, CAP_NEXT, CAPS_ON, ALL_CAPS_NEXT, ALL_CAPS_ON, NO_CAPS_ON }

    data class Output(val text: String, val stop: Boolean = false)

    var caps: Caps = Caps.NONE
        private set
    private var noSpaceNext = false
    private var noSpaceOn = false
    private var capitalizeNext = false

    fun reset() {
        caps = Caps.NONE
        noSpaceNext = false
        noSpaceOn = false
        capitalizeNext = false
    }

    private sealed class Cmd {
        data class Punct(val s: String, val kind: Kind) : Cmd()
        data class Newline(val s: String) : Cmd()
        data class SetCaps(val c: Caps) : Cmd()
        object CapsOff : Cmd()
        object NoSpace : Cmd()
        object NoSpaceOn : Cmd()
        object NoSpaceOff : Cmd()
        object Stop : Cmd()
    }

    /** CLOSE attaches to the previous word, OPEN attaches to the next one, END also ends a sentence. */
    private enum class Kind { CLOSE, END, OPEN }

    private val phrases: Map<String, Cmd> = mapOf(
        "stop dictation" to Cmd.Stop,
        "period" to Cmd.Punct(".", Kind.END),
        "full stop" to Cmd.Punct(".", Kind.END),
        "comma" to Cmd.Punct(",", Kind.CLOSE),
        "exclamation point" to Cmd.Punct("!", Kind.END),
        "exclamation mark" to Cmd.Punct("!", Kind.END),
        "question mark" to Cmd.Punct("?", Kind.END),
        "dollar sign" to Cmd.Punct("$", Kind.OPEN),
        "open parenthesis" to Cmd.Punct("(", Kind.OPEN),
        "close parenthesis" to Cmd.Punct(")", Kind.CLOSE),
        "quote" to Cmd.Punct("\"", Kind.OPEN),
        "end quote" to Cmd.Punct("\"", Kind.CLOSE),
        "colon" to Cmd.Punct(":", Kind.CLOSE),
        "semicolon" to Cmd.Punct(";", Kind.CLOSE),
        "hashtag" to Cmd.Punct("#", Kind.OPEN),
        "new paragraph" to Cmd.Newline("\n\n"),
        "new line" to Cmd.Newline("\n"),
        "cap" to Cmd.SetCaps(Caps.CAP_NEXT),
        "caps on" to Cmd.SetCaps(Caps.CAPS_ON),
        "caps off" to Cmd.CapsOff,
        "all caps" to Cmd.SetCaps(Caps.ALL_CAPS_NEXT),
        "all caps on" to Cmd.SetCaps(Caps.ALL_CAPS_ON),
        "all caps off" to Cmd.CapsOff,
        "no caps on" to Cmd.SetCaps(Caps.NO_CAPS_ON),
        "no caps off" to Cmd.CapsOff,
        "no space" to Cmd.NoSpace,
        "no space on" to Cmd.NoSpaceOn,
        "no space off" to Cmd.NoSpaceOff,

        // Deutsch (wie iOS-Diktat auf Deutsch)
        "diktat beenden" to Cmd.Stop,
        "diktieren beenden" to Cmd.Stop,
        "diktat stoppen" to Cmd.Stop,
        "punkt" to Cmd.Punct(".", Kind.END),
        "komma" to Cmd.Punct(",", Kind.CLOSE),
        "ausrufezeichen" to Cmd.Punct("!", Kind.END),
        "fragezeichen" to Cmd.Punct("?", Kind.END),
        "doppelpunkt" to Cmd.Punct(":", Kind.CLOSE),
        "semikolon" to Cmd.Punct(";", Kind.CLOSE),
        "strichpunkt" to Cmd.Punct(";", Kind.CLOSE),
        "dollarzeichen" to Cmd.Punct("$", Kind.OPEN),
        "eurozeichen" to Cmd.Punct("€", Kind.CLOSE),
        "prozentzeichen" to Cmd.Punct("%", Kind.CLOSE),
        "klammer auf" to Cmd.Punct("(", Kind.OPEN),
        "klammer zu" to Cmd.Punct(")", Kind.CLOSE),
        "anführungszeichen" to Cmd.Punct("„", Kind.OPEN),
        "anführungszeichen auf" to Cmd.Punct("„", Kind.OPEN),
        "anführungszeichen unten" to Cmd.Punct("„", Kind.OPEN),
        "anführungszeichen zu" to Cmd.Punct("“", Kind.CLOSE),
        "anführungszeichen oben" to Cmd.Punct("“", Kind.CLOSE),
        "ende anführungszeichen" to Cmd.Punct("“", Kind.CLOSE),
        "abführungszeichen" to Cmd.Punct("“", Kind.CLOSE),
        "rautezeichen" to Cmd.Punct("#", Kind.OPEN),
        "neuer absatz" to Cmd.Newline("\n\n"),
        "neue zeile" to Cmd.Newline("\n"),
        "großschreibung" to Cmd.SetCaps(Caps.CAP_NEXT),
        "großschreibung an" to Cmd.SetCaps(Caps.CAPS_ON),
        "großschreibung aus" to Cmd.CapsOff,
        "alles groß" to Cmd.SetCaps(Caps.ALL_CAPS_NEXT),
        "alles groß an" to Cmd.SetCaps(Caps.ALL_CAPS_ON),
        "alles groß aus" to Cmd.CapsOff,
        "kleinschreibung an" to Cmd.SetCaps(Caps.NO_CAPS_ON),
        "kleinschreibung aus" to Cmd.CapsOff,
        "kein leerzeichen" to Cmd.NoSpace,
        "kein leerzeichen an" to Cmd.NoSpaceOn,
        "kein leerzeichen aus" to Cmd.NoSpaceOff
    )

    /**
     * @param raw what the recogniser heard
     * @param textBefore text already in the field before the cursor (for spacing / capitals)
     * @param autoCapitalize capitalise the first word of each sentence
     */
    fun process(raw: String, textBefore: String, autoCapitalize: Boolean = true): Output {
        val words = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val out = StringBuilder()
        if (autoCapitalize && sentenceStart(textBefore)) capitalizeNext = true

        fun prevChar(): Char? = if (out.isNotEmpty()) out.last() else textBefore.lastOrNull()

        var i = 0
        while (i < words.size) {
            var matched: Cmd? = null
            var len = 0
            for (n in 3 downTo 1) {
                if (i + n > words.size) continue
                val phrase = words.subList(i, i + n).joinToString(" ") { it.lowercase() }
                phrases[phrase]?.let { matched = it; len = n }
                if (matched != null) break
            }
            when (val cmd = matched) {
                null -> {
                    appendWord(out, words[i], prevChar())
                    i++
                    continue
                }
                is Cmd.Stop -> return Output(out.toString(), stop = true)
                is Cmd.Punct -> {
                    when (cmd.kind) {
                        Kind.CLOSE, Kind.END -> out.append(cmd.s)
                        Kind.OPEN -> {
                            val p = prevChar()
                            if (p != null && !p.isWhitespace() && !isOpening(p)) out.append(' ')
                            out.append(cmd.s)
                            noSpaceNext = true
                        }
                    }
                    if (cmd.kind == Kind.END && autoCapitalize) capitalizeNext = true
                }
                is Cmd.Newline -> {
                    out.append(cmd.s)
                    if (autoCapitalize) capitalizeNext = true
                }
                is Cmd.SetCaps -> caps = cmd.c
                is Cmd.CapsOff -> caps = Caps.NONE
                is Cmd.NoSpace -> noSpaceNext = true
                is Cmd.NoSpaceOn -> noSpaceOn = true
                is Cmd.NoSpaceOff -> noSpaceOn = false
            }
            i += len
        }
        return Output(out.toString())
    }

    private fun isOpening(c: Char) = c == '(' || c == '"' || c == '„' || c == '$' || c == '#' || c == '\n'

    private fun appendWord(out: StringBuilder, word: String, prev: Char?) {
        val attach = noSpaceNext || noSpaceOn || prev == null || prev.isWhitespace() || isOpening(prev)
        if (!attach) out.append(' ')
        noSpaceNext = false

        var w = when (caps) {
            Caps.CAP_NEXT -> { caps = Caps.NONE; w0(word) }
            Caps.CAPS_ON -> w0(word)
            Caps.ALL_CAPS_NEXT -> { caps = Caps.NONE; word.uppercase() }
            Caps.ALL_CAPS_ON -> word.uppercase()
            Caps.NO_CAPS_ON -> word.lowercase()
            Caps.NONE -> word
        }
        if (capitalizeNext) {
            if (caps != Caps.NO_CAPS_ON) w = w0(w)
            capitalizeNext = false
        }
        out.append(w)
        // Recognisers that punctuate themselves ("hello." ) still start new sentences.
        val last = w.lastOrNull()
        if (last == '.' || last == '!' || last == '?') capitalizeNext = true
    }

    private fun w0(s: String) = s.replaceFirstChar { it.uppercaseChar() }

    companion object {
        /** True at the start of the field, a line, or after . ! ? */
        fun sentenceStart(textBefore: String): Boolean {
            val t = textBefore.trimEnd(' ', '\t')
            if (t.isEmpty()) return true
            val c = t.last()
            return c == '.' || c == '!' || c == '?' || c == '\n'
        }
    }
}
