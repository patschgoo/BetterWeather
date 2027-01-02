package app.betterweather.widget

import app.betterweather.settings.t

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import app.betterweather.R
import app.betterweather.places.WidgetPlace
import app.betterweather.places.resolve

/* ---------- 4 × 1 strip of up to three places: where I am first, then the places ticked in its settings ---------- */
class MultiPlaceWidget : BetterWeatherWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        show(context, id, load = { savedOnly -> override ?: run {
            placesOf(context, id).mapNotNull { WidgetData.load(context, it, savedOnly = savedOnly) }
        } }) { forecasts ->
            Strip(forecasts, WidgetBackground.of(currentState<Preferences>()[WidgetBackground.PREF]))
        }
    }

    /** The places this widget shows, in order. */
    suspend fun placesOf(context: Context, id: GlanceId): List<app.betterweather.places.ResolvedPlace> {
        val stored = runCatching { getAppWidgetState<Preferences>(context, PreferencesGlanceStateDefinition, id)[WidgetData.PLACES] }.getOrNull()
        return WidgetPlace.list(context, stored).map { it.resolve(context) }
            // Without a fix yet, "where I am" falls back to the set place: show it once.
            .distinctBy { it.location.cacheKey }
            .take(MAX)
    }

    @Composable override fun Content(f: WidgetForecast?, bg: WidgetBackground) = Strip(override ?: listOfNotNull(f), bg)

    @Composable
    fun Strip(places: List<WidgetForecast>, bg: WidgetBackground) {
        val first = places.firstOrNull() ?: return Empty(bg)
        Frame(bg, first.sky, WidgetShape.ROUNDED, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                places.forEachIndexed { i, f ->
                    if (i > 0) Box(GlanceModifier.width(1.dp).height(44.dp).background(Color(0x29FFFFFF))) {}
                    // Lower strips drop the rain line, then put the name beside the temperature.
                    val h = androidx.glance.LocalSize.current.height
                    Column(GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically,
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        val name = @androidx.compose.runtime.Composable {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (f.followsYou) {
                                    Image(ImageProvider(R.drawable.ic_here), contentDescription = t("Where you are"), modifier = GlanceModifier.size(10.dp))
                                    Spacer(GlanceModifier.width(3.dp))
                                }
                                T(f.place, 12.sp)
                            }
                        }
                        if (h < 56.dp) Row(verticalAlignment = Alignment.CenterVertically) {
                            val context = androidx.glance.LocalContext.current
                            val column = (androidx.glance.LocalSize.current.width - 16.dp) / places.size.coerceAtLeast(1) - 6.dp
                            val room = column - 22.dp - textWidth(context, deg(f.tempNow), 16.sp, thin = true) - (if (f.followsYou) 13.dp else 0.dp)
                            if (f.followsYou) {
                                Image(ImageProvider(R.drawable.ic_here), contentDescription = t("Where you are"), modifier = GlanceModifier.size(10.dp))
                                Spacer(GlanceModifier.width(3.dp))
                            }
                            FitT(listOf(f.place), 12.sp, room, minScale = 0.8f, hideIfNone = true)
                            Spacer(GlanceModifier.width(4.dp))
                            Icon(f, 18.dp)
                            T(deg(f.tempNow), 16.sp, thin = true)
                        } else {
                            name()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(f, 26.dp)
                                Spacer(GlanceModifier.width(4.dp))
                                T(deg(f.tempNow), 24.sp, thin = true)
                            }
                            if (h >= 76.dp) T(f.rainStart?.let { t("Rain %s", clock(it, f)) } ?: t("Dry"), 10.sp, muted = true)
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val MAX = 3

        /** Set by tests and previews: the places to draw. */
        @Volatile var override: List<WidgetForecast>? = null
    }
}

class MultiPlaceWidgetReceiver : BetterWeatherReceiver() { override val glanceAppWidget = MultiPlaceWidget() }
