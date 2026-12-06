package org.iosclone.keyboard.translate

import android.content.Context
import java.util.Locale

/**
 * Translate with better grammar.
 *
 *  1. On-device (ML Kit) first, for an instant result. Its model is trained on written,
 *     punctuated sentences, so the text typed on a phone ("ich bin heute müde") is tidied
 *     before it goes in: sentence starts get their capital, German nouns their capital,
 *     and a missing full stop is added (and taken off the result again).
 *  2. When an AI service is set up (Settings › AI Service) and "Better Translation with AI"
 *     is on, the text is translated again by that model once typing pauses; its
 *     grammar (word order, gender, cases, agreement, formality) is much better.
 */
class SmartTranslator(
    private val context: Context,
    private val onDevice: KeyboardTranslator = MlKitTranslator()
) : KeyboardTranslator {

    /** How a lower-case German word is normally written ("haus" → "Haus"); from the keyboard's dictionary. */
    var germanCasing: ((String) -> String)? = null

    override suspend fun prepare(from: String, to: String) {
        try {
            onDevice.prepare(from, to)
        } catch (e: Exception) {
            // Can't download the on-device pack (offline / unsupported) but AI can translate: go on.
            if (e is kotlinx.coroutines.CancellationException || !aiUsable()) throw e
        }
    }

    override suspend fun translate(text: String, from: String, to: String): String {
        if (text.isBlank() || from == to) return text
        val (prepared, addedStop) = TranslatePrep.prepare(text, from, germanCasing)
        return try {
            TranslatePrep.finish(onDevice.translate(prepared, from, to), addedStop)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            refine(text, from, to) ?: throw e
        }
    }

    override suspend fun refine(text: String, from: String, to: String): String? {
        if (text.isBlank() || from == to || !aiUsable()) return null
        val prefs = org.iosclone.keyboard.settings.KeyboardPreferences(context)
        val client = org.iosclone.keyboard.writingtools.GeminiWritingToolsClient(context)
        val langs = englishName(from) + "|" + englishName(to)
        val task = org.iosclone.keyboard.writingtools.WritingToolsTask.TRANSLATE
        val r = if (prefs.aiProvider == "custom") client.executeCustom(prefs.customAiBaseUrl, prefs.customAiKey, prefs.customAiModel, task, text, langs)
            else client.executeTask(prefs.geminiApiKey, prefs.geminiModel, task, text, langs)
        return r.getOrNull()?.trim()?.removeSurrounding("\"")?.takeIf { it.isNotBlank() }
    }

    private fun aiUsable(): Boolean {
        val prefs = org.iosclone.keyboard.settings.KeyboardPreferences(context)
        return prefs.aiTranslate && prefs.aiConfigured
    }

    override fun close() = onDevice.close()

    companion object {
        fun englishName(code: String): String =
            Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
    }
}

/** Tidies phone-typed text for the on-device model, and undoes the added full stop. */
object TranslatePrep {
    private val WORD = Regex("""\p{L}+""")
    private val ENDS = ".!?…。！？।:;\"'”’)»"

    /** The text to translate, and whether a full stop was added at the end. */
    fun prepare(text: String, from: String, germanCasing: ((String) -> String)?): Pair<String, Boolean> {
        var t = text
        if (from == "de" && germanCasing != null) t = WORD.replace(t) { m ->
            val w = m.value
            if (w == w.lowercase()) germanCasing(w) else w
        }
        // Capital at the start of each sentence (only where the script has capitals).
        val sb = StringBuilder(t)
        var start = true
        for (i in sb.indices) {
            val c = sb[i]
            when {
                c.isLetter() -> { if (start && c.isLowerCase()) sb.setCharAt(i, c.titlecaseChar()); start = false }
                c.isDigit() -> start = false
                c == '.' || c == '!' || c == '?' || c == '\n' -> start = true
            }
        }
        t = sb.toString()
        // A full stop at the end of an unfinished sentence (several words, ends in a letter).
        val trimmed = t.trimEnd()
        val add = trimmed.isNotEmpty() && trimmed.last().isLetterOrDigit() && trimmed.last() !in ENDS &&
            WORD.findAll(trimmed.substringAfterLast('\n')).count() >= 2
        return (if (add) trimmed + "." + t.substring(trimmed.length) else t) to add
    }

    fun finish(out: String, addedStop: Boolean): String {
        if (!addedStop) return out
        val trimmed = out.trimEnd()
        val end = trimmed.lastOrNull() ?: return out
        return if (end == '.' || end == '。' || end == '।') trimmed.dropLast(1) + out.substring(trimmed.length) else out
    }
}
