package org.iosclone.keyboard.translate

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Translation used by the keyboard's Translate mode (swappable for tests). */
interface KeyboardTranslator {
    /** Makes sure both languages are on the phone (downloads them once if needed). */
    suspend fun prepare(from: String, to: String)
    suspend fun translate(text: String, from: String, to: String): String
    /** A better translation (AI), asked for once typing pauses; null = keep the first one. */
    suspend fun refine(text: String, from: String, to: String): String? = null
    fun close() {}
}

/** Languages offered in Translate (ML Kit's on-device set, most-used first). */
object TranslateLanguages {
    val codes = listOf(
        "en", "es", "fr", "de", "it", "pt", "nl", "pl", "sv", "no", "da", "fi", "tr", "ru", "uk", "ar", "hi", "bn",
        "ur", "zh", "ja", "ko", "th", "vi", "id", "ms", "tl", "el", "cs", "ro", "hu", "he", "fa", "sw"
    )

    /** The language's name in the app language ("Spanish", "espagnol", "スペイン語"…). */
    fun name(code: String): String {
        val app = org.iosclone.keyboard.i18n.I18n.current.let { if (it == "nb") "no" else it }
        val shown = Locale.forLanguageTag(code).getDisplayLanguage(Locale.forLanguageTag(app))
        return shown.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.forLanguageTag(app)) else it.toString() }
            .ifBlank { code.uppercase() }
    }

    /**
     * Where Translate starts: the app language when it's one Translate has, otherwise
     * (app in English) the language the keyboard is typing in.
     */
    fun startLanguage(appLanguage: String, keyboardLocale: String): String {
        val app = fromLocale(appLanguage)
        return if (app != "en" && app in codes) app else fromLocale(keyboardLocale).takeIf { it in codes } ?: "en"
    }

    /**
     * Where Translate starts (1.6.0). [sourcePref]: "auto" or a code. [targetPref]: a code,
     * "app" (follow the App Language) or null when never chosen. [globalLanguage]: the App
     * Language code when the user set one (null = following the phone).
     * With a global language: From = the language being typed, To = the global language
     * (and it follows when the App Language changes). Otherwise as before: From = app or
     * keyboard language, To = the saved choice (Spanish if none).
     */
    fun defaults(sourcePref: String, targetPref: String?, globalLanguage: String?, appUi: String, keyboardLocale: String): Pair<String, String> {
        val global = globalLanguage?.let { fromLocale(it) }?.takeIf { it in codes }
        val keyboard = fromLocale(keyboardLocale).takeIf { it in codes } ?: "en"
        val from = when {
            sourcePref != "auto" && sourcePref in codes -> sourcePref
            global != null -> keyboard
            else -> startLanguage(appUi, keyboardLocale)
        }
        var to = when {
            targetPref == null -> global ?: "es"
            targetPref == "app" -> global ?: fromLocale(appUi).takeIf { it != "en" && it in codes } ?: "es"
            else -> targetPref
        }
        if (to == from) to = if (from == "en") (global?.takeIf { it != "en" } ?: "es") else "en"
        return from to to
    }

    /** The keyboard's locale ("pt_BR", "nb_NO") → a Translate code ("pt", "no"). */
    fun fromLocale(locale: String): String = when (val c = locale.substringBefore('_').substringBefore('-').lowercase()) {
        "nb", "nn" -> "no"
        "fil" -> "tl"
        else -> c
    }
}

/**
 * Google ML Kit on-device translation (free; each language is a ~30 MB pack downloaded
 * once, after which translation works offline and nothing leaves the phone).
 */
class MlKitTranslator : KeyboardTranslator {
    private val clients = HashMap<String, com.google.mlkit.nl.translate.Translator>()

    private fun client(from: String, to: String): com.google.mlkit.nl.translate.Translator {
        val src = TranslateLanguage.fromLanguageTag(from) ?: throw IllegalArgumentException("${TranslateLanguages.name(from)} isn't supported")
        val dst = TranslateLanguage.fromLanguageTag(to) ?: throw IllegalArgumentException("${TranslateLanguages.name(to)} isn't supported")
        return synchronized(clients) {
            clients.getOrPut("$src>$dst") { Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build()) }
        }
    }

    override suspend fun prepare(from: String, to: String) {
        client(from, to).downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
    }

    override suspend fun translate(text: String, from: String, to: String): String {
        if (text.isBlank() || from == to) return text
        val c = client(from, to)
        // Long text goes sentence by sentence (the on-device model is tuned for short
        // input and can drop the end of a long paragraph); spacing and line breaks are kept.
        val out = StringBuilder()
        for ((piece, gap) in TranslateChunks.split(text)) {
            out.append(if (piece.isBlank()) piece else c.translate(piece).await()).append(gap)
        }
        return out.toString()
    }

    override fun close() = synchronized(clients) { clients.values.forEach { it.close() }; clients.clear() }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

/** Splits text for translation: pieces of whole sentences, each with the spacing that followed it. */
object TranslateChunks {
    const val MAX_CHARS = 400
    /** After . ! ? … (spaces), or any line break with the spaces around it. */
    private val GAP = Regex("""(?<=[.!?…])[ \t]+|[ \t]*\n\s*""")

    fun split(text: String): List<Pair<String, String>> {
        if (text.length <= MAX_CHARS && '\n' !in text) return listOf(text to "")
        // Sentences with the gap after each (the last one's gap is the text's own ending).
        val sentences = ArrayList<Pair<String, String>>()
        var start = 0
        for (m in GAP.findAll(text)) {
            sentences += text.substring(start, m.range.first) to m.value
            start = m.range.last + 1
        }
        sentences += text.substring(start) to ""
        // A sentence over the limit is cut at spaces.
        val pieces = ArrayList<Pair<String, String>>()
        for ((body, gap) in sentences) {
            var rest = body
            while (rest.length > MAX_CHARS) {
                val cut = rest.lastIndexOf(' ', MAX_CHARS).takeIf { it > 0 } ?: MAX_CHARS
                pieces += rest.substring(0, cut) to " "
                rest = rest.substring(cut).trimStart()
            }
            pieces += rest to gap
        }
        // Group sentences into chunks up to the limit; a line break always ends a chunk.
        val out = ArrayList<Pair<String, String>>()
        val cur = StringBuilder(); var curGap = ""
        for ((body, gap) in pieces) {
            if (cur.isNotEmpty() && cur.length + curGap.length + body.length > MAX_CHARS) { out += cur.toString() to curGap; cur.setLength(0); curGap = "" }
            if (cur.isNotEmpty()) cur.append(curGap)
            cur.append(body); curGap = gap
            if ('\n' in gap) { out += cur.toString() to curGap; cur.setLength(0); curGap = "" }
        }
        if (cur.isNotEmpty() || curGap.isNotEmpty()) out += cur.toString() to curGap
        return out
    }
}
