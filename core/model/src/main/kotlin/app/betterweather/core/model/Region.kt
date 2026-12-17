package app.betterweather.core.model

/**
 * The home area of a national weather service's own high-detail model: where that model is made to be good.
 * A place is inside when it lies in one of the [boxes] and, when its country is known, that country is one of
 * [countries]. The boxes are rough; the country check keeps e.g. Toronto out of the US box and Busan out of Japan's.
 */
data class Region(val countries: Set<String>, val boxes: List<Box>) {
    data class Box(val south: Double, val north: Double, val west: Double, val east: Double) {
        fun contains(lat: Double, lon: Double) = lat in south..north && lon in west..east
    }

    fun contains(location: Location): Boolean {
        val cc = location.countryCode?.uppercase()
        if (cc != null && cc !in countries) return false
        return boxes.any { it.contains(location.latitude, location.longitude) }
    }

    companion object {
        private fun box(south: Double, north: Double, west: Double, east: Double) = Box(south, north, west, east)

        val GERMANY = Region(setOf("DE"), listOf(box(47.2, 55.1, 5.8, 15.1)))
        val FRANCE = Region(setOf("FR", "MC", "AD"), listOf(box(41.3, 51.1, -5.2, 9.6)))
        val UK_IRELAND = Region(setOf("GB", "IE", "IM", "JE", "GG"), listOf(box(49.8, 60.9, -10.7, 1.8)))
        val JAPAN = Region(setOf("JP"), listOf(box(30.9, 45.6, 129.3, 146.0), box(24.0, 30.9, 122.9, 131.5)))
        val US = Region(setOf("US"), listOf(box(24.4, 49.4, -125.0, -66.9)))
        val CANADA = Region(setOf("CA"), listOf(box(41.6, 60.0, -141.0, -52.0)))
        val NORDIC = Region(setOf("NO", "SE", "FI", "DK"), listOf(box(54.5, 71.5, 4.5, 31.6)))
        val BENELUX = Region(setOf("NL", "BE", "LU"), listOf(box(49.4, 53.7, 2.5, 7.3)))
        val DENMARK_ICELAND = Region(setOf("DK", "IS", "FO"),
            listOf(box(54.5, 57.9, 8.0, 15.3), box(63.2, 66.7, -24.6, -13.4), box(61.3, 62.5, -7.8, -6.2)))
        val SWITZERLAND = Region(setOf("CH", "LI"), listOf(box(45.8, 47.9, 5.9, 10.6)))
        val ITALY = Region(setOf("IT", "SM", "VA"), listOf(box(35.4, 47.2, 6.5, 18.6)))
        val CZECHIA = Region(setOf("CZ"), listOf(box(48.5, 51.1, 12.0, 18.9)))
        val CHINA = Region(setOf("CN"), listOf(box(18.0, 53.6, 73.5, 135.0)))
    }
}
