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
