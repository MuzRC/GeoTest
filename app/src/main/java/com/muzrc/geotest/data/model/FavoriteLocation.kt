package com.muzrc.geotest.data.model

data class FavoriteLocation(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val createdAtMs: Long,
    val isPinned: Boolean = false
) {
    fun toGeoPoint(): GeoPoint {
        return GeoPoint(
            latitude = latitude,
            longitude = longitude,
            label = name
        )
    }
}
