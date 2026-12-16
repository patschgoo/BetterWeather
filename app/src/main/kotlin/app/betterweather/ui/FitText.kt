package app.betterweather.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * A label that always stays on one line: it shrinks step by step until it fits its space, down to [minSize], and
 * only then ends in "…". For short labels in narrow places (tab bar, hour tiles, chips), where a long word in
 * another language would otherwise wrap or break in the middle ("Einstellung / en").
 */
@Composable
fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    minSize: TextUnit = 9.sp,
) {
    val max = if (style.fontSize.isSpecified) style.fontSize else 14.sp
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    BasicText(
        text, modifier,
        style = style.merge(color = ink, textAlign = textAlign ?: style.textAlign),
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = minOf(minSize.value, max.value).sp, maxFontSize = max, stepSize = 0.5.sp),
    )
}

/**
 * The first of [options] (fullest first) that fits on one line at full size; when none does, the last one shrinks to
 * fit like [FitText]. For lines with parts that can be said shorter, e.g. "Dry for 12 hours · 8/9 agree" → "Dry · 8/9".
 */
@Composable
fun FitText(
    options: List<String>,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    minSize: TextUnit = 9.sp,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val max = constraints.maxWidth
        val pick = options.firstOrNull { o ->
            measurer.measure(o, style, maxLines = 1, softWrap = false).size.width <= max
        } ?: options.last()
        FitText(pick, style = style, color = color, minSize = minSize)
    }
}

/**
 * Text over up to [maxLines] lines that only ever breaks between words: if a word is wider than the space (a long
 * German or Finnish compound), the text shrinks until every word fits, down to [minSize].
 */
@Composable
fun WrapFitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 2,
    textAlign: TextAlign? = null,
    minSize: TextUnit = 10.sp,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val max = if (style.fontSize.isSpecified) style.fontSize.value else 14f
        val box = androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxWidth)
        var size = max
        while (size > minSize.value) {
            val s = style.copy(fontSize = size.sp, lineHeight = if (style.lineHeight.isSpecified) (style.lineHeight.value * size / max).sp else style.lineHeight)
            val r = measurer.measure(text, s, maxLines = maxLines, constraints = box)
            if (!r.hasVisualOverflow && !brokenMidWord(text, r)) break
            size -= 0.5f
        }
        val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
        BasicText(text, style = style.merge(color = ink, textAlign = textAlign ?: style.textAlign, fontSize = size.sp,
            lineHeight = if (style.lineHeight.isSpecified) (style.lineHeight.value * size / max).sp else style.lineHeight),
            maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Scripts written without spaces, where a line may break between any two letters. */
private val anywhere = setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
    Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR,
    Character.UnicodeScript.HANGUL)

private fun wordChar(c: Char) = c.isLetterOrDigit() || Character.getType(c).let {
    it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
}

/** True when a line of [r] ends inside a word (in a script that puts spaces between words). */
internal fun brokenMidWord(text: String, r: androidx.compose.ui.text.TextLayoutResult): Boolean = (0 until r.lineCount - 1).any { i ->
    val e = r.getLineEnd(i)
    e in 1 until text.length && wordChar(text[e - 1]) && wordChar(text[e]) &&
        Character.UnicodeScript.of(text[e - 1].code) !in anywhere && Character.UnicodeScript.of(text[e].code) !in anywhere
}
