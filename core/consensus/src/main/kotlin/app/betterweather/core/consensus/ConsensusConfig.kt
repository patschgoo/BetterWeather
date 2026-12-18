package app.betterweather.core.consensus

import app.betterweather.core.model.Variable

/**
 * Every threshold of the consensus engine in one place. All values are in internal units
 * (°C, mm, %, m/s).
 */
data class ConsensusConfig(
    /** With at least this many sources the band is the 10th–90th percentile, else min–max. */
    val minSourcesForPercentileBand: Int = 5,
    val bandLowPercentile: Double = 10.0,
    val bandHighPercentile: Double = 90.0,

    /** Rain chance: "disagree" when one source is at or above [rainChanceHigh] and another at or below [rainChanceLow]. */
    val rainChanceHigh: Double = 60.0,
    val rainChanceLow: Double = 20.0,
    /** Daily rain total: "disagree" when one source has at least [rainWetMm] and another at most [rainDryMm]. */
    val rainWetMm: Double = 2.0,
    val rainDryMm: Double = 0.2,
    /** Daily high or low: "disagree" when the sources' band is wider than this. */
    val temperatureSpreadC: Double = 4.0,
    /** Daily maximum wind: "disagree" when the band is wider than this. */
    val windSpreadMs: Double = 5.0,

    /**
     * Far-off values (see [Outliers]): at least [outlierFactor] times the median absolute deviation from the median,
     * never less than the floor, and at least the minimum distance. Needs [outlierMinSources] values.
     */
    val outlierFactor: Double = 3.0,
    val outlierMinSources: Int = 4,
    val outlierRainFloorMm: Double = 0.25,
    val outlierRainMinMm: Double = 2.0,
    val outlierTempFloorC: Double = 0.5,
    val outlierTempMinC: Double = 3.0,
    val outlierWindFloorMs: Double = 1.0,
    val outlierWindMinMs: Double = 3.0,

    /** Spread at which agreement for a variable drops to 0 (linear from 0 spread = 100). */
    val agreementZeroSpread: Map<Variable, Double> = mapOf(
        Variable.TEMPERATURE to 8.0,
        Variable.PRECIPITATION_PROBABILITY to 80.0,
        Variable.PRECIPITATION to 4.0,
        Variable.WIND_SPEED to 10.0,
        Variable.CLOUD_COVER to 100.0,
    ),
)
