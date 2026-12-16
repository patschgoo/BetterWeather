package app.betterweather

import java.lang.Character.UnicodeScript

/**
 * Finds text that does not fit: a word broken in the middle at a line end ("Sonnenu / ntergang"), or text cut off.
 * Shared by the app and widget fit tests.
 */
object FitCheck {
    /** Scripts written without spaces, where breaking between any two letters is normal. */
    private val anywhere = setOf(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.THAI,
        UnicodeScript.LAO, UnicodeScript.KHMER, UnicodeScript.MYANMAR, UnicodeScript.HANGUL)

    private fun wordChar(c: Char) = c.isLetterOrDigit() || Character.getType(c).let {
        // Combining marks (Hindi vowel signs, Arabic harakat) belong to the word they sit on.
        it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
    }

    private fun breakable(c: Char) = UnicodeScript.of(c.code) in anywhere

    /**
     * Problems in one laid-out text. [lineEnd] is the exclusive end of a line; [cut] says whether a line ends in "…"
     * or is hidden. Returns human-readable notes, empty when the text fits.
     */
    fun check(text: String, lines: Int, lineEnd: (Int) -> Int, cut: (Int) -> Boolean, overflow: Boolean): List<String> {
        val out = mutableListOf<String>()
        for (i in 0 until lines - 1) {
            val e = lineEnd(i)
            if (e <= 0 || e >= text.length) continue
            val a = text[e - 1]
            val b = text[e]
            if (wordChar(a) && wordChar(b) && !breakable(a) && !breakable(b)) {
                out += "word broken: \"${text.substring(maxOf(0, e - 12), e)}|${text.substring(e, minOf(text.length, e + 12))}\""
            }
        }
        if ((0 until lines).any(cut)) out += "cut off: \"$text\""
        else if (overflow) out += "does not fit: \"$text\""
        return out
    }
}

/**
 * Spacing between texts on one screen or widget: text over other text, neighbours on a line with almost no gap,
 * and text that runs past the screen's or widget's edge. Rects are in dp.
 */
object SpacingCheck {
    data class Box(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val scrolls: Boolean = false)

    /** Pieces made to sit side by side ("8/9 agree · " + "↻ 18:00") end or start with a space or a separator. */
    private fun joined(a: String, b: String) = a.isEmpty() || b.isEmpty() || listOf(a.first(), a.last(), b.first(), b.last()).any { it.isWhitespace() } ||
        a.last() in "·▾:/(" || b.first() in "·▾⚠:/)"

    fun check(boxes: List<Box>, width: Float, minGap: Float): List<String> {
        val out = mutableListOf<String>()
        val shown = boxes.filter { it.text.isNotBlank() && it.right - it.left > 0.5f && it.bottom - it.top > 0.5f }
        for (b in shown) {
            if (!b.scrolls && (b.left < -0.5f || b.right > width + 0.5f)) out += "past the edge (${b.left.toInt()}..${b.right.toInt()} of ${width.toInt()} dp): \"${b.text}\""
        }
        for (i in shown.indices) for (j in i + 1 until shown.size) {
            val a = shown[i]; val b = shown[j]
            val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
            val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
            if (w > 1f && h > 1f) { out += "overlap: \"${a.text}\" and \"${b.text}\""; continue }
            // Side by side on one line: most of the shorter one's height is shared.
            if (h < 0.5f * minOf(a.bottom - a.top, b.bottom - b.top)) continue
            val (l, r) = if (a.left <= b.left) a to b else b to a
            val gap = r.left - l.right
            if (gap in -1f..minGap && !joined(l.text, r.text)) out += "cramped (${"%.1f".format(gap)} dp): \"${l.text}\" | \"${r.text}\""
        }
        return out
    }
}
