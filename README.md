<p align="center">
  <img src="docs/store/feature-graphic.png" alt="BetterWeather: nine forecasts, one honest answer" width="820">
</p>

<h1 align="center">BetterWeather</h1>

<p align="center">
  <b>Nine forecasts. One honest answer.</b><br>
  An ad-free weather app for Android that compares forecasts and shows where they agree.
</p>

<p align="center">
  <a href="../../releases/tag/latest"><img alt="Download the newest APK" src="https://img.shields.io/badge/Download-newest%20APK-9AA7FF?style=for-the-badge&labelColor=17191D"></a>
</p>

<p align="center">
  <sub>Android 8.0 and newer &nbsp;·&nbsp; 9 to 11 forecast sources &nbsp;·&nbsp; 5 smart home screen widgets &nbsp;·&nbsp; Rain radar and maps &nbsp;·&nbsp; Rain alerts &nbsp;·&nbsp; No account, no ads, no trackers</sub>
</p>

<br>

<p align="center">
  <img src="docs/store/topic-widgets.png" alt="BetterWeather's home screen widgets" width="820"><br>
  <sub>Five smart widgets: resize one and it changes design. Each shows how many sources agree.</sub>
</p>

## Why BetterWeather

Every weather app shows one forecast and hides how sure it is. BetterWeather loads nine or more forecasts at once, puts them side by side and tells you plainly when they agree and when they don't: **will it really rain tomorrow, or is it just one model saying so?**

<table>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-today"><b>☀️ Today at a glance</b></a><br><sub>Now, the next hours and 10 days, with a note when sources disagree.</sub></td>
    <td width="50%" valign="top"><a href="#user-content-today"><b>📍 Your places</b></a><br><sub>Search any town, keep favourites, or follow where you are.</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-compare"><b>📊 Side by side</b></a><br><sub>Nine forecasts on one chart, 48 hours or 10 days.</sub></td>
    <td width="50%" valign="top"><a href="#user-content-consensus"><b>🎯 One answer</b></a><br><sub>The median of all sources, with a band for how far they spread.</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-consensus"><b>⚠️ Honest about doubt</b></a><br><sub>A clear note when the models disagree, and which one is the odd one out.</sub></td>
    <td width="50%" valign="top"><a href="#user-content-widgets"><b>🧩 Widgets</b></a><br><sub>5 smart widgets that change design as you resize them, from a 1 × 1 circle to rain radar.</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-maps"><b>🌧️ Rain radar</b></a><br><sub>Measured rain from the last hour, then the forecast for the next 48.</sub></td>
    <td width="50%" valign="top"><a href="#user-content-maps"><b>🌡️ Temperature and wind maps</b></a><br><sub>Scrub through the hours with a time slider.</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-settings"><b>🔔 Notifications</b></a><br><sub>Temperature in the status bar, a heads-up before rain, notes only on days that need them, and a note when the forecast changes.</sub></td>
    <td width="50%" valign="top"><a href="#user-content-settings"><b>🎨 Yours</b></a><br><sub>Six looks, your units, and which sources count.</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><a href="#your-data-stays-yours"><b>🔒 Private</b></a><br><sub>No ads, no trackers, no Google services, no account.</sub></td>
    <td width="50%" valign="top"><a href="#install"><b>📦 Free download</b></a><br><sub>One APK from GitHub, no Play Store needed.</sub></td>
  </tr>
</table>

## Screens

<p align="center">
  <img src="docs/store/00-today.png" width="160" alt="">
  <img src="docs/store/01-compare.png" width="160" alt="">
  <img src="docs/store/02-focus.png" width="160" alt="">
  <img src="docs/store/03-ten-days.png" width="160" alt="">
  <img src="docs/store/04-day-table.png" width="160" alt="">
  <img src="docs/store/10-places.png" width="160" alt="">
  <img src="docs/store/05-radar.png" width="160" alt="">
  <img src="docs/store/06-rain-forecast.png" width="160" alt="">
  <img src="docs/store/07-temperature-map.png" width="160" alt="">
  <img src="docs/store/08-wind-map.png" width="160" alt="">
  <img src="docs/store/11-settings.png" width="160" alt="">
  <img src="docs/store/09-black.png" width="160" alt="">
</p>

<p align="center"><sub>The pictures are rendered from the app's code with example data.</sub></p>

## Everything it can do

Tap a topic to open it. The tiles above jump to their topic.

<details>
<summary><b>☀️&nbsp; Today and your places</b></summary>
<a name="today"></a>
<br>

<p align="center"><img src="docs/store/topic-today.png" alt="" width="760"></p>

The app opens on Today: what the weather is doing now and whether the sources agree.

- A sky card with the temperature, high and low, wind, and how many sources agree
- Hour tiles for the next 24 hours, then 10 days with a low-to-high bar and an agreement dot
- An amber note only when the sources clearly disagree; tap it for that day's table
- Tap a day to see it hour by hour in Compare
- Places: search any town, keep favourites, star one as your place, and reorder them
- "Where I am" with approximate location (about 1 km), if you allow it
- Tap a place to open its next 5 days; tap a day for Compare, or jump to the map

</details>

<details>
<summary><b>📊&nbsp; Compare the forecasts</b></summary>
<a name="compare"></a>
<br>

<p align="center"><img src="docs/store/topic-compare.png" alt="" width="760"></p>

One screen with every source on the same charts, so you see at a glance whether they tell the same story.

- Nine sources: ECMWF, GFS, ICON, Météo-France, UK Met Office, GEM and JMA through Open-Meteo, plus MET Norway and DWD station forecasts (through Bright Sky, wherever a DWD station with a full forecast is within reach: all of Germany and many cities worldwide)
- Local models on top where a country has its own: NOAA NBM in the US, KNMI Harmonie in the Benelux, DMI Harmonie in Denmark and Iceland, MeteoSwiss ICON-CH in Switzerland, ItaliaMeteo ICON-2I in Italy, CHMI ALADIN in Czechia and CMA GRAPES in China
- A country's own detailed forecast counts double in the median for the hours it is detailed: JMA in Japan, HRRR (in GFS) and NBM in the US, ICON-D2 and DWD stations in Germany, AROME in France, UKV in the UK, HRDPS in Canada, MET Nordic in the Nordic countries and the regional models above. Where no country model exists, such as Uganda, the global models share the vote equally
- Better still, sources count by how accurate they really were near you: every few hours the app checks each source's day-ahead forecasts of the last 7 days against the nearest weather station within 25 km (a DWD station in and around Germany, the nearest airport elsewhere). Sources within about 10 % of the best count fully, worse ones less. Settings → Sources shows each source's average miss, how often it got rain right and how much it counts, with a switch back to the fixed rule above (used anyway where there's no station nearby)
- 48 hours hour by hour, or 10 days with highs and lows
- Charts stacked one under the other: temperature, rain, rain chance and wind
- Each source has its own colour, with a colour key at the top
- Source lines are faded; tap one to bring it to the front
- Rain as a heat strip, so a shower at 3 am stands out
- Sources that don't give a value (ECMWF has no rain chance, for example) are named instead of drawn as zero
- Every source loads on its own: if one fails, the rest still show
- Landscape gets a side rail and wider charts

</details>

<details>
<summary><b>🎯&nbsp; Consensus and disagreement</b></summary>
<a name="consensus"></a>
<br>

<p align="center"><img src="docs/store/topic-consensus.png" alt="" width="760"></p>

BetterWeather boils the sources down to one forecast you can trust, and says so when it can't.

- A bold median line with a shaded band for the middle 80 % of the sources
- The same for rain chance and wind, and a single median row for rain
- A note above the charts when models disagree, for example "Models disagree on rain Thursday: eight sources expect 5 to 14 mm, GEM only 0.1 mm"
- Tap a day to open a table with every source's high, low, rain and wind for that day
- Widgets show how many sources agree, such as "8/9 agree"

</details>

<details>
<summary><b>🌧️&nbsp; Rain radar and maps</b></summary>
<a name="maps"></a>
<br>

<p align="center"><img src="docs/store/topic-maps.png" alt="" width="760"></p>

See the rain coming, and how warm and windy it gets around you.

- Rain radar from DWD: measured rain from about an hour ago, then the next hour
- After the radar, the rain forecast for the next 48 hours
- Temperature and wind maps, from the median of seven models
- A time slider with play button and a colour scale
- Maps from OpenFreeMap (OpenStreetMap data, no Google and no API key)

</details>

<details>
<summary><b>🧩&nbsp; Widgets</b></summary>
<a name="widgets"></a>
<br>

<p align="center"><img src="docs/store/topic-widgets.png" alt="" width="760"></p>

The weather on your home screen without opening the app. Widgets refresh every 15 minutes, 30 minutes or hour (set in Settings), or when you tap ↻.

There are six widgets. Resize one and it switches to the design made for that size; between two sizes the smaller design stays centred.

- **Weather**: circle or agreement ring (1 × 1), pill (2 × 1, wider shows rain bars), square (2 × 2: now, high and low, a dot per source, the next 12 hours), rain strip (4 × 1), day at a glance (4 × 2: night, morning, noon, evening), then the forecast overview (4 × 3: an 18-hour curve with the sources' spread and 5 days)
- **Clock**: clock line (3 × 1), clock bar (4 × 1), then clock and week on glass or transparent, or clock and rain (4 × 2)
- **Rain radar**: the DWD radar around your place (2 × 2), then with rain timing or as three pictures (4 × 2)
- **Wind**: circle (1 × 1), compass (2 × 2), then the next hours (4 × 1)
- **Places** (4 × 1): where you are first, then up to two favourites
- **Forecast changes** (4 × 2): now and the day's four parts, with the parts that changed since yesterday marked, and the biggest change ahead
- Where a size has more than one design, pick it in the widget's settings (long-press the widget, then the pencil)
- Tap the place name on a widget to switch between where you are and any of your places
- Backgrounds: sky (changes with the weather and time of day), frosted glass or transparent
- In dark mode glass turns dark; transparent and sky stay as they are

</details>

<details>
<summary><b>🔔&nbsp; Notifications and settings</b></summary>
<a name="settings"></a>
<br>

<p align="center"><img src="docs/store/topic-settings.png" alt="" width="760"></p>

All notifications start off. Switch on only the ones you want.

- **Temperature in the status bar:** silent and always there, also on the lock screen
- **Rain heads-up:** about an hour before rain, when most sources agree
- **Evening note:** only when the sources disagree about tomorrow's rain
- **Morning note:** only on days with rain, frost, strong wind or a big disagreement
- **Forecast changes:** when the forecast for the next days changed since yesterday (say dry became rain), with yesterday's and today's icons side by side. The next 12 hours come right away, later days in one note at 18:00, nothing at night. Choose what counts (rain and snow, weather type, or everything), how far ahead (2, 3 or 7 days) and whether good news counts too. Add plans (a walk Sunday 13–15) to hear about every change for those hours. Today shows one line when something changed; Compare shows yesterday's forecast dashed next to today's.
- **Look:** System, light, soft light, dark grey, pure black for OLED screens, or navy, with your wallpaper's colours; and the app icon (forecast lines, sun and cloud, or agreement ring)
- **Units:** °C or °F; km/h, m/s, mph, knots or Beaufort; mm or inches; 24- or 12-hour clock. The first start follows your phone's region.
- **Sources:** switch any of the nine off, and the consensus uses the rest
- **Widgets:** the default background (sky, glass or transparent) and how often they refresh

</details>

<p align="center"><img src="docs/store/topic-look.png" alt="Six looks" width="760"></p>

## Your data stays yours

- No ads, no trackers, no analytics and no Google services.
- No account. Your places and settings stay on your phone.
- Only rounded coordinates (about 1 km) go to the weather services.
- The app goes online only to fetch forecasts, radar, map tiles and place names, straight from Open-Meteo, MET Norway, Bright Sky, OpenFreeMap and Nominatim, and for the accuracy check, station measurements from Bright Sky and NOAA's Aviation Weather Center. For the accuracy check only a point rounded to about 10 km is sent.

## Install

BetterWeather is only available here on GitHub, not on Google Play.

1. Download the newest APK (named with its version, such as `BetterWeather-1.0.115.apk`) from the [latest release](../../releases/tag/latest).
2. Open it on your phone and allow the installation when Android asks.
3. Long-press your home screen, tap Widgets and pick a BetterWeather widget. Drag its edges to resize it: it switches to the design made for that size.
4. Coming from an older version? Widgets from before the smart widgets show "Can't load widget": remove them and add the new ones.
5. Later versions: Settings → App updates shows "Version 1.0.101 → 1.0.115" when a new one is out. On Android 12 and newer, Update installs it without another confirm tap (Android may still ask once, the first time).

<details>
<summary><b>Building from source</b></summary>
<br>

Requires JDK 17+ and the Android SDK (platform 36).

```sh
./gradlew test           # unit tests and screen renders
./gradlew assembleDebug  # app/build/outputs/apk/debug/app-debug.apk
```

- `core/model`: plain Kotlin locations, normalized forecasts and units.
- `core/data`: one file per weather source in `providers/`, a Room cache (30 minutes) and `ForecastRepository`, which loads every source in parallel and lets each one fail on its own.
- `core/consensus`: medians, spread and disagreement notes.
- `app`: the Compose screens (Today, Compare, Map, Places, Settings), the map, the Glance widgets and the notifications.
- GitHub Actions builds every push and pull request. Pushes to `main` publish the APK as the [latest release](../../releases/tag/latest).
- `docs/store/`: the pictures shown above. `python3 docs/store/make_images.py app/build/screenshots docs/store` rebuilds them from the render tests.

</details>

<details>
<summary><b>Data sources and credits</b></summary>
<br>

- Weather data by [Open-Meteo.com](https://open-meteo.com/), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Models: ECMWF, NOAA GFS, DWD ICON, Météo-France, UK Met Office, Environment Canada GEM, JMA.
- Weather data from [MET Norway](https://api.met.no/) (the Norwegian Meteorological Institute), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- Forecasts and radar from [Deutscher Wetterdienst](https://www.dwd.de/) via [Bright Sky](https://brightsky.dev/).
- Airport weather reports (METAR) from NOAA's [Aviation Weather Center](https://aviationweather.gov/), and past forecasts from Open-Meteo's Previous Runs API, for the accuracy check.
- Maps by [OpenFreeMap](https://openfreemap.org/), © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors.
- Place search by [Open-Meteo Geocoding](https://open-meteo.com/en/docs/geocoding-api) (GeoNames), town names for "where I am" by [Nominatim](https://nominatim.org/) (OpenStreetMap).

</details>

---

<p align="center"><sub>Made by patschgo.</sub></p>
