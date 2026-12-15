# Test fixtures

API responses the provider adapters are tested against, so tests never touch the network.

| File | Source | Notes |
|---|---|---|
| `open-meteo-munich-7-models.json` | Open-Meteo `/v1/forecast`, 7 models, 48 h | Written in Open-Meteo's exact multi-model response shape (keys suffixed with `_<model>`, `timeformat=unixtime`, `wind_speed_unit=ms`). Values are generated; the API's shared daily limit blocked recording a live response when this was added. It deliberately includes the edge cases seen in live data: ECMWF without precipitation probability, JMA without gusts, UKMO and JMA ending before the others. Replace with a recorded response when convenient. |
| `met-norway-munich-complete.json` | MET Norway Locationforecast 2.0 `complete`, Munich (48.1372, 11.5761) | Recorded live on 2026-12-15 16:41 UTC. Hourly steps for ~2.5 days, then 6-hour steps to 10 days. |
| `brightsky-munich.json` | Bright Sky `/weather`, Munich, 2026-12-15T17:00Z to 2026-12-17T17:00Z | Recorded live on 2026-12-15. Wind in km/h (`units=dwd`). |
| `brightsky-radar-munich.json` | Bright Sky `/radar`, 150 km around Munich, default `compressed` format | Recorded live on 2026-12-15 19:14 UTC. 25 frames (5 min) of a 301 × 301 grid, base64 zlib little-endian uint16, 0.01 mm per 5 min. |
| `nominatim-reverse-garching.json` | Nominatim `/reverse`, `zoom=10`, (48.25, 11.65) | Recorded live on 2026-12-15. Town-level answer used for "where I am" names. |
| `open-meteo-geocoding-lisb.json` | Open-Meteo geocoding `/v1/search?name=Lisb&count=5` | Recorded live on 2026-12-15. Place search results for the Places screen. |
