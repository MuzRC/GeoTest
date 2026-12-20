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

data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double = 0.0,
    val accuracyMeters: Float = 1.0f,
    val label: String = ""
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
    val lastError: MockError = MockError.NONE,
    val errorDetail: String? = null
) {
    companion object {
        const val DEFAULT_INTERVAL_MS = 1000L
        const val MIN_INTERVAL_MS = 250L
        const val MAX_INTERVAL_MS = 10000L
    }
}
