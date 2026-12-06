package org.iosclone.keyboard.dictionary

data class AutocorrectResult(
    val centerCandidate: String,
    val leftCandidate: String,
    val rightCandidate: String,
    val isExactMatch: Boolean,
    val rawTypedWord: String,
    val isAutocorrectCandidate: Boolean = false,
    val suggestedEmoji: String? = null,
    val inlinePrediction: String? = null,
    val shortcutReplacement: String? = null,
    /** More words, most likely first, for a bar with 4 or 5 slots (Settings › Suggestions). */
    val extraCandidates: List<String> = emptyList()
) {
    companion object {
        val Empty = AutocorrectResult(
            centerCandidate = "",
            leftCandidate = "",
            rightCandidate = "",
            isExactMatch = false,
            rawTypedWord = "",
            isAutocorrectCandidate = false,
            suggestedEmoji = null,
            inlinePrediction = null,
            shortcutReplacement = null
        )
    }
}
