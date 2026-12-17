package app.betterweather.settings

import app.betterweather.core.model.PlaceAccuracy
import app.betterweather.core.model.SourceScore
import app.betterweather.core.model.Station

/** A realistic Sources page for Munich: most models judged, MET Norway and DWD still being measured. */
object SettingsSamples {
    val accuracy = SourcesAccuracy("Munich", PlaceAccuracy("48.1,11.6", 1_765_960_000L, Station("München-Stadt", 4.0, "dwd"), listOf(
        SourceScore("open-meteo:ecmwf_ifs025", 160, 1.1, 1.4, 0.9, 1.02, 1.0),
        SourceScore("open-meteo:gfs_seamless", 160, 1.9, 2.0, 0.7, 1.9, 0.35),
        SourceScore("open-meteo:icon_seamless", 160, 0.8, 1.2, 0.9, 0.92, 1.0),
        SourceScore("open-meteo:meteofrance_seamless", 160, 1.3, 1.5, 0.8, 1.2, 0.7),
        SourceScore("open-meteo:ukmo_seamless", 160, 1.2, 1.4, 0.9, 1.1, 0.85),
        SourceScore("open-meteo:gem_seamless", 160, 2.1, 2.2, 0.6, 2.0, 0.3),
        SourceScore("open-meteo:jma_seamless", 160, 1.6, 1.8, 0.7, 1.5, 0.45),
        SourceScore("met-norway", 50, measuring = true),
        SourceScore("bright-sky", 26, measuring = true),
    )))
}
