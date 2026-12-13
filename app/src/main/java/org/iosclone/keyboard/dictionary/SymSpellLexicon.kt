package org.iosclone.keyboard.dictionary

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.math.abs
import kotlin.math.min

/**
 * Word list + spelling correction based on SymSpell by Wolf Garbe
 * (https://github.com/wolfgarbe/SymSpell, MIT licence): Symmetric Delete
 * candidates, prefix-length cut-off and Damerau-Levenshtein (optimal string
 * alignment) verification, ranked by edit distance then word frequency.
 *
 * Memory-lean port for a keyboard: instead of a HashMap of delete strings, every
 * delete is stored as a 32-bit hash packed with its word index in one sorted
 * LongArray (~7 MB for 40k indexed words) and candidates are verified against
 * the real word, so hash collisions can never produce wrong suggestions.
 */
class SymSpellLexicon private constructor(
    /** Words, most frequent first (index = rank). */
    val words: Array<String>,
    val counts: LongArray,
    indexedWords: Int,
    private val maxEditDistance: Int,
    private val prefixLength: Int
) {
    private val sortedIdx: IntArray
    private val deletes: LongArray

    init {
        sortedIdx = words.indices.sortedWith { a, b -> words[a].compareTo(words[b]) }.toIntArray()
        val n = minOf(indexedWords, words.size)
        val buf = LongArrayBuilder(n * 16)
        val seen = HashSet<String>(64)
        for (i in 0 until n) {
            seen.clear()
            val key = words[i].let { if (it.length > prefixLength) it.substring(0, prefixLength) else it }
            collectDeletes(key, 0, seen)
            for (dl in seen) buf.add((dl.hashCode().toLong() shl 32) or i.toLong())
        }
        deletes = buf.toSortedArray()
    }

    val size: Int get() = words.size

    /** Rank (index) of [word], or -1. Binary search: no per-word hash map in memory. */
    fun rankOf(word: String): Int {
        var lo = 0; var hi = sortedIdx.size - 1
        while (lo <= hi) {
            val m = (lo + hi) ushr 1
            val c = words[sortedIdx[m]].compareTo(word)
            if (c == 0) return sortedIdx[m]
            if (c < 0) lo = m + 1 else hi = m - 1
        }
        return -1
    }

    fun contains(word: String) = rankOf(word) >= 0
    fun count(word: String): Long = rankOf(word).let { if (it >= 0) counts[it] else 0L }

    data class Suggestion(val term: String, val distance: Int, val count: Long)

    /**
     * SymSpell lookup (Verbosity.ALL): every word within [maxDistance] edits,
     * sorted by distance, then frequency.
     */
    fun lookup(input: String, maxDistance: Int = maxEditDistance, limit: Int = 8): List<Suggestion> {
        val maxD = min(maxDistance, maxEditDistance)
        if (input.isEmpty()) return emptyList()
        val out = HashMap<Int, Suggestion>()
        rankOf(input).let { if (it >= 0) out[it] = Suggestion(input, 0, counts[it]) }
        if (maxD == 0) return out.values.toList()

        val key = if (input.length > prefixLength) input.substring(0, prefixLength) else input
        val probes = HashSet<String>(32)
        collectDeletes(key, 0, probes, maxD)
        for (p in probes) {
            val h = p.hashCode().toLong() shl 32
            var i = lowerBound(h)
            while (i < deletes.size && (deletes[i] and HASH_MASK) == h) {
                val idx = (deletes[i] and 0xffffffffL).toInt()
                i++
                if (out.containsKey(idx)) continue
                val cand = words[idx]
                if (abs(cand.length - input.length) > maxD) continue
                val dist = damerauOsa(input, cand, maxD)
                if (dist in 0..maxD) out[idx] = Suggestion(cand, dist, counts[idx])
            }
        }
        return out.values.sortedWith(compareBy<Suggestion> { it.distance }.thenByDescending { it.count }).take(limit)
    }

    /** Most frequent words starting with [prefix] (excluding the prefix itself). */
    fun completions(prefix: String, limit: Int = 3, maxScan: Int = 6000): List<Suggestion> {
        if (prefix.isEmpty()) return emptyList()
        var lo = 0; var hi = sortedIdx.size
        while (lo < hi) { val m = (lo + hi) ushr 1; if (words[sortedIdx[m]] < prefix) lo = m + 1 else hi = m }
        // Keep the [limit] lowest ranks (= most frequent) in a max-heap: one comparison per
        // word scanned (the old list search cost ~limit steps each, slow for short prefixes).
        val best = java.util.PriorityQueue<Int>(limit + 1, compareByDescending { it })
        var i = lo
        var scanned = 0
        while (i < sortedIdx.size && scanned < maxScan) {
            val idx = sortedIdx[i]
            if (!words[idx].startsWith(prefix)) break
            if (words[idx].length > prefix.length) {
                if (best.size < limit) best.add(idx) else if (idx < best.peek()!!) { best.poll(); best.add(idx) }
            }
            i++; scanned++
        }
        return best.sorted().map { Suggestion(words[it], 0, counts[it]) }
    }

    private fun lowerBound(h: Long): Int {
        var lo = 0; var hi = deletes.size
        while (lo < hi) { val m = (lo + hi) ushr 1; if ((deletes[m] and HASH_MASK) < h) lo = m + 1 else hi = m }
        // Signed comparison of the hash half matches the sort order of the packed longs.
        return lo
    }

    private fun collectDeletes(word: String, depth: Int, out: MutableSet<String>, maxD: Int = maxEditDistance) {
        out.add(word)
        if (depth >= maxD || word.length <= 1) return
        for (i in word.indices) collectDeletes(word.removeRange(i, i + 1), depth + 1, out, maxD)
    }

    companion object {
        private const val HASH_MASK = -0x100000000L // upper 32 bits

        /**
         * Reads "word<TAB or space>count" lines (most frequent first).
         * [indexedWords] most frequent words get spelling-correction entries.
         */
        fun load(
            input: InputStream,
            maxWords: Int = 200_000,
            indexedWords: Int = 40_000,
            maxEditDistance: Int = 2,
            prefixLength: Int = 6,
            extra: Map<String, Long> = emptyMap()
        ): SymSpellLexicon {
            val ws = ArrayList<String>(maxWords)
            val cs = ArrayList<Long>(maxWords)
            BufferedReader(InputStreamReader(input, Charsets.UTF_8), 64 * 1024).useLines { lines ->
                for (line in lines) {
                    if (ws.size >= maxWords) break
                    val tab = line.indexOfFirst { it == '\t' || it == ' ' }
                    if (tab <= 0) continue
                    ws.add(line.substring(0, tab).lowercase())
                    cs.add(line.substring(tab + 1).trim().toLongOrNull() ?: 1L)
                }
            }
            return fromWords(ws, cs, indexedWords, maxEditDistance, prefixLength, extra)
        }

        fun fromWords(
            ws: List<String>, cs: List<Long>, indexedWords: Int = 40_000,
            maxEditDistance: Int = 2, prefixLength: Int = 6, extra: Map<String, Long> = emptyMap()
        ): SymSpellLexicon {
            // Learned words join the list with their own (small) counts.
            val pairs = ws.indices.map { ws[it] to cs[it] }.toMutableList()
            val known = ws.toHashSet()
            for ((w, c) in extra) if (w !in known) pairs.add(w to c)
            pairs.sortByDescending { it.second }
            return SymSpellLexicon(
                pairs.map { it.first }.toTypedArray(), LongArray(pairs.size) { pairs[it].second },
                indexedWords, maxEditDistance, prefixLength
            )
        }

        /** Damerau-Levenshtein (optimal string alignment); returns -1 when above [max]. */
        fun damerauOsa(a: String, b: String, max: Int): Int {
            if (a == b) return 0
            val n = a.length; val m = b.length
            if (abs(n - m) > max) return -1
            var prev2 = IntArray(m + 1)
            var prev = IntArray(m + 1) { it }
            var cur = IntArray(m + 1)
            for (i in 1..n) {
                cur[0] = i
                var rowMin = cur[0]
                for (j in 1..m) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = min(v, prev2[j - 2] + 1)
                    cur[j] = v
                    if (v < rowMin) rowMin = v
                }
                if (rowMin > max) return -1
                val t = prev2; prev2 = prev; prev = cur; cur = t
            }
            return if (prev[m] <= max) prev[m] else -1
        }
    }

    private class LongArrayBuilder(initial: Int) {
        private var a = LongArray(maxOf(16, initial))
        private var n = 0
        fun add(v: Long) { if (n == a.size) a = a.copyOf(a.size * 2); a[n++] = v }
        fun toSortedArray(): LongArray = a.copyOf(n).also { it.sort() }
    }
}

/**
 * Next-word model (en_ngrams.txt, built by tools/build_dictionaries.py): for a context
 * of one to three words ("thank", "thank you", "<s> thank" where "<s>" = start of a
 * sentence), the most likely next words with P(next | context). Mixes conversational
 * counts (Tatoeba) with book counts (Google Books via SymSpell, AOSP).
 *
 * Packed for memory: contexts are 64-bit hashes in a sorted LongArray, next words are
 * lexicon ranks (IntArray) with probabilities in 1/10000 (ShortArray). ~10 MB for
 * 230k contexts instead of ~40 MB of Strings and HashMaps.
 */
class NextWordModel private constructor(
    private val ctxHash: LongArray,
    private val start: IntArray,
    private val ranks: IntArray,
    private val probs: ShortArray,
    private val words: Array<String>
) {
    private fun find(context: String): Int {
        val h = hash(context)
        var lo = 0; var hi = ctxHash.size - 1
        while (lo <= hi) {
            val m = (lo + hi) ushr 1
            val v = ctxHash[m]
            if (v == h) return m
            if (v < h) lo = m + 1 else hi = m - 1
        }
        return -1
    }

    /** Most likely next words after [context] (one to three words, lowercase). */
    fun next(context: String, limit: Int = 3): List<String> {
        val i = find(context)
        if (i < 0) return emptyList()
        val out = ArrayList<String>(minOf(limit, start[i + 1] - start[i]))
        for (k in start[i] until minOf(start[i + 1], start[i] + limit)) out += words[ranks[k]]
        return out
    }

    /** P(word | context), 0 when [word] isn't among the listed followers. */
    fun prob(context: String, word: String): Double {
        val i = find(context)
        if (i < 0) return 0.0
        for (k in start[i] until start[i + 1]) if (words[ranks[k]] == word) return probs[k] / 10_000.0
        return 0.0
    }

    fun hasContext(context: String) = find(context) >= 0

    /** Legacy scale (count-like) for callers that take logs of counts. */
    fun count(prev: String, word: String): Long = (prob(prev, word) * 1e7).toLong()

    companion object {
        val EMPTY = NextWordModel(LongArray(0), IntArray(1), IntArray(0), ShortArray(0), emptyArray())

        /** 64-bit FNV-1a: collisions among ~230k contexts are practically impossible. */
        fun hash(s: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (c in s) { h = h xor c.code.toLong(); h *= 0x100000001b3L }
            return h
        }

        /**
         * [rankOf] maps a word to its lexicon rank (−1 = unknown, skipped); [words] is the
         * lexicon's word array, so next words share its Strings.
         */
        fun load(input: InputStream, words: Array<String>, rankOf: (String) -> Int): NextWordModel {
            var hashes = LongArray(240_000); var hn = 0
            val starts = ArrayList<Int>(240_000)
            var r = IntArray(1_400_000); var p = ShortArray(1_400_000); var n = 0
            BufferedReader(InputStreamReader(input, Charsets.UTF_8), 64 * 1024).useLines { lines ->
                for (line in lines) {
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    val first = n
                    var i = tab + 1
                    while (i < line.length) {
                        var sp = line.indexOf(' ', i); if (sp < 0) sp = line.length
                        val colon = line.lastIndexOf(':', sp - 1)
                        if (colon > i) {
                            val rank = rankOf(line.substring(i, colon))
                            if (rank >= 0) {
                                if (n == r.size) { r = r.copyOf(n * 2); p = p.copyOf(n * 2) }
                                r[n] = rank
                                p[n] = (line.substring(colon + 1, sp).toIntOrNull() ?: 0).coerceIn(0, 10_000).toShort()
                                n++
                            }
                        }
                        i = sp + 1
                    }
                    if (n > first) {
                        if (hn == hashes.size) hashes = hashes.copyOf(hn * 2)
                        hashes[hn++] = hash(line.substring(0, tab)); starts += first
                    }
                }
            }
            // Sort contexts by hash, carrying their follower ranges along.
            val m = starts.size
            val h = hashes
            val order = (0 until m).sortedBy { h[it] }
            val ctx = LongArray(m); val st = IntArray(m + 1)
            val rr = IntArray(n); val pp = ShortArray(n)
            var o = 0
            for ((j, idx) in order.withIndex()) {
                ctx[j] = h[idx]; st[j] = o
                val from = starts[idx]; val to = if (idx + 1 < m) starts[idx + 1] else n
                for (k in from until to) { rr[o] = r[k]; pp[o] = p[k]; o++ }
            }
            st[m] = o
            return NextWordModel(ctx, st, rr, pp, words)
        }
    }
}
