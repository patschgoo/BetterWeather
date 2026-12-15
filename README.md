# BetterWeather

An ad-free, tracker-free Android weather app that compares forecasts from several sources
(Open-Meteo's weather models, MET Norway and Bright Sky/DWD) and shows where they agree.
The home-screen widget is the centrepiece.

**Status:** early development. The data layer and the Open-Meteo source are in place; the
screens and widget come next. A full README with setup and usage will follow.

## Build

Requires JDK 17+ and the Android SDK (platform 36).

```sh
./gradlew test           # unit tests
./gradlew assembleDebug  # app/build/outputs/apk/debug/app-debug.apk
```

Every push and pull request is built by GitHub Actions, which uploads the debug APK as an artifact.

## Modules

- `core/model` – plain Kotlin: locations, normalized forecasts, units.
- `core/data` – Android library: one file per weather source in `providers/`, the
  `ProviderRegistry`, a Room cache (30 minutes) and `ForecastRepository`, which loads
  every source in parallel and lets each one fail on its own.
- `app` – the Compose app.

## Data sources

- Weather data by [Open-Meteo.com](https://open-meteo.com/), licensed under
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
