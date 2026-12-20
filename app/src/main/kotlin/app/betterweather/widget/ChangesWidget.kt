package app.betterweather.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import app.betterweather.settings.t

/*
 * 4 × 2 "what changed": now and the next four day parts like "Day at a glance", an amber dot and "was 3°" on each
 * part that changed since the same time yesterday, and one line with the biggest change in the coming days.
 */
class ChangesWidget : BetterWeatherWidget() {
    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) {
        if (f == null) return Empty(bg)
        val size = LocalSize.current
        val context = LocalContext.current
        val was = app.betterweather.changes.changedParts(f.changes, f.parts)
        val line = app.betterweather.changes.widgetLine(f.changes, f.zone)
        val low = size.height < 165.dp
        Frame(bg, f.sky, WidgetShape.ROUNDED) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    val left = (size.width * 0.36f).coerceIn(96.dp, 120.dp)
                    Column(GlanceModifier.width(left).fillMaxHeight()) {
                        PlaceName(f, 13.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(f, if (low) 30.dp else 40.dp)
                            Spacer(GlanceModifier.width(4.dp))
                            T(deg(f.tempNow), if (low) 26.sp else 32.sp, light = true)
                        }
                        val hl = "${deg(f.highToday)}/${deg(f.lowToday)}"
                        FitT(listOf("${WidgetArt.describe(f.conditionNow)} · $hl", hl), 11.sp, left, muted = true, minScale = 0.85f)
                    }
                    Spacer(GlanceModifier.width(6.dp))
                    Row(GlanceModifier.defaultWeight().background(ImageProvider(app.betterweather.R.drawable.widget_panel)).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        // As on "Day at a glance": the names (two lines if needed), or the hours when a name can't fit.
                        val each = (size.width - left - 36.dp) / f.parts.size.coerceAtLeast(1) - 12.dp
                        val words = f.parts.map { t(it.name) }
                        val fitWords = sharedFit(context, words, 11.sp, each, minScale = 0.8f, twoLines = true)
                        val names = if (fitWords != null) words else f.parts.map { clock(it.time, f) }
                        val s = fitWords ?: sharedFit(context, names, 11.sp, each, minScale = 0.8f) ?: widgetFloor(11.sp, 0.8f).sp
                        f.parts.forEachIndexed { i, p ->
                            val old = was.getOrNull(i)
                            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                                T(names[i], s, muted = old == null, color = if (old != null) Amber else null, maxLines = 2,
                                    align = androidx.glance.text.TextAlign.Center)
                                Image(ImageProvider(WidgetArt.icon(p.condition, p.night)), contentDescription = WidgetArt.describe(p.condition),
                                    modifier = GlanceModifier.size(if (low) 22.dp else 28.dp))
                                T(deg(p.tempC), if (low) 14.sp else 16.sp, light = true)
                                // "was 3°" under a part that changed; when only the rain changed, its temperature may be the same.
                                T(when { old == null -> " "; old.isNaN() -> "●"; else -> "● " + t("was %s", deg(old)) }, 10.sp, color = Amber)
                            }
                        }
                    }
                }
                Spacer(GlanceModifier.height(4.dp))
                val text = when {
                    f.changes?.hasBaseline != true -> t("Changes show from tomorrow")
                    line != null -> "⟳ $line"
                    else -> t("No changes since yesterday")
                }
                FitT(listOf(text), 12.sp, size.width - 28.dp, color = if (line != null) Amber else null, muted = line == null, minScale = 0.85f)
            }
        }
    }
}
