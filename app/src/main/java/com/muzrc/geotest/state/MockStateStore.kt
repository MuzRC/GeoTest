package com.muzrc.geotest.state

import com.muzrc.geotest.data.model.GeoPoint
import com.muzrc.geotest.data.model.MockError
import com.muzrc.geotest.data.model.MockLocationState
import com.muzrc.geotest.data.model.RouteConfig
import com.muzrc.geotest.data.model.RouteLoopMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object MockStateStore {

    private val _state = MutableStateFlow(MockLocationState())
    val state: StateFlow<MockLocationState> = _state.asStateFlow()

    fun setStarting(
        point: GeoPoint,
        intervalMs: Long,
        accuracyMeters: Float,
        jitterEnabled: Boolean,
        route: RouteConfig? = null
    ) {
        _state.value = MockLocationState(
            isRunning = false,
            activePoint = point,
            activeProviders = emptySet(),
            injectionCount = 0L,
            lastUpdatedMs = System.currentTimeMillis(),
            intervalMs = intervalMs,
            accuracyMeters = accuracyMeters,
            jitterEnabled = jitterEnabled,
            isRouteActive = route != null,
            routePointA = route?.pointA,
            routePointB = route?.pointB,
            routeSpeedKmh = route?.speedKmh ?: 0f,
            routeLoopMode = route?.loopMode ?: RouteLoopMode.STOP_AT_END,
            routeProgress = 0f,
            routeDistanceRemainingMeters = 0.0,
            routeArrived = false,
            lastError = MockError.NONE,
            errorDetail = null
        )
    }

    fun markInjected(
        point: GeoPoint,
        providers: Set<String>,
        intervalMs: Long,
        accuracyMeters: Float,
        jitterEnabled: Boolean,
        isRouteActive: Boolean = false,
        routePointA: GeoPoint? = null,
        routePointB: GeoPoint? = null,
        routeSpeedKmh: Float = 0f,
        routeLoopMode: RouteLoopMode = RouteLoopMode.STOP_AT_END,
        routeProgress: Float = 0f,
        routeDistanceRemainingMeters: Double = 0.0,
        routeArrived: Boolean = false
    ) {
        _state.update { current ->
            current.copy(
                isRunning = true,
                activePoint = point,
                activeProviders = providers,
                injectionCount = current.injectionCount + 1L,
                lastUpdatedMs = System.currentTimeMillis(),
                intervalMs = intervalMs,
                accuracyMeters = accuracyMeters,
                jitterEnabled = jitterEnabled,
                isRouteActive = isRouteActive,
                routePointA = routePointA,
                routePointB = routePointB,
                routeSpeedKmh = routeSpeedKmh,
                routeLoopMode = routeLoopMode,
                routeProgress = routeProgress.coerceIn(0f, 1f),
                routeDistanceRemainingMeters = routeDistanceRemainingMeters.coerceAtLeast(0.0),
                routeArrived = routeArrived,
                lastError = MockError.NONE,
                errorDetail = null
            )
        }
    }

    fun updateTargetPoint(point: GeoPoint) {
        _state.update { current ->
            current.copy(
                activePoint = point,
                isRouteActive = false,
                routePointA = null,
                routePointB = null,
                routeProgress = 0f,
                routeDistanceRemainingMeters = 0.0,
                routeArrived = false
            )
        }
    }

    fun updateLiveSettings(intervalMs: Long, accuracyMeters: Float, jitterEnabled: Boolean) {
        _state.update { current ->
            current.copy(
                intervalMs = intervalMs,
                accuracyMeters = accuracyMeters,
                jitterEnabled = jitterEnabled
            )
        }
    }

    fun setError(error: MockError, detail: String? = null) {
        _state.update { current ->
            current.copy(
                isRunning = false,
                activeProviders = emptySet(),
                isRouteActive = false,
                routeArrived = false,
                lastError = error,
                errorDetail = detail,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    fun setStopped() {
        _state.update { current ->
            MockLocationState(
                isRunning = false,
                activePoint = current.activePoint,
                activeProviders = emptySet(),
                injectionCount = 0L,
                lastUpdatedMs = System.currentTimeMillis(),
                intervalMs = current.intervalMs,
                accuracyMeters = current.accuracyMeters,
                jitterEnabled = current.jitterEnabled,
                lastError = MockError.NONE,
                errorDetail = null
            )
        }
    }

    fun clearError() {
        _state.update { current ->
            current.copy(lastError = MockError.NONE, errorDetail = null)
        }
    }
}
