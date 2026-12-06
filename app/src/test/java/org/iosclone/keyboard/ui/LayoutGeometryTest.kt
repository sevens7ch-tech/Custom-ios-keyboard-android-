package org.iosclone.keyboard.ui

import org.iosclone.keyboard.layout.KeyType
import org.iosclone.keyboard.layout.KeyboardLayout
import org.iosclone.keyboard.layout.KeyboardLayoutFactory
import org.iosclone.keyboard.layout.KeyboardMode
import org.iosclone.keyboard.layout.LanguageLayout
import org.iosclone.keyboard.layout.OneHandedMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** Key geometry on phones, foldables and tablets: nothing overlaps or falls off screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayoutGeometryTest {
    private val d = 3f

    private fun measured(widthDp: Float, heightDp: Float = 300f,
                         lang: LanguageLayout = LanguageLayout.QWERTY, mode: KeyboardMode = KeyboardMode.LOWERCASE,
                         split: Boolean = false, numberRow: Boolean = false, emojiInRow: Boolean = false,
                         build: KeyboardLayout.() -> Unit = {}): KeyboardLayout {
        val l = KeyboardLayoutFactory.createLayout(lang, mode, split = split, showNumberRow = numberRow, emojiInRow = emojiInRow)
        l.build()
        l.measure(widthDp * d, heightDp * d, d, 20f * d)
        return l
    }

    private fun assertSane(l: KeyboardLayout, widthDp: Float) {
        val keys = l.rows.flatten()
        for (k in keys) {
            assertTrue("$k off screen ${k.bounds}", k.bounds.left >= -0.5f && k.bounds.right <= widthDp * d + 0.5f)
            assertTrue("$k has no size", k.bounds.width() > 10f && k.bounds.height() > 10f)
        }
        for (i in keys.indices) for (j in i + 1 until keys.size) {
            val a = keys[i].bounds; val b = keys[j].bounds
            val overlap = a.left < b.right - 0.5f && b.left < a.right - 0.5f && a.top < b.bottom - 0.5f && b.top < a.bottom - 0.5f
            assertTrue("${keys[i].label} overlaps ${keys[j].label}", !overlap)
        }
    }

    @Test fun allLanguagesAndPagesFitOnPhones() {
        for (w in listOf(320f, 360f, 393f, 430f)) for (lang in LanguageLayout.entries) for (mode in KeyboardMode.entries) {
            assertSane(measured(w, lang = lang, mode = mode), w)
            assertSane(measured(w, lang = lang, mode = mode, numberRow = true, emojiInRow = true), w)
        }
    }

    @Test fun iosProportions() {
        val l = measured(393f)
        val q = l.rows[0][0].bounds
        val bottom = l.rows.last()
        val switch = bottom.first { it.keyType == KeyType.SWITCH_NUMERIC }.bounds
        val ret = bottom.first { it.keyType == KeyType.RETURN }.bounds
        val shift = l.rows[2].first().bounds
        assertTrue("letter ~33dp", abs(q.width() / d - 33f) < 2.5f)
        assertTrue("123 and return equal width", abs(switch.width() - ret.width()) < 1f)
        assertTrue("shift ~1.3x letter", shift.width() / q.width() in 1.2f..1.45f)
        // A–L row is indented half a key
        assertTrue(l.rows[1][0].bounds.left > q.left + q.width() * 0.3f)
    }

    @Test fun emojiKeyNarrowsTheSwitchKey() {
        val l = measured(393f, emojiInRow = true)
        val bottom = l.rows.last()
        val sw = bottom.first { it.keyType == KeyType.SWITCH_NUMERIC }.bounds
        val emoji = bottom.first { it.keyType == KeyType.EMOJI }.bounds
        assertTrue(abs(sw.width() - emoji.width()) < 1f)
    }

    /** Every language on foldables and tablets, split and not, with number row / emoji key. */
    @Test fun allLanguagesFitOnFoldablesAndTablets() {
        for (w in listOf(600f, 673f, 840f, 1024f, 1280f)) for (lang in LanguageLayout.entries) for (mode in listOf(KeyboardMode.LOWERCASE, KeyboardMode.UPPERCASE, KeyboardMode.NUMERIC)) {
            for ((name, l) in listOf(
                "narrow" to measured(w, heightDp = 340f, lang = lang, mode = mode) { autoNarrow = true },
                "split" to measured(w, heightDp = 300f, lang = lang, mode = mode, split = true) { this.split = true },
                "numrow" to measured(w, heightDp = 340f, lang = lang, mode = mode, numberRow = true, emojiInRow = true) { autoNarrow = true }
            )) try { assertSane(l, w) } catch (e: AssertionError) { throw AssertionError("$lang $mode ${w}dp $name: ${e.message}") }
        }
    }

    @Test fun foldablesAndTabletsGetCentredNarrowerKeys() {
        for (w in listOf(673f, 840f, 1280f)) {
            val l = measured(w, heightDp = 340f) { autoNarrow = true }
            assertSane(l, w)
            assertTrue("area narrower than screen on $w", l.keyArea.width() < w * d - 1f)
            assertTrue("centred", abs(l.keyArea.centerX() - w * d / 2f) < 2f)
        }
    }

    @Test fun widthAndPositionAreCustomisable() {
        val left = measured(393f) { widthFraction = 0.7f; horizontalBias = -1f }
        assertTrue(left.keyArea.left < 1f && abs(left.keyArea.width() - 393f * d * 0.7f) < 2f)
        val right = measured(393f) { widthFraction = 0.7f; horizontalBias = 1f }
        assertTrue(abs(right.keyArea.right - 393f * d) < 1f)
    }

    @Test fun splitKeyboardLeavesAGapInTheMiddle() {
        val w = 840f
        val l = measured(w, heightDp = 300f, split = true) { this.split = true }
        assertSane(l, w)
        for (row in l.rows) {
            val leftMax = row.filter { it.bounds.centerX() < w * d / 2 }.maxOf { it.bounds.right }
            val rightMin = row.filter { it.bounds.centerX() >= w * d / 2 }.minOf { it.bounds.left }
            assertTrue("gap ${(rightMin - leftMax) / d}dp", rightMin - leftMax > 150f * d)
        }
        assertEquals(2, l.rows.last().count { it.keyType == KeyType.SPACE })
    }

    @Test fun oneHandedDocksToEitherSide() {
        val left = measured(393f) { oneHandedMode = OneHandedMode.LEFT_DOCKED }
        assertTrue(left.rows.flatten().maxOf { it.bounds.right } < 393f * d * 0.86f)
        assertTrue(left.oneHandedSideButtonBounds.left >= left.keyArea.right - 1f)
        val right = measured(393f) { oneHandedMode = OneHandedMode.RIGHT_DOCKED }
        assertTrue(right.rows.flatten().minOf { it.bounds.left } > 393f * d * 0.14f)
    }

    @Test fun landscapePhonesKeepFullWidth() {
        val l = measured(850f, heightDp = 190f) { barHeightDp = 0f; rowGapDp = 7f }
        assertTrue(l.keyArea.width() > 850f * d * 0.98f)
    }

    @Test fun landscapeWithoutBarStillFits() {
        val l = measured(780f, heightDp = 190f) { barHeightDp = 0f; rowGapDp = 7f }
        assertSane(l, 780f)
        assertTrue(l.globeButtonBounds.isEmpty)
    }

    @Test fun barButtonsSitUnderTheKeys() {
        val l = measured(393f) { barShowsLayoutMenu = true }
        val lastRowBottom = l.rows.last().maxOf { it.bounds.bottom }
        assertTrue(l.globeButtonBounds.centerY() > lastRowBottom)
        assertTrue(l.dictationButtonBounds.centerX() > l.globeButtonBounds.centerX())
        assertTrue(!l.layoutMenuButtonBounds.isEmpty)
    }

    @Test
    fun periodAndCommaBesideSpace_areWideAndHoldPunctuation() {
        val layout = KeyboardLayoutFactory.createLayout(
            language = LanguageLayout.QWERTZ, mode = KeyboardMode.LOWERCASE,
            showPeriodKey = true, showCommaKey = true
        ).apply { measure(393f * d, 300f * d, d, 20f * d) }
        val bottom = layout.rows.last()
        val dot = bottom.first { it.label == "." }
        val comma = bottom.first { it.label == "," }
        val letter = layout.rows[0][0]
        assertTrue("wider than a letter key", dot.bounds.width() > letter.bounds.width() * 1.2f)
        assertTrue(comma.bounds.width() > letter.bounds.width() * 1.2f)
        assertTrue("? and ! on the period key", dot.accents.containsAll(listOf("?", "!")))
        assertEquals(".", dot.accents.first())
        assertEquals(",", comma.accents.first())
        // Most of the key is the key, not the space bar.
        val inner = if (bottom[bottom.indexOf(dot) - 1].keyType == KeyType.SPACE) dot.bounds.left + dot.bounds.width() * 0.3f else dot.bounds.right - dot.bounds.width() * 0.3f
        assertEquals(".", layout.findKeyAt(inner, dot.bounds.centerY())?.label)
    }

    @Test
    fun germanBottomLetterRow_getsExclamationAndQuestionMark() {
        val layout = KeyboardLayoutFactory.createLayout(LanguageLayout.QWERTZ, KeyboardMode.LOWERCASE, punctInLetterRow = true)
            .apply { measure(393f * d, 300f * d, d, 20f * d) }
        val row = layout.rows[2]
        assertEquals(listOf("⇧", "!", "y", "x", "c", "v", "b", "n", "m", "?", "⌫"), row.map { it.label })
        val y = row.first { it.label == "y" }
        val q = layout.rows[0].first { it.label == "q" }
        assertTrue("letters stay nearly as wide as above", y.bounds.width() > q.bounds.width() * 0.9f)
        assertEquals(listOf("!", "¡"), row[1].accents)
        assertEquals(listOf("?", "¿"), row[9].accents)
        // Off, and on keyboards without the gaps: unchanged.
        assertEquals(9, KeyboardLayoutFactory.createLayout(LanguageLayout.QWERTZ, KeyboardMode.LOWERCASE).rows[2].size)
        assertEquals(9, KeyboardLayoutFactory.createLayout(LanguageLayout.QWERTY, KeyboardMode.LOWERCASE, punctInLetterRow = true).rows[2].size)
    }
}
