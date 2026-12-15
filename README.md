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
  <sub>Android 8.0 and newer &nbsp;·&nbsp; 9 forecast sources &nbsp;·&nbsp; 12 home screen widgets &nbsp;·&nbsp; Rain radar and maps &nbsp;·&nbsp; No account, no ads, no trackers</sub>
</p>

<br>

<p align="center">
  <img src="docs/store/topic-widgets.png" alt="BetterWeather's home screen widgets" width="820"><br>
  <sub>The home screen widgets. Each one shows how many sources agree.</sub>
</p>

## Why BetterWeather

Every weather app shows one forecast and hides how sure it is. BetterWeather loads nine forecasts at once, puts them side by side and tells you plainly when they agree and when they don't: **will it really rain tomorrow, or is it just one model saying so?**

<table>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-compare"><b>📊 Side by side</b></a><br><sub>Nine forecasts on one chart, 48 hours or 10 days.</sub></td>
    <td width="50%" valign="top"><a href="#user-content-consensus"><b>🎯 One answer</b></a><br><sub>The median of all sources, with a band for how far they spread.</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-consensus"><b>⚠️ Honest about doubt</b></a><br><sub>A clear note when the models disagree, and which one is the odd one out.</sub></td>
    <td width="50%" valign="top"><a href="#user-content-widgets"><b>🧩 Widgets</b></a><br><sub>12 home screen widgets, from a 1 × 1 circle to a clock with the week ahead.</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-maps"><b>🌧️ Rain radar</b></a><br><sub>Measured rain from the last hour, then the forecast for the next 48.</sub></td>
    <td width="50%" valign="top"><a href="#user-content-maps"><b>🌡️ Temperature and wind maps</b></a><br><sub>Scrub through the hours with a time slider.</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><a href="#user-content-look"><b>🎨 Yours</b></a><br><sub>Wallpaper colours, light, soft light, dark grey, black or navy.</sub></td>
    <td width="50%" valign="top"><a href="#your-data-stays-yours"><b>🔒 Private</b></a><br><sub>No ads, no trackers, no Google services, no account.</sub></td>
  </tr>
</table>

## Screens

<p align="center">
  <img src="docs/store/01-compare.png" width="160" alt="">
  <img src="docs/store/02-focus.png" width="160" alt="">
  <img src="docs/store/03-ten-days.png" width="160" alt="">
  <img src="docs/store/04-day-table.png" width="160" alt="">
  <img src="docs/store/09-black.png" width="160" alt="">
  <img src="docs/store/05-radar.png" width="160" alt="">
  <img src="docs/store/06-rain-forecast.png" width="160" alt="">
  <img src="docs/store/07-temperature-map.png" width="160" alt="">
  <img src="docs/store/08-wind-map.png" width="160" alt="">
</p>

<p align="center"><sub>The pictures are rendered from the app's code with example data.</sub></p>

## Everything it can do

Tap a topic to open it. The tiles above jump to their topic.

<details>
<summary><b>📊&nbsp; Compare the forecasts</b></summary>
<a name="compare"></a>
<br>

<p align="center"><img src="docs/store/topic-compare.png" alt="" width="760"></p>

One screen with every source on the same charts, so you see at a glance whether they tell the same story.

- Nine sources: ECMWF, GFS, ICON, Météo-France, UK Met Office, GEM and JMA through Open-Meteo, plus MET Norway and DWD (through Bright Sky, for places in and near Germany)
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

The weather on your home screen without opening the app. The widgets refresh every hour.

- **Circle** and **Agreement ring** (1 × 1): the temperature, the ring also how many sources agree
- **Weather pill**: temperature, when rain starts and how many agree; wider shows rain bars
- **Weather square** (2 × 2): now, high and low, a dot per source and the next 12 hours
- **Rain strip** (4 × 1): when rain starts and ends, with 12-hour rain bars
- **Day at a glance** (4 × 1 or 4 × 2): now, then night, morning, noon and evening
- **Forecast overview** (4 × 3): an 18-hour curve with the sources' spread, then 5 days with an agreement dot
- **Clock and week** (glass or transparent): a big thin clock, the temperature and the next 4 days
- **Clock and rain**, **Clock bar** (4 × 1) and **Clock line** (3 × 1)
- Backgrounds: sky (changes with the weather and time of day), frosted glass or transparent
- In dark mode every widget switches to dark glass

</details>

<details>
<summary><b>🎨&nbsp; Look</b></summary>
<a name="look"></a>
<br>

<p align="center"><img src="docs/store/topic-look.png" alt="" width="760"></p>

Material You with your wallpaper's colours, or one of five fixed looks.

- Follows the phone's light or dark mode by default
- Light, a softer warm white, dark grey, pure black for OLED screens, and navy

</details>

## Coming next

- Search for places and keep favourites (the app shows Munich for now)
- Settings, with the theme chooser
- An optional silent notification with the temperature in the status bar
- Rain alerts: a heads-up about an hour before rain when most sources agree, and an evening note when they disagree about tomorrow

## Your data stays yours

- No ads, no trackers, no analytics and no Google services.
- No account. Your settings stay on your phone.
- The app goes online only to fetch forecasts, radar and map tiles, straight from Open-Meteo, MET Norway, Bright Sky and OpenFreeMap.

## Install

BetterWeather is only available here on GitHub, not on Google Play.

1. Download the newest APK from the [latest release](../../releases/tag/latest).
2. Open it on your phone and allow the installation when Android asks.
3. Long-press your home screen, tap Widgets and pick a BetterWeather widget.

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
- `app`: the Compose screens, the map and the Glance widgets.
- GitHub Actions builds every push and pull request. Pushes to `main` publish the APK as the [latest release](../../releases/tag/latest).
- `docs/store/`: the pictures shown above. `python3 docs/store/make_images.py app/build/screenshots docs/store` rebuilds them from the render tests.

</details>

<details>
<summary><b>Data sources and credits</b></summary>
<br>

- Weather data by [Open-Meteo.com](https://open-meteo.com/), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Models: ECMWF, NOAA GFS, DWD ICON, Météo-France, UK Met Office, Environment Canada GEM, JMA.
- Weather data from [MET Norway](https://api.met.no/) (the Norwegian Meteorological Institute), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- Forecasts and radar from [Deutscher Wetterdienst](https://www.dwd.de/) via [Bright Sky](https://brightsky.dev/).
- Maps by [OpenFreeMap](https://openfreemap.org/), © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors.

</details>

---

<p align="center"><sub>Made by patschgo.</sub></p>
