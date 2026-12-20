package com.muzrc.geotest.util

object CoordinateParser {

    private val numberPattern = Regex("""[-+]?\d+(?:\.\d+)?""")

    fun parseCombined(rawInput: String): Pair<Double, Double>? {
        val cleaned = rawInput
            .trim()
            .removePrefix("geo:")
            .substringBefore("?")
            .replace("@", "")
        if (cleaned.isBlank()) return null

        val matches = numberPattern.findAll(cleaned).toList()
        if (matches.size < 2) return null

        val lat = matches[0].value.toDoubleOrNull() ?: return null
        val lng = matches[1].value.toDoubleOrNull() ?: return null
        return if (MockLocationHelper.isValidCoordinate(lat, lng)) {
            lat to lng
        } else {
            null
        }
    }

    fun parsePair(latText: String, lngText: String): Pair<Double, Double>? {
        val lat = latText.trim().replace(',', '.').toDoubleOrNull() ?: return null
        val lng = lngText.trim().replace(',', '.').toDoubleOrNull() ?: return null
        return if (MockLocationHelper.isValidCoordinate(lat, lng)) {
            lat to lng
        } else {
            null
        }
    }
}
