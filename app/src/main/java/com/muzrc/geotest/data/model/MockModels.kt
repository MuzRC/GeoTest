package com.muzrc.geotest.data.model

enum class AppLanguage(val code: String) {
    ENGLISH("en"),
    MALAY("ms");

    companion object {
        fun fromCode(code: String?): AppLanguage {
            return if (code == MALAY.code) MALAY else ENGLISH
        }
    }
}

enum class RouteLoopMode(val id: String) {
    STOP_AT_END("stop"),
    PING_PONG("ping_pong"),
    LOOP("loop");

    companion object {
        fun fromId(id: String?): RouteLoopMode {
            return entries.firstOrNull { it.id == id } ?: STOP_AT_END
        }
    }
}

data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double = 0.0,
    val accuracyMeters: Float = 1.0f,
    val label: String = ""
)

data class RouteConfig(
    val pointA: GeoPoint,
    val pointB: GeoPoint,
    val speedKmh: Float = 30f,
    val loopMode: RouteLoopMode = RouteLoopMode.STOP_AT_END
)

data class HistoryLocation(
    val id: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val usedAtMs: Long
) {
    fun toGeoPoint(): GeoPoint {
        return GeoPoint(
            latitude = latitude,
            longitude = longitude,
            label = label
        )
    }
}

data class PlaceSearchResult(
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val isDirectCoordinate: Boolean = false
)

enum class MockError {
    NONE,
    INVALID_COORDINATES,
    LOCATION_PERMISSION_MISSING,
    MOCK_APP_NOT_SELECTED,
    PROVIDER_ERROR,
    SERVICE_START_FAILED
}

data class MockLocationState(
    val isRunning: Boolean = false,
    val activePoint: GeoPoint? = null,
    val activeProviders: Set<String> = emptySet(),
    val injectionCount: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val intervalMs: Long = DEFAULT_INTERVAL_MS,
    val accuracyMeters: Float = DEFAULT_ACCURACY_METERS,
    val jitterEnabled: Boolean = false,
    val isRouteActive: Boolean = false,
    val routePointA: GeoPoint? = null,
    val routePointB: GeoPoint? = null,
    val routeSpeedKmh: Float = 0f,
    val routeLoopMode: RouteLoopMode = RouteLoopMode.STOP_AT_END,
    val routeProgress: Float = 0f,
    val routeDistanceRemainingMeters: Double = 0.0,
    val routeArrived: Boolean = false,
    val lastError: MockError = MockError.NONE,
    val errorDetail: String? = null
) {
    companion object {
        const val DEFAULT_INTERVAL_MS = 1000L
        const val MIN_INTERVAL_MS = 250L
        const val MAX_INTERVAL_MS = 10000L
        const val DEFAULT_ACCURACY_METERS = 1.0f
        const val DEFAULT_JITTER_RADIUS_METERS = 3.5
    }
}
